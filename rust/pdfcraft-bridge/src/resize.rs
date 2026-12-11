//! Resize pages (own code, authorized: odd/tasks/pdfcraft-libre.md S13).


use crate::edit_tools::{open, save};
use pdfcraft_cos::{Document, Object, Stream};

fn real(v: f64) -> Object {
    Object::Real(v)
}

/// The page's own `/Contents` as a list of objects.
fn content_list(doc: &Document, page: pdfcraft_cos::ObjRef) -> Vec<Object> {
    let obj = doc.get(page);
    match obj.as_dict().and_then(|d| d.get(b"Contents")) {
        None => Vec::new(),
        Some(Object::Ref(r)) => doc.get(*r).as_array().cloned().unwrap_or_else(|| vec![Object::Ref(*r)]),
        Some(Object::Array(a)) => a.clone(),
        Some(other) => vec![other.clone()],
    }
}

/// Moves every annotation `/Rect` of the page with the content (`x' = x*k + tx`, `y' = y*k + ty`).
fn move_annotations(doc: &mut Document, page: pdfcraft_cos::ObjRef, k: f64, tx: f64, ty: f64) -> Result<(), String> {
    let own = doc.get(page);
    let Some(annots) = own.as_dict().and_then(|d| d.get(b"Annots")).map(|a| doc.resolve(a)) else { return Ok(()) };
    let refs: Vec<pdfcraft_cos::ObjRef> = annots.as_array().map(|a| a.iter().filter_map(|o| if let Object::Ref(r) = o { Some(*r) } else { None }).collect()).unwrap_or_default();
    for r in refs {
        let a = doc.get(r);
        let Some(rect) = a.as_dict().and_then(|d| d.get(b"Rect")).map(|o| doc.resolve(o)) else { continue };
        let v: Vec<f64> = rect.as_array().map(|a| a.iter().filter_map(|x| doc.resolve(x).as_f64()).collect()).unwrap_or_default();
        if v.len() != 4 {
            continue;
        }
        let moved = vec![real(v[0] * k + tx), real(v[1] * k + ty), real(v[2] * k + tx), real(v[3] * k + ty)];
        doc.update_dict(r, |d| d.set(b"Rect".to_vec(), Object::Array(moved))).map_err(|e| format!("No se pudo reposicionar una anotación: {e}"))?;
    }
    Ok(())
}

/// Sets every page to `width_pt` x `height_pt` (portrait size; `orientation` 0 = like each source
/// page, 1 = vertical, 2 = horizontal). Content is scaled uniformly to fit and centred; the visible
/// area (CropBox) of the source is what is fitted. Returns the page count.
pub fn resize(bytes: &[u8], password: Option<&str>, width_pt: f64, height_pt: f64, orientation: i32) -> Result<(Vec<u8>, usize), String> {
    if !(width_pt.is_finite() && height_pt.is_finite() && width_pt >= 1.0 && height_pt >= 1.0) {
        return Err("El tamaño de página no es válido".into());
    }
    let (short, long) = (width_pt.min(height_pt), width_pt.max(height_pt));
    let mut doc = open(bytes, password)?;
    let pages = pdfcraft_model::pages(&doc);
    for page in &pages {
        let rot = page.rotation(&doc);
        let crop = page.crop(&doc);
        let (cw, ch) = (crop[2] - crop[0], crop[3] - crop[1]);
        let (disp_w, disp_h) = if rot % 180 == 0 { (cw, ch) } else { (ch, cw) };
        let landscape = match orientation {
            1 => false,
            2 => true,
            _ => disp_w > disp_h,
        };
        let (wd, hd) = if landscape { (long, short) } else { (short, long) };
        // The page keeps its /Rotate, so the stored box is the displayed target turned back.
        let (tw, th) = if rot % 180 == 0 { (wd, hd) } else { (hd, wd) };
        // Source units -> new points. (/UserUnit is dropped, so a unit of u points scales by u too.)
        let k = (tw / cw).min(th / ch);
        let tx = (tw - cw * k) / 2.0 - crop[0] * k;
        let ty = (th - ch * k) / 2.0 - crop[1] * k;
        let pre = format!(
            "q\n{k:.6} 0 0 {k:.6} {tx:.4} {ty:.4} cm\n{:.4} {:.4} {cw:.4} {ch:.4} re W n\n",
            crop[0], crop[1]
        );
        let mut list = content_list(&doc, page.obj);
        let open_ref = doc.add(Object::Stream(Stream::flate(pdfcraft_cos::Dict::new(), pre.as_bytes())));
        let close_ref = doc.add(Object::Stream(Stream::flate(pdfcraft_cos::Dict::new(), b"\nQ\n")));
        list.insert(0, Object::Ref(open_ref));
        list.push(Object::Ref(close_ref));
        let media = vec![real(0.0), real(0.0), real(tw), real(th)];
        doc.update_dict(page.obj, |d| {
            d.set(b"Contents".to_vec(), Object::Array(list));
            d.set(b"MediaBox".to_vec(), Object::Array(media.clone()));
            d.set(b"CropBox".to_vec(), Object::Array(media));
            for key in [&b"BleedBox"[..], b"TrimBox", b"ArtBox", b"UserUnit"] {
                d.remove(key);
            }
        })
        .map_err(|e| format!("No se pudo cambiar el tamaño: {e}"))?;
        move_annotations(&mut doc, page.obj, k, tx, ty)?;
    }
    Ok((save(&doc)?, pages.len()))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    const A4: (f64, f64) = (595.276, 841.89);

    fn cm_of(content: &str) -> Vec<f64> {
        let i = content.find(" cm").unwrap();
        let head = &content[..i];
        head.split_whitespace().rev().take(6).collect::<Vec<_>>().into_iter().rev().map(|t| t.parse().unwrap()).collect()
    }

    #[test]
    fn letter_portrait_to_a4_scales_and_centres() {
        let src = text_pdf(2, 612.0, 792.0, "");
        let (out, n) = resize(&src, None, A4.0, A4.1, 0).unwrap();
        assert_eq!(n, 2);
        assert_eq!(media_boxes(&out).len(), 2);
        let mb = media_boxes(&out)[0];
        assert!((mb[2] - A4.0).abs() < 0.01 && (mb[3] - A4.1).abs() < 0.01 && mb[0] == 0.0 && mb[1] == 0.0, "{mb:?}");
        let c = &page_contents(&out)[0];
        assert!(c.contains("Hola"));
        let m = cm_of(c);
        let k = (A4.0 / 612.0f64).min(A4.1 / 792.0);
        assert!((m[0] - k).abs() < 1e-3 && (m[3] - k).abs() < 1e-3, "{m:?}");
        assert!((m[4] - (A4.0 - 612.0 * k) / 2.0).abs() < 1e-2 && (m[5] - (A4.1 - 792.0 * k) / 2.0).abs() < 1e-2, "{m:?}");
        assert!(c.trim_end().ends_with('Q'));
    }

    #[test]
    fn landscape_source_stays_landscape_on_auto_and_follows_explicit() {
        let src = text_pdf(1, 800.0, 400.0, "");
        let auto = media_boxes(&resize(&src, None, A4.0, A4.1, 0).unwrap().0)[0];
        assert!((auto[2] - A4.1).abs() < 0.01 && (auto[3] - A4.0).abs() < 0.01, "{auto:?}");
        let port = media_boxes(&resize(&src, None, A4.0, A4.1, 1).unwrap().0)[0];
        assert!((port[2] - A4.0).abs() < 0.01 && (port[3] - A4.1).abs() < 0.01, "{port:?}");
    }

    #[test]
    fn rotated_page_keeps_rotation_and_swaps_raw_box() {
        let src = text_pdf(1, 400.0, 800.0, "/Rotate 90");
        let (out, _) = resize(&src, None, A4.0, A4.1, 0).unwrap();
        // Displayed landscape (800x400): target landscape; raw box is portrait-swapped.
        let mb = media_boxes(&out)[0];
        assert!((mb[2] - A4.0).abs() < 0.01 && (mb[3] - A4.1).abs() < 0.01, "{mb:?}");
        assert_eq!(page_numbers_of(&out, b"Rotate").len(), 1);
    }

    #[test]
    fn non_zero_origin_and_cropbox_are_normalised() {
        let src = text_pdf(1, 200.0, 300.0, "/CropBox [10 20 110 120]");
        let (out, _) = resize(&src, None, A4.0, A4.1, 0).unwrap();
        let m = cm_of(&page_contents(&out)[0]);
        // visible area 100x100 fitted to A4: k = A4.0/100, origin shift removes crop x0/y0.
        let k = A4.0 / 100.0;
        assert!((m[0] - k).abs() < 1e-3, "{m:?}");
        assert!((m[4] - (-10.0 * k)).abs() < 1e-2, "{m:?}");
        let cb = page_numbers_of(&out, b"CropBox")[0].clone().unwrap();
        assert!((cb[2] - A4.0).abs() < 0.01 && cb[0] == 0.0);
    }

    #[test]
    fn annotation_rect_follows_the_scaling() {
        let src = text_pdf(1, 200.0, 300.0, "");
        let (out, _) = resize(&src, None, 400.0, 600.0, 0).unwrap();
        // Rect [10 10 60 30] scaled by 2.
        let doc = pdfcraft_cos::Document::open_with_password(std::sync::Arc::new(out), None).unwrap();
        let p = &pdfcraft_model::pages(&doc)[0];
        let annots = doc.resolve(p.dict.get(b"Annots").unwrap());
        let a = doc.resolve(&annots.as_array().unwrap()[0]);
        let r: Vec<f64> = doc.resolve(a.as_dict().unwrap().get(b"Rect").unwrap()).as_array().unwrap().iter().map(|v| v.as_f64().unwrap()).collect();
        assert_eq!(r, vec![20.0, 20.0, 120.0, 60.0]);
    }

    #[test]
    fn garbage_is_error_and_bad_size_rejected() {
        assert!(resize(b"nope", None, 100.0, 100.0, 0).unwrap_err().contains("No se pudo abrir"));
        let src = text_pdf(1, 200.0, 300.0, "");
        assert!(resize(&src, None, 0.0, 100.0, 0).is_err());
    }
}
