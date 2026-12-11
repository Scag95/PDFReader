//! Editar tools: watermark, page numbers, crop, flatten (pdfcraft-edit / pdfcraft-organize).

use pdfcraft_cos::{write_full, Document, SaveOptions};
use pdfcraft_edit::{add_header_footer, add_watermark, Context, HeaderFooter, MarkSource, Watermark};
use pdfcraft_organize::{set_page_box, BoxSpec, PageBox};
use std::borrow::Cow;
use std::sync::Arc;

/// Opens `bytes`; an owned `Vec<u8>` is moved into the document without a second copy.
pub(crate) fn open<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>) -> Result<Document, String> {
    Document::open_with_password(Arc::new(bytes.into().into_owned()), password.filter(|p| !p.is_empty()))
        .map_err(|e| format!("No se pudo abrir el PDF: {e}"))
}

pub(crate) fn save(doc: &Document) -> Result<Vec<u8>, String> {
    write_full(doc, &SaveOptions::default()).map_err(|e| format!("No se pudo guardar el PDF: {e}"))
}

/// Selected pages (0-based), or all of them; rejects pages that do not exist.
fn select(doc: &Document, pages: Option<&[usize]>) -> Result<Vec<usize>, String> {
    let count = pdfcraft_model::pages(doc).len();
    let list: Vec<usize> = match pages {
        None => (0..count).collect(),
        Some(p) => {
            let mut v = p.to_vec();
            v.sort_unstable();
            v.dedup();
            v
        }
    };
    if list.is_empty() {
        return Err("No hay páginas seleccionadas".into());
    }
    if let Some(bad) = list.iter().find(|p| **p >= count) {
        return Err(format!("La página {} no existe: el PDF tiene {count}", bad + 1));
    }
    Ok(list)
}

pub struct WatermarkOpts {
    pub text: String,
    pub opacity: f64,
    pub rotation: f64,
    /// 0 = automatic.
    pub font_size: f64,
    pub color: [f64; 3],
}

pub fn watermark<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, o: &WatermarkOpts, pages: Option<&[usize]>) -> Result<(Vec<u8>, usize), String> {
    let mut doc = open(bytes, password)?;
    let pages = select(&doc, pages)?;
    if o.text.trim().is_empty() {
        return Err("Escribe el texto de la marca de agua".into());
    }
    let wm = Watermark {
        text: o.text.trim().to_string(),
        opacity: o.opacity,
        rotation: o.rotation,
        font_size: o.font_size,
        color: o.color,
        ..Watermark::default()
    };
    if let Some(c) = wm.first_undrawable() {
        return Err(format!("El carácter «{c}» no se puede dibujar en la marca de agua; usa letras latinas, números y signos habituales"));
    }
    add_watermark(&mut doc, &pages, &wm, false).map_err(|e| format!("No se pudo añadir la marca de agua: {e}"))?;
    Ok((save(&doc)?, pages.len()))
}

/// `position`: 0 abajo centro, 1 abajo derecha, 2 abajo izquierda, 3 arriba centro, 4 arriba derecha, 5 arriba izquierda.
/// `template` uses the engine tokens (`<<1>>` page number, `<<n>>` page count).
pub fn page_numbers<'a>(
    bytes: impl Into<Cow<'a, [u8]>>,
    password: Option<&str>,
    template: &str,
    position: i32,
    start: u32,
    font: f64,
    pages: Option<&[usize]>,
) -> Result<(Vec<u8>, usize), String> {
    let mut doc = open(bytes, password)?;
    let pages = select(&doc, pages)?;
    // Engine box order: header left/centre/right, footer left/centre/right.
    let slot = match position {
        1 => 5,
        2 => 3,
        3 => 1,
        4 => 2,
        5 => 0,
        _ => 4,
    };
    let mut hf = HeaderFooter { font_size: font, start_number: start, margins: [28.0, 28.0, 36.0, 36.0], ..HeaderFooter::default() };
    hf.text[slot] = template.to_string();
    if let Some(c) = hf.first_undrawable() {
        return Err(format!("El carácter «{c}» no se puede dibujar en el número de página"));
    }
    add_header_footer(&mut doc, &pages, &hf, false, &Context::default()).map_err(|e| format!("No se pudo numerar las páginas: {e}"))?;
    Ok((save(&doc)?, pages.len()))
}

/// Crops with margins (points, as displayed: left, bottom, right, top).
pub fn crop<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, m: [f64; 4], pages: Option<&[usize]>) -> Result<(Vec<u8>, usize), String> {
    let mut doc = open(bytes, password)?;
    let pages = select(&doc, pages)?;
    if !m.iter().all(|v| v.is_finite() && *v >= 0.0) {
        return Err("Los márgenes deben ser cero o más".into());
    }
    let list = pdfcraft_model::pages(&doc);
    for &i in &pages {
        let (rot, unit) = (list[i].rotation(&doc), list[i].user_unit(&doc));
        let [l, b, r, t] = m.map(|v| v / unit);
        // Displayed edges -> unrotated page edges (the engine takes margins of the unrotated page).
        let raw = match rot {
            90 => [t, l, b, r],
            180 => [r, t, l, b],
            270 => [b, r, t, l],
            _ => [l, b, r, t],
        };
        set_page_box(&mut doc, &[i], PageBox::Crop, BoxSpec::Margins(raw)).map_err(|e| match e {
            pdfcraft_organize::OrganizeError::InvalidBox(_) => {
                format!("Los márgenes son demasiado grandes: la página {} se quedaría sin contenido", i + 1)
            }
            e => format!("No se pudo recortar: {e}"),
        })?;
    }
    Ok((save(&doc)?, pages.len()))
}

/// Flattens annotations (`comments`) and/or form fields on every page; returns how many were merged.
pub fn flatten<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, comments: bool, fields: bool) -> Result<(Vec<u8>, usize), String> {
    let mut doc = open(bytes, password)?;
    let pages = select(&doc, None)?;
    let n = pdfcraft_edit::flatten(&mut doc, &pages, comments, fields).map_err(|e| format!("No se pudo aplanar: {e}"))?;
    Ok((save(&doc)?, n))
}

/// Stamps a signature image (PNG with alpha) on one page (0-based). `rect` is the signature's box
/// as `[left, top, width, height]`, each a fraction of the page as displayed (origin top-left).
pub fn sign<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, png: &[u8], page: usize, rect: [f64; 4]) -> Result<(Vec<u8>, usize), String> {
    let mut doc = open(bytes, password)?;
    let pages = select(&doc, Some(&[page]))?;
    let [l, t, w, h] = rect;
    if !rect.iter().all(|v| v.is_finite()) || w <= 0.0 || h <= 0.0 || l + w < 0.0 || t + h < 0.0 || l > 1.0 || t > 1.0 {
        return Err("La posición de la firma no es válida: colócala dentro de la página".into());
    }
    let (pw, ph) = pdfcraft_model::pages(&doc)[page].display_size(&doc);
    let (xobject, size) = pdfcraft_create::image_xobject(&mut doc, "firma", png)
        .map_err(|_| "No se pudo leer la imagen de la firma: dibújala de nuevo".to_string())?;
    // The engine fits the picture to the page (`k`) and multiplies by `scale`; the offset is the
    // distance of its centre from the page centre, in points (right, up) as the page is displayed.
    let (sw, sh) = (size.0.max(0.01), size.1.max(0.01));
    let fit = (pw / sw).min(ph / sh);
    let wm = Watermark {
        source: Some(MarkSource { xobject, size, image: true }),
        scale: w * pw / (sw * fit),
        opacity: 1.0,
        rotation: 0.0,
        behind: false,
        offset: [(l + w / 2.0) * pw - pw / 2.0, ph / 2.0 - (t + h / 2.0) * ph],
        ..Watermark::default()
    };
    add_watermark(&mut doc, &pages, &wm, false).map_err(|e| format!("No se pudo añadir la firma: {e}"))?;
    Ok((save(&doc)?, 1))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    fn opts(text: &str) -> WatermarkOpts {
        WatermarkOpts { text: text.into(), opacity: 0.3, rotation: 45.0, font_size: 0.0, color: [0.5, 0.5, 0.5] }
    }

    #[test]
    fn watermark_text_on_selected_pages_only() {
        let src = text_pdf(3, 200.0, 300.0, "");
        let (out, n) = watermark(&src, None, &opts("CONFIDENCIAL"), Some(&[0, 2])).unwrap();
        assert_eq!(n, 2);
        let c = page_contents(&out);
        assert!(c[0].contains("CONFIDENCIAL"), "{}", c[0]);
        assert!(!c[1].contains("CONFIDENCIAL"), "{}", c[1]);
        assert!(c[2].contains("CONFIDENCIAL"));
        assert!(c[0].contains("Hola"));
        assert_eq!(media_boxes(&out).len(), 3);
    }

    #[test]
    fn watermark_rejects_empty_and_undrawable_in_spanish() {
        let src = text_pdf(1, 200.0, 300.0, "");
        let e = watermark(&src, None, &opts("   "), None).unwrap_err();
        assert!(e.contains("Escribe"), "{e}");
        let e = watermark(&src, None, &opts("hola 😀"), None).unwrap_err();
        assert!(e.contains("😀") && e.contains("no se puede dibujar"), "{e}");
        assert!(watermark(b"nope", None, &opts("x"), None).unwrap_err().contains("No se pudo abrir"));
    }

    #[test]
    fn page_numbers_pagina_x_de_n_on_range() {
        let src = text_pdf(3, 200.0, 300.0, "");
        let (out, n) = page_numbers(&src, None, "Página <<1>> de <<n>>", 0, 1, 10.0, Some(&[1, 2])).unwrap();
        assert_eq!(n, 2);
        let c = page_contents(&out);
        assert!(!c[0].contains("gina"), "{}", c[0]);
        // The first page of the range shows the start number.
        assert!(c[1].contains("gina 1 de 3"), "{}", c[1]);
        assert!(c[2].contains("gina 2 de 3"), "{}", c[2]);
    }

    #[test]
    fn page_numbers_start_number_and_top_position() {
        let src = text_pdf(2, 200.0, 300.0, "");
        let (out, _) = page_numbers(&src, None, "<<1>>", 3, 10, 10.0, None).unwrap();
        let c = page_contents(&out);
        assert!(c[0].contains("(10)"), "{}", c[0]);
        assert!(c[1].contains("(11)"), "{}", c[1]);
    }

    #[test]
    fn crop_sets_cropbox_from_margins_and_selection() {
        let src = text_pdf(2, 200.0, 300.0, "");
        let (out, n) = crop(&src, None, [10.0, 20.0, 30.0, 40.0], Some(&[0])).unwrap();
        assert_eq!(n, 1);
        let b = page_numbers_of(&out, b"CropBox");
        assert_eq!(b[0].as_deref(), Some(&[10.0, 20.0, 170.0, 260.0][..]));
        assert!(b[1].is_none());
        assert_eq!(media_boxes(&out)[0], [0.0, 0.0, 200.0, 300.0]);
    }

    #[test]
    fn crop_maps_margins_through_page_rotation() {
        // Rotate 90: displayed left margin is the raw bottom edge.
        let src = text_pdf(1, 200.0, 300.0, "/Rotate 90");
        let (out, _) = crop(&src, None, [10.0, 20.0, 30.0, 40.0], None).unwrap();
        // raw [l,b,r,t] = [top_d, left_d, bottom_d, right_d] = [40, 10, 20, 30]
        assert_eq!(page_numbers_of(&out, b"CropBox")[0].as_deref(), Some(&[40.0, 10.0, 180.0, 270.0][..]));
    }

    #[test]
    fn crop_rejects_margins_that_leave_nothing() {
        let src = text_pdf(1, 200.0, 300.0, "");
        let e = crop(&src, None, [100.0, 0.0, 100.0, 0.0], None).unwrap_err();
        assert!(e.contains("márgenes"), "{e}");
    }

    #[test]
    fn flatten_removes_annots_and_reports_count() {
        let src = text_pdf(2, 200.0, 300.0, "");
        assert_eq!(annot_counts(&src), vec![1, 1]);
        let (out, n) = flatten(&src, None, true, true).unwrap();
        assert_eq!(n, 2);
        assert_eq!(annot_counts(&out), vec![0, 0]);
        assert!(page_contents(&out)[0].contains("Hola"));
    }

    #[test]
    fn flatten_nothing_selected_keeps_annots() {
        let src = text_pdf(1, 200.0, 300.0, "");
        let (out, n) = flatten(&src, None, false, false).unwrap();
        assert_eq!(n, 0);
        assert_eq!(annot_counts(&out), vec![1]);
    }

    fn sign_rect() -> [f64; 4] {
        // 40 % of the page width; square image so its height is 80 pt of a 300 pt page.
        [0.55, 0.7, 0.4, 80.0 / 300.0]
    }

    #[test]
    fn sign_lands_only_on_the_chosen_page_with_alpha() {
        let src = text_pdf(3, 200.0, 300.0, "");
        let before = page_contents(&src);
        let (out, n) = sign(&src, None, &rgba_png(10, 10), 2, sign_rect()).unwrap();
        assert_eq!(n, 1);
        let xo = page_xobjects(&out);
        assert!(xo[0].0.is_empty() && xo[1].0.is_empty(), "{xo:?}");
        assert_eq!(xo[2].0.len(), 1, "{xo:?}");
        assert!(xo[2].1, "the signature keeps its alpha as /SMask");
        let c = page_contents(&out);
        assert_eq!(c[0], before[0]);
        assert_eq!(c[1], before[1]);
        assert!(c[2].contains(&format!("/{} Do", xo[2].0[0])), "{}", c[2]);
        assert!(c[2].contains("Hola"));
    }

    #[test]
    fn sign_maps_rect_to_cm() {
        let src = text_pdf(1, 200.0, 300.0, "");
        let (out, _) = sign(&src, None, &rgba_png(10, 10), 0, sign_rect()).unwrap();
        let c = &page_contents(&out)[0];
        // Width 80 pt, centre 150 pt from the left and 50 pt above the bottom.
        assert!(c.contains("1 0 0 1 150 50 cm"), "{c}");
        assert!(c.contains("80 0 0 80 -40 -40 cm"), "{c}");
    }

    #[test]
    fn sign_maps_rect_in_display_space_on_rotated_page() {
        // /Rotate 90 shows the 200x300 page as 300 wide x 200 high; the engine's view matrix does the rest.
        let src = text_pdf(1, 200.0, 300.0, "/Rotate 90");
        let (out, _) = sign(&src, None, &rgba_png(10, 10), 0, [0.4, 0.35, 0.2, 60.0 / 200.0]).unwrap();
        let c = &page_contents(&out)[0];
        // Centre of the displayed page (300x200 -> 150,100); width 0.2 * 300 = 60 pt.
        assert!(c.contains("1 0 0 1 150 100 cm"), "{c}");
        assert!(c.contains("60 0 0 60 -30 -30 cm"), "{c}");
    }

    #[test]
    fn sign_rejects_bad_png_page_and_rect_in_spanish() {
        let src = text_pdf(2, 200.0, 300.0, "");
        let e = sign(&src, None, b"not a png", 0, sign_rect()).unwrap_err();
        assert!(e.contains("firma") && e.contains("imagen"), "{e}");
        let e = sign(&src, None, &rgba_png(10, 10), 5, sign_rect()).unwrap_err();
        assert!(e.contains("no existe"), "{e}");
        let e = sign(&src, None, &rgba_png(10, 10), 0, [0.1, 0.1, 0.0, 0.1]).unwrap_err();
        assert!(e.contains("firma"), "{e}");
        assert!(sign(b"nope", None, &rgba_png(10, 10), 0, sign_rect()).unwrap_err().contains("No se pudo abrir"));
    }
}
