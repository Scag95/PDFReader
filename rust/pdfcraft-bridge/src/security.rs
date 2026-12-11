//! Seguridad tools: protect, unlock, redact, metadata (pdfcraft-cos / -redact / -organize / -annot).
//! The only own PDF code is [`permission_flags`] (S15); everything else is the engine.

use crate::edit_tools::{open, save};
use pdfcraft_annot::{add_annotation, rect_quad, Meta, NewAnnotation, Shape, Style};
use pdfcraft_cos::{Algorithm, Document, NewEncryption};
use pdfcraft_redact::sanitize::{remove_hidden, Hidden};
use std::borrow::Cow;

/// The `/P` value for the three toggles (PDF 32000-1 table 22). Bits are 1-based:
/// print = 3 and 12 (high quality), copy = 5, modify = 4, 6 (annotate), 9 (fill forms), 11
/// (assemble). Accessibility extraction (10) is always allowed; reserved bits 7-8 and 13-32 are 1.
pub fn permission_flags(print: bool, copy: bool, modify: bool) -> i32 {
    let bit = |n: u32| 1u32 << (n - 1);
    let mut p: u32 = bit(7) | bit(8) | bit(10) | 0xFFFF_F000;
    if print {
        p |= bit(3) | bit(12);
    }
    if copy {
        p |= bit(5);
    }
    if modify {
        p |= bit(4) | bit(6) | bit(9) | bit(11);
    }
    p as i32
}

/// Maps a rectangle `[x0, y0, x1, y1]` given in displayed-page points (origin top-left of the page
/// as shown, y down, after `/Rotate`, CropBox and `/UserUnit`) to a normalised user-space rectangle.
/// The page geometry is the engine's own (`pdfcraft_model::view_matrix_for`).
pub fn display_rect_to_user(rotation: i64, crop: [f64; 4], unit: f64, r: [f64; 4]) -> [f64; 4] {
    let (cw, ch) = ((crop[2] - crop[0]) * unit, (crop[3] - crop[1]) * unit);
    let disp_h = if rotation % 180 == 0 { ch } else { cw };
    let m = pdfcraft_model::view_matrix_for(rotation, crop);
    let m = [m[0] / unit, m[1] / unit, m[2] / unit, m[3] / unit, m[4], m[5]];
    let at = |x: f64, y: f64| {
        let y = disp_h - y; // top-left, y down → bottom-left, y up
        [m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]]
    };
    let (a, b) = (at(r[0], r[1]), at(r[2], r[3]));
    [a[0].min(b[0]), a[1].min(b[1]), a[0].max(b[0]), a[1].max(b[1])]
}

/// 32 bytes of key material/IDs from the OS CSPRNG; fails closed if it cannot be read.
fn seed() -> Result<[u8; 32], String> {
    seed_with(|b| getrandom::fill(b))
}

fn seed_with<E: std::fmt::Display>(fill: impl FnOnce(&mut [u8]) -> Result<(), E>) -> Result<[u8; 32], String> {
    let mut out = [0u8; 32];
    fill(&mut out).map_err(|e| format!("No se pudo obtener aleatoriedad segura del sistema: {e}"))?;
    Ok(out)
}

/// AES-256 protection. An empty `owner` falls back to the user password.
pub fn protect<'a>(
    bytes: impl Into<Cow<'a, [u8]>>,
    password: Option<&str>,
    user: &str,
    owner: &str,
    print: bool,
    copy: bool,
    modify: bool,
) -> Result<Vec<u8>, String> {
    if user.is_empty() {
        return Err("Escribe una contraseña para proteger el PDF".into());
    }
    let mut doc = open(bytes, password)?;
    let owner = if owner.is_empty() { user } else { owner };
    doc.set_encryption(&NewEncryption {
        algorithm: Algorithm::Aes256,
        user_password: user,
        owner_password: owner,
        permissions: permission_flags(print, copy, modify),
        encrypt_metadata: true,
        seed: seed()?,
    })
    .map_err(|e| format!("No se pudo proteger el PDF: {e}"))?;
    save(&doc)
}

/// Opens with `password` and saves without encryption. An empty password is tried as "no
/// password" (owner-only PDFs open without one); if the document needs one, the engine's
/// wrong-password error surfaces as usual.
pub fn unlock<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: &str) -> Result<Vec<u8>, String> {
    let mut doc = open(bytes, Some(password))?;
    doc.remove_encryption();
    save(&doc)
}

/// Black-box redaction with real removal. `pages[i]` (0-based) carries the mark `rects[4i..4i+4]`
/// = x0, y0, x1, y1 in displayed-page points (top-left origin, see [`display_rect_to_user`]). Returns the output and the report line.
pub fn redact<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, pages: &[usize], rects: &[f32]) -> Result<(Vec<u8>, String), String> {
    if pages.is_empty() {
        return Err("Marca al menos una zona para censurar".into());
    }
    if rects.len() != pages.len() * 4 {
        return Err("Las zonas a censurar no son válidas".into());
    }
    let mut doc = open(bytes, password)?;
    let count = pdfcraft_model::pages(&doc).len();
    if let Some(bad) = pages.iter().find(|p| **p >= count) {
        return Err(format!("La página {} no existe: el PDF tiene {count}", bad + 1));
    }
    // Fail closed: `apply` processes every Redact annotation on the selected pages, so marks already
    // in the input there would be applied too, removing content the user never marked.
    if let Some(s) = pdfcraft_annot::summaries(&doc).iter().filter(|s| s.subtype == "Redact").find(|s| pages.contains(&s.page)) {
        return Err(format!("La página {} ya tiene marcas de censura sin aplicar; no se puede censurar sin aplicarlas también", s.page + 1));
    }
    let mut marks = Vec::new();
    for (i, r) in rects.chunks_exact(4).enumerate() {
        let r = [r[0] as f64, r[1] as f64, r[2] as f64, r[3] as f64];
        if !r.iter().all(|v| v.is_finite()) || r[2] - r[0] <= 0.0 || r[3] - r[1] <= 0.0 {
            return Err(format!("La zona {} no es válida: no tiene área", i + 1));
        }
        // Fail closed: without readable page geometry the mark cannot be placed.
        let page = pdfcraft_model::page_at(&doc, pages[i]).ok_or_else(|| format!("No se pudo leer la geometría de la página {}", pages[i] + 1))?;
        let (crop, unit, rotation) = (page.crop(&doc), page.user_unit(&doc), page.rotation(&doc));
        if !crop.iter().all(|v| v.is_finite()) || !unit.is_finite() || unit <= 0.0 {
            return Err(format!("No se pudo leer la geometría de la página {}", pages[i] + 1));
        }
        let user = display_rect_to_user(rotation, crop, unit, r);
        if !user.iter().all(|v| v.is_finite()) || user[2] - user[0] <= 0.0 || user[3] - user[1] <= 0.0 {
            return Err(format!("La zona {} no es válida: no tiene área", i + 1));
        }
        marks.push((pages[i], user));
    }
    for (page, r) in marks {
        let shape = Shape::Redact { quads: vec![rect_quad(r)], overlay: String::new(), look: Default::default() };
        let style = Style::default_for(&shape); // black fill once applied
        add_annotation(&mut doc, &NewAnnotation { page, shape, style, contents: String::new(), author: String::new() }, &Meta::default())
            .map_err(|e| format!("No se pudo marcar la zona: {e}"))?;
    }
    let mut selected = pages.to_vec();
    selected.sort_unstable();
    selected.dedup();
    let r = pdfcraft_redact::apply(&mut doc, Some(&selected)).map_err(|e| format!("No se pudo censurar: {e}"))?;
    let report = format!(
        "glyphs={};images_removed={};images_cleared={};paths_removed={};paths_clipped={};marks={}",
        r.glyphs, r.images_removed, r.images_cleared, r.paths_removed, r.paths_clipped, r.marks
    );
    Ok((save(&doc)?, report))
}

const INFO_KEYS: [&str; 8] = ["Title", "Author", "Subject", "Keywords", "Creator", "Producer", "CreationDate", "ModDate"];

/// Lines `Key\tValue` of the /Info entries that exist and are non-empty.
pub fn get_metadata<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>) -> Result<String, String> {
    let doc = open(bytes, password)?;
    Ok(read_info(&doc))
}

fn read_info(doc: &Document) -> String {
    let Some(info) = doc.trailer().get(b"Info").map(|o| doc.resolve(o)) else { return String::new() };
    let Some(info) = info.as_dict() else { return String::new() };
    let mut out = Vec::new();
    for k in INFO_KEYS {
        if let Some(s) = info.get(k.as_bytes()).map(|o| doc.resolve(o)).and_then(|o| o.as_string().map(|s| s.to_text())) {
            let s = s.replace(['\t', '\r', '\n'], " ");
            if !s.trim().is_empty() {
                out.push(format!("{k}\t{s}"));
            }
        }
    }
    out.join("\n")
}

/// `remove_all` clears every metadata entry first (engine `remove_hidden`), then `entries` apply
/// (an empty value clears that key).
pub fn set_metadata<'a>(
    bytes: impl Into<Cow<'a, [u8]>>,
    password: Option<&str>,
    entries: &[(String, String)],
    remove_all: bool,
) -> Result<Vec<u8>, String> {
    if entries.iter().any(|(k, _)| k.trim().is_empty()) {
        return Err("El nombre del metadato no es válido".into());
    }
    let mut doc = open(bytes, password)?;
    if remove_all {
        remove_hidden(&mut doc, &[Hidden::Metadata]).map_err(|e| format!("No se pudieron borrar los metadatos: {e}"))?;
    }
    for (k, v) in entries {
        pdfcraft_organize::set_info(&mut doc, k.trim(), v).map_err(|e| format!("No se pudo guardar el metadato {k}: {e}"))?;
    }
    save(&doc)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;
    use std::sync::Arc;

    #[test]
    fn permission_flags_follow_the_pdf_spec() {
        let bit = |n: u32| 1i32.wrapping_shl(n - 1);
        let none = permission_flags(false, false, false);
        assert!(none < 0, "bits 13-32 set → negative");
        assert_eq!(none as u32, 0xFFFF_F2C0, "reserved + accessibility only");
        let print = permission_flags(true, false, false);
        assert_eq!(print & !none, bit(3) | bit(12));
        let copy = permission_flags(false, true, false);
        assert_eq!(copy & !none, bit(5));
        let modify = permission_flags(false, false, true);
        assert_eq!(modify & !none, bit(4) | bit(6) | bit(9) | bit(11));
        assert_eq!(permission_flags(true, true, true) as u32, 0xFFFF_FFFC, "all allowed (bits 1-2 stay 0)");
    }

    fn fixture() -> Vec<u8> {
        text_pdf(2, 200.0, 300.0, "")
    }

    #[test]
    fn protect_requires_user_password_then_opens_only_with_it() {
        assert!(protect(fixture(), None, "", "", true, true, true).unwrap_err().contains("contraseña"));
        let out = protect(fixture(), None, "u", "", true, false, false).unwrap();
        assert!(Document::open_with_password(Arc::new(out.clone()), None).is_err(), "no password");
        assert!(Document::open_with_password(Arc::new(out.clone()), Some("x")).is_err(), "wrong password");
        let doc = Document::open_with_password(Arc::new(out.clone()), Some("u")).unwrap();
        assert_eq!(pdfcraft_model::pages(&doc).len(), 2);
        // Owner password empty → same as user: the user password is also the owner's.
        let p = doc.permissions().expect("encrypted document reports permissions");
        assert!(p.modify() && p.print() && p.copy(), "owner==user opens with full rights");
    }

    #[test]
    fn protect_writes_aes_256_revision_6() {
        let out = protect(fixture(), None, "u", "o", true, true, true).unwrap();
        let doc = Document::open_with_password(Arc::new(out), Some("u")).unwrap();
        let enc = doc.trailer().get(b"Encrypt").map(|o| doc.resolve(o)).expect("/Encrypt");
        let enc = enc.as_dict().expect("/Encrypt is a dictionary");
        let int = |k: &[u8]| enc.get(k).map(|o| doc.resolve(o)).and_then(|o| o.as_int());
        assert_eq!(int(b"V"), Some(5), "/V 5");
        assert_eq!(int(b"R"), Some(6), "/R 6");
        let cf = enc.get(b"CF").map(|o| doc.resolve(o)).and_then(|o| o.as_dict().cloned()).expect("/CF");
        let std_cf = cf.get(b"StdCF").map(|o| doc.resolve(o)).and_then(|o| o.as_dict().cloned()).expect("/StdCF");
        let cfm = std_cf.get(b"CFM").map(|o| doc.resolve(o)).and_then(|o| o.as_name().map(|n| n.to_vec())).expect("/CFM");
        assert_eq!(cfm, b"AESV3".to_vec());
    }

    #[test]
    fn seed_is_filled_from_the_os_rng_and_fails_closed() {
        let ok = seed_with(|b| {
            b.iter_mut().enumerate().for_each(|(i, x)| *x = i as u8 + 1);
            Ok::<(), String>(())
        })
        .unwrap();
        assert_eq!(ok[0], 1);
        assert_eq!(ok[31], 32);
        assert!(seed_with(|_| Err::<(), _>("no rng")).is_err(), "RNG failure must not yield a seed");
        let (a, b) = (seed().unwrap(), seed().unwrap());
        assert_ne!(a, b);
        assert_ne!(a, [0u8; 32]);
    }

    #[test]
    fn display_rect_maps_to_user_space_for_every_rotation() {
        // Unrotated crop [0 0 200 400]; displayed top-left quarter-ish box.
        let c = [0.0, 0.0, 200.0, 400.0];
        let r = [0.0, 0.0, 100.0, 100.0];
        assert_eq!(display_rect_to_user(0, c, 1.0, r), [0.0, 300.0, 100.0, 400.0]);
        // 90 cw: displayed 400x200; display top-left is the user bottom-left.
        assert_eq!(display_rect_to_user(90, c, 1.0, r), [0.0, 0.0, 100.0, 100.0]);
        // 180: display top-left is the user bottom-right.
        assert_eq!(display_rect_to_user(180, c, 1.0, r), [100.0, 0.0, 200.0, 100.0]);
        // 270: display top-left is the user top-right of a 200x400 crop.
        assert_eq!(display_rect_to_user(270, c, 1.0, r), [100.0, 300.0, 200.0, 400.0]);
    }

    #[test]
    fn display_rect_honours_crop_origin_and_user_unit() {
        let c = [50.0, 60.0, 250.0, 360.0]; // 200x300 at an offset
        assert_eq!(display_rect_to_user(0, c, 1.0, [10.0, 20.0, 110.0, 70.0]), [60.0, 290.0, 160.0, 340.0]);
        // UserUnit 2: displayed points are twice the user units.
        assert_eq!(display_rect_to_user(0, c, 2.0, [20.0, 40.0, 220.0, 140.0]), [60.0, 290.0, 160.0, 340.0]);
        // 90 with offset crop [50 60 250 360] (display 300x200): display (0,0)-(100,50).
        assert_eq!(display_rect_to_user(90, c, 1.0, [0.0, 0.0, 100.0, 50.0]), [50.0, 60.0, 100.0, 160.0]);
    }

    #[test]
    fn protect_permissions_match_toggles_with_separate_owner() {
        let out = protect(fixture(), None, "u", "o", true, false, false).unwrap();
        let user = Document::open_with_password(Arc::new(out.clone()), Some("u")).unwrap();
        let p = user.permissions().unwrap();
        assert!(p.print() && !p.copy() && !p.modify(), "print only");
        let out = protect(fixture(), None, "u", "o", false, true, true).unwrap();
        let p = Document::open_with_password(Arc::new(out.clone()), Some("u")).unwrap().permissions().unwrap();
        assert!(!p.print() && p.copy() && p.modify());
        let owner = Document::open_with_password(Arc::new(out), Some("o")).unwrap();
        assert!(owner.permissions().unwrap().modify());
    }

    #[test]
    fn protect_opens_an_already_encrypted_input_with_its_password() {
        let first = protect(fixture(), None, "a", "", true, true, true).unwrap();
        assert!(protect(first.clone(), None, "b", "", true, true, true).is_err());
        let second = protect(first, Some("a"), "b", "", true, true, true).unwrap();
        assert!(Document::open_with_password(Arc::new(second.clone()), Some("a")).is_err());
        assert!(Document::open_with_password(Arc::new(second), Some("b")).is_ok());
    }

    #[test]
    fn unlock_output_opens_without_password() {
        let locked = protect(fixture(), None, "u", "o", true, false, false).unwrap();
        assert!(unlock(locked.clone(), "").unwrap_err().contains("No se pudo abrir"), "empty password on a user-locked PDF");
        assert!(unlock(locked.clone(), "wrong").unwrap_err().contains("No se pudo abrir"));
        let out = unlock(locked.clone(), "u").unwrap();
        let doc = Document::open_with_password(Arc::new(out.clone()), None).unwrap();
        assert!(doc.security().is_none());
        assert_eq!(pdfcraft_model::pages(&doc).len(), 2);
        assert!(page_contents(&out)[0].contains("Hola"));
        let by_owner = unlock(locked, "o").unwrap();
        assert!(Document::open_with_password(Arc::new(by_owner), None).is_ok());
    }

    /// One page: SECRETO at (20,100), PUBLICO at (20,200).
    fn two_texts() -> Vec<u8> {
        assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R] /Count 1 >>".to_vec(),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> >> >>".to_vec(),
            stream("", b"BT /F1 12 Tf 20 100 Td (SECRETO) Tj ET BT /F1 12 Tf 20 200 Td (PUBLICO) Tj ET"),
        ])
    }

    #[test]
    fn redact_removes_text_under_the_mark_and_keeps_the_rest() {
        let src = two_texts();
        let (out, report) = redact(src.clone(), None, &[0], &[10.0, 180.0, 120.0, 210.0]).unwrap();
        let c = &page_contents(&out)[0];
        assert!(!c.contains("SECRETO"), "{c}");
        assert!(c.contains("PUBLICO"), "{c}");
        assert!(!out.windows(7).any(|w| w == b"SECRETO"));
        assert!(report.contains("marks=1"), "{report}");
        assert!(report.starts_with("glyphs=7;images_removed=0;"), "{report}");
        // Mark away from any text removes nothing.
        let (out, report) = redact(src, None, &[0], &[200.0, 260.0, 290.0, 290.0]).unwrap();
        assert!(page_contents(&out)[0].contains("SECRETO"));
        assert!(report.starts_with("glyphs=0;"), "{report}");
    }

    #[test]
    fn redact_rejects_bad_input_fail_closed() {
        let src = two_texts();
        let ok = [10.0, 180.0, 120.0, 210.0];
        assert!(redact(src.clone(), None, &[], &[]).is_err());
        assert!(redact(src.clone(), None, &[0, 0], &ok).unwrap_err().contains("no son válidas"));
        assert!(redact(src.clone(), None, &[0], &ok[..3]).is_err());
        assert!(redact(src.clone(), None, &[1], &ok).unwrap_err().contains("no existe"));
        for r in [[10.0, 90.0, 10.0, 120.0], [10.0, 90.0, 120.0, 90.0], [120.0, 90.0, 10.0, 120.0], [f32::NAN, 0.0, 1.0, 1.0]] {
            assert!(redact(src.clone(), None, &[0], &r).unwrap_err().contains("no tiene área"), "{r:?}");
        }
        assert!(redact(b"nope".to_vec(), None, &[0], &ok).unwrap_err().contains("No se pudo abrir"));
    }

    /// One page with SECRETO / PUBLICO drawn in user space at the given points.
    fn page_with(page_extra: &str, secret: (f64, f64), public: (f64, f64)) -> Vec<u8> {
        assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R] /Count 1 >>".to_vec(),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".to_vec(),
            format!("<< /Type /Page /Parent 2 0 R {page_extra} /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> >> >>").into_bytes(),
            stream(
                "",
                format!(
                    "BT /F1 12 Tf {} {} Td (SECRETO) Tj ET BT /F1 12 Tf {} {} Td (PUBLICO) Tj ET",
                    secret.0, secret.1, public.0, public.1
                )
                .as_bytes(),
            ),
        ])
    }

    fn assert_only_secret_removed(out: &[u8], report: &str) {
        let c = &page_contents(out)[0];
        assert!(!c.contains("SECRETO"), "{c}");
        assert!(c.contains("PUBLICO"), "{c}");
        assert!(report.starts_with("glyphs=7;"), "{report}");
    }

    #[test]
    fn redact_on_rotated_pages_hits_the_displayed_area() {
        // /Rotate 90 on a 300x200 page (displayed 200x300). SECRETO at user (20,100) shows at
        // displayed x 100..109, y 20..62; PUBLICO at user (200,100) shows at y 200..242.
        let src = page_with("/MediaBox [0 0 300 200] /Rotate 90", (20.0, 100.0), (200.0, 100.0));
        let (out, report) = redact(src.clone(), None, &[0], &[90.0, 10.0, 120.0, 80.0]).unwrap();
        assert_only_secret_removed(&out, &report);
        // An empty displayed area (user x 100..150, y 0..50) removes nothing.
        let (out, report) = redact(src, None, &[0], &[0.0, 100.0, 50.0, 150.0]).unwrap();
        assert!(page_contents(&out)[0].contains("SECRETO"));
        assert!(report.starts_with("glyphs=0;"), "{report}");
        // Rotation inherited from /Pages and 180.
        let inh = assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R] /Count 1 /Rotate 180 /MediaBox [0 0 300 300] >>".to_vec(),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> >> >>".to_vec(),
            stream("", b"BT /F1 12 Tf 20 100 Td (SECRETO) Tj ET BT /F1 12 Tf 20 200 Td (PUBLICO) Tj ET"),
        ]);
        // 180: displayed x = 300-ux, displayed y = uy. SECRETO shows at x 238..280, y 100..109.
        let (out, report) = redact(inh, None, &[0], &[230.0, 95.0, 290.0, 115.0]).unwrap();
        assert_only_secret_removed(&out, &report);
    }

    #[test]
    fn redact_on_offset_origin_pages_hits_the_displayed_area() {
        // CropBox origin (50,50) inside a larger MediaBox: displayed 300x300.
        let src = page_with("/MediaBox [0 0 400 400] /CropBox [50 50 350 350]", (70.0, 150.0), (70.0, 300.0));
        // SECRETO: displayed x 20..62, y-up 100..109 → y 191..200.
        let (out, report) = redact(src, None, &[0], &[10.0, 185.0, 120.0, 205.0]).unwrap();
        assert_only_secret_removed(&out, &report);
        // MediaBox with a non-zero origin and no CropBox.
        let src = page_with("/MediaBox [100 100 400 400]", (120.0, 200.0), (120.0, 350.0));
        let (out, report) = redact(src, None, &[0], &[10.0, 185.0, 120.0, 205.0]).unwrap();
        assert_only_secret_removed(&out, &report);
    }

    #[test]
    fn redact_user_unit_scales_displayed_points() {
        let src = page_with("/MediaBox [0 0 300 300] /UserUnit 2", (20.0, 100.0), (20.0, 200.0));
        // Displayed 600x600: SECRETO at x 40..124, y-up 200..218 → y 382..400.
        let (out, report) = redact(src, None, &[0], &[20.0, 370.0, 260.0, 410.0]).unwrap();
        assert_only_secret_removed(&out, &report);
    }

    #[test]
    fn redact_fails_closed_without_page_geometry() {
        let src = page_with("/MediaBox [0 0 300 300]", (20.0, 100.0), (20.0, 200.0));
        assert!(redact(src, None, &[3], &[0.0, 0.0, 10.0, 10.0]).is_err());
    }

    #[test]
    fn unlock_accepts_an_empty_password_for_owner_only_pdfs() {
        let mut doc = Document::open_with_password(Arc::new(fixture()), None).unwrap();
        doc.set_encryption(&NewEncryption {
            algorithm: Algorithm::Aes256,
            user_password: "",
            owner_password: "dueño",
            permissions: permission_flags(false, false, false),
            encrypt_metadata: true,
            seed: seed().unwrap(),
        })
        .unwrap();
        let locked = save(&doc).unwrap();
        let opened = Document::open_with_password(Arc::new(locked.clone()), None).unwrap();
        assert!(!opened.permissions().unwrap().print(), "restricted");
        let out = unlock(locked, "").unwrap();
        let doc = Document::open_with_password(Arc::new(out.clone()), None).unwrap();
        assert!(doc.security().is_none(), "encryption removed");
        assert_eq!(pdfcraft_model::pages(&doc).len(), 2);
        assert!(page_contents(&out)[0].contains("Hola"));
    }

    /// Two pages; page n holds SECRETOn at (20,100) and PUBLICOn at (20,200).
    fn two_page_texts() -> Vec<u8> {
        assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R 6 0 R] /Count 2 >>".to_vec(),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> >> >>".to_vec(),
            stream("", b"BT /F1 12 Tf 20 100 Td (SECRETO1) Tj ET BT /F1 12 Tf 20 200 Td (PUBLICO1) Tj ET"),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] /Contents 7 0 R /Resources << /Font << /F1 3 0 R >> >> >>".to_vec(),
            stream("", b"BT /F1 12 Tf 20 100 Td (SECRETO2) Tj ET BT /F1 12 Tf 20 200 Td (PUBLICO2) Tj ET"),
        ])
    }

    #[test]
    fn redact_two_marks_on_one_page_hit_their_own_rects() {
        // Displayed y 180..210 = user y 90..120 (SECRETO), 80..110 = user y 190..220 (PUBLICO).
        let marks = [10.0, 180.0, 150.0, 210.0, 10.0, 80.0, 150.0, 110.0];
        let (out, report) = redact(two_page_texts(), None, &[0, 0], &marks).unwrap();
        let c = page_contents(&out);
        assert!(!c[0].contains("SECRETO1") && !c[0].contains("PUBLICO1"), "{}", c[0]);
        assert!(c[1].contains("SECRETO2") && c[1].contains("PUBLICO2"), "{}", c[1]);
        assert!(report.contains("marks=2"), "{report}");
    }

    #[test]
    fn redact_marks_in_non_ascending_page_order_keep_page_and_rect_aligned() {
        // Mark 0 → page 2 over SECRETO2; mark 1 → page 1 over PUBLICO1.
        let marks = [10.0, 180.0, 150.0, 210.0, 10.0, 80.0, 150.0, 110.0];
        let (out, report) = redact(two_page_texts(), None, &[1, 0], &marks).unwrap();
        let c = page_contents(&out);
        assert!(!c[1].contains("SECRETO2") && c[1].contains("PUBLICO2"), "{}", c[1]);
        assert!(!c[0].contains("PUBLICO1") && c[0].contains("SECRETO1"), "{}", c[0]);
        assert!(report.contains("marks=2"), "{report}");
    }

    #[test]
    fn redact_fails_closed_when_the_page_already_has_unapplied_redact_marks() {
        // Page 2 already holds a Redact annotation over PUBLICO2.
        let mut doc = Document::open_with_password(Arc::new(two_page_texts()), None).unwrap();
        let shape = Shape::Redact { quads: vec![rect_quad([10.0, 190.0, 150.0, 220.0])], overlay: String::new(), look: Default::default() };
        let style = Style::default_for(&shape);
        add_annotation(&mut doc, &NewAnnotation { page: 1, shape, style, contents: String::new(), author: String::new() }, &Meta::default()).unwrap();
        let src = save(&doc).unwrap();
        let mark = [10.0, 180.0, 150.0, 210.0];
        let err = redact(src.clone(), None, &[1], &mark).unwrap_err();
        assert_eq!(err, "La página 2 ya tiene marcas de censura sin aplicar; no se puede censurar sin aplicarlas también");
        // The other page is unaffected: only target pages are checked.
        let (out, _) = redact(src, None, &[0], &mark).unwrap();
        assert!(page_contents(&out)[1].contains("PUBLICO2"));
    }

    fn set(k: &str, v: &str) -> (String, String) {
        (k.to_string(), v.to_string())
    }

    #[test]
    fn metadata_round_trip_clear_and_remove_all() {
        let src = fixture();
        assert_eq!(get_metadata(src.clone(), None).unwrap(), "");
        let out = set_metadata(src, None, &[set("Title", "Informe ñandú"), set("Author", "Ana"), set("Keywords", "a, b")], false).unwrap();
        let got = get_metadata(out.clone(), None).unwrap();
        assert!(got.contains("Title\tInforme ñandú") && got.contains("Author\tAna") && got.contains("Keywords\ta, b"), "{got}");
        // Empty value clears only that key.
        let out = set_metadata(out, None, &[set("Author", "")], false).unwrap();
        let got = get_metadata(out.clone(), None).unwrap();
        assert!(!got.contains("Author") && got.contains("Title\tInforme"), "{got}");
        // removeAll, then keys apply on top.
        let cleared = set_metadata(out.clone(), None, &[], true).unwrap();
        assert_eq!(get_metadata(cleared, None).unwrap(), "");
        let mixed = set_metadata(out, None, &[set("Subject", "Nuevo")], true).unwrap();
        assert_eq!(get_metadata(mixed, None).unwrap(), "Subject\tNuevo");
        assert!(set_metadata(fixture(), None, &[set(" ", "x")], false).is_err());
    }
}
