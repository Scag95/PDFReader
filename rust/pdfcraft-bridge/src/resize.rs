//! Resize pages (own code, authorized: odd/tasks/pdfcraft-libre.md S13).


use crate::edit_tools::{open, save};
use std::borrow::Cow;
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

/// Annotation entries holding page coordinates (x, y pairs): the box, ink strokes, markup quads,
/// line ends and polygon/polyline vertices.
const GEOMETRY_KEYS: [&[u8]; 5] = [b"Rect", b"InkList", b"QuadPoints", b"L", b"Vertices"];

/// `obj` (a flat array of numbers read as x, y pairs, or an array of such arrays) moved with the
/// content; `None` when it has another shape.
fn move_pairs(doc: &Document, obj: &Object, k: f64, tx: f64, ty: f64) -> Option<Object> {
    let obj = doc.resolve(obj);
    let items = obj.as_array()?;
    let resolved: Vec<_> = items.iter().map(|x| doc.resolve(x)).collect();
    if resolved.iter().all(|x| x.as_f64().is_some()) {
        let moved = resolved
            .iter()
            .enumerate()
            .map(|(i, x)| {
                let v = x.as_f64().unwrap_or(0.0);
                real(if i % 2 == 0 { v * k + tx } else { v * k + ty })
            })
            .collect();
        return Some(Object::Array(moved));
    }
    let nested: Option<Vec<Object>> = resolved.iter().map(|x| move_pairs(doc, x, k, tx, ty)).collect();
    nested.map(Object::Array)
}

/// The geometry entries of an annotation dictionary, moved (`x' = x*k + tx`, `y' = y*k + ty`).
fn moved_geometry(doc: &Document, annot: &pdfcraft_cos::Dict, k: f64, tx: f64, ty: f64) -> Vec<(&'static [u8], Object)> {
    GEOMETRY_KEYS.iter().filter_map(|key| annot.get(key).and_then(|v| move_pairs(doc, v, k, tx, ty)).map(|v| (*key, v))).collect()
}

fn apply(d: &mut pdfcraft_cos::Dict, entries: Vec<(&'static [u8], Object)>) {
    for (key, v) in entries {
        d.set(key.to_vec(), v);
    }
}

/// Moves the geometry of every annotation of the page (inline or indirect) with the content.
fn move_annotations(doc: &mut Document, page: pdfcraft_cos::ObjRef, k: f64, tx: f64, ty: f64) -> Result<(), String> {
    let fail = |e: pdfcraft_cos::CosError| format!("No se pudo reposicionar una anotación: {e}");
    let own = doc.get(page);
    let Some(annots_obj) = own.as_dict().and_then(|d| d.get(b"Annots")).cloned() else { return Ok(()) };
    let list = doc.resolve(&annots_obj);
    let Some(items) = list.as_array() else { return Ok(()) };
    let mut new_items = Vec::with_capacity(items.len());
    let mut inline_changed = false;
    for item in items {
        match item {
            Object::Ref(r) => {
                let a = doc.get(*r);
                if let Some(d) = a.as_dict() {
                    let entries = moved_geometry(doc, d, k, tx, ty);
                    if !entries.is_empty() {
                        doc.update_dict(*r, |d| apply(d, entries)).map_err(fail)?;
                    }
                }
                new_items.push(item.clone());
            }
            Object::Dict(d) => {
                let mut d = d.clone();
                let entries = moved_geometry(doc, &d, k, tx, ty);
                inline_changed |= !entries.is_empty();
                apply(&mut d, entries);
                new_items.push(Object::Dict(d));
            }
            other => new_items.push(other.clone()),
        }
    }
    if inline_changed {
        match annots_obj {
            Object::Ref(ar) => doc.set_existing(ar, Object::Array(new_items)).map_err(fail)?,
            _ => doc.update_dict(page, |d| d.set(b"Annots".to_vec(), Object::Array(new_items))).map_err(fail)?,
        }
    }
    Ok(())
}

/// Sets every page to `width_pt` x `height_pt` (portrait size; `orientation` 0 = like each source
/// page, 1 = vertical, 2 = horizontal). Content is scaled uniformly to fit and centred; the visible
/// area (CropBox) of the source is what is fitted. Returns the page count.
pub fn resize<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, width_pt: f64, height_pt: f64, orientation: i32) -> Result<(Vec<u8>, usize), String> {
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

    /// One-page PDF (200x300) whose only annotation is `annot`, inline or as an indirect object.
    fn annot_pdf(annot: &str, inline: bool) -> Vec<u8> {
        let page_annots = if inline { format!("[{annot}]") } else { "[5 0 R]".to_string() };
        let mut objs: Vec<Vec<u8>> = vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>".to_vec(),
            format!("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 300] /Contents 4 0 R /Annots {page_annots} >>").into_bytes(),
            stream("", b"q Q"),
        ];
        if !inline {
            objs.push(annot.as_bytes().to_vec());
        }
        assemble(objs)
    }

    /// Numbers of `key` (flattened) of the first annotation of page 1 in `out`.
    fn annot_numbers(out: &[u8], key: &[u8]) -> Vec<f64> {
        fn flat(doc: &pdfcraft_cos::Document, o: &Object, acc: &mut Vec<f64>) {
            let o = doc.resolve(o);
            match o.as_array() {
                Some(a) => a.iter().for_each(|x| flat(doc, x, acc)),
                None => acc.push(o.as_f64().unwrap()),
            }
        }
        let doc = pdfcraft_cos::Document::open_with_password(std::sync::Arc::new(out.to_vec()), None).unwrap();
        let p = &pdfcraft_model::pages(&doc)[0];
        let annots = doc.resolve(p.dict.get(b"Annots").unwrap());
        let a = doc.resolve(&annots.as_array().unwrap()[0]);
        let mut acc = Vec::new();
        flat(&doc, a.as_dict().unwrap().get(key).unwrap(), &mut acc);
        acc
    }

    #[test]
    fn ink_list_follows_the_scaling_indirect_and_inline() {
        for inline in [false, true] {
            let src = annot_pdf("<< /Type /Annot /Subtype /Ink /Rect [10 10 60 30] /InkList [[10 10 30 20] [50 30 60 10]] >>", inline);
            let (out, _) = resize(&src, None, 400.0, 600.0, 0).unwrap();
            assert_eq!(annot_numbers(&out, b"InkList"), vec![20.0, 20.0, 60.0, 40.0, 100.0, 60.0, 120.0, 20.0], "inline={inline}");
            assert_eq!(annot_numbers(&out, b"Rect"), vec![20.0, 20.0, 120.0, 60.0], "inline={inline}");
        }
    }

    #[test]
    fn quad_points_line_and_vertices_follow_the_scaling() {
        let cases: [(&str, &[u8], Vec<f64>); 3] = [
            ("<< /Subtype /Highlight /Rect [10 10 60 30] /QuadPoints [10 30 60 30 10 10 60 10] >>", b"QuadPoints", vec![20.0, 60.0, 120.0, 60.0, 20.0, 20.0, 120.0, 20.0]),
            ("<< /Subtype /Line /Rect [10 10 60 30] /L [10 10 60 30] >>", b"L", vec![20.0, 20.0, 120.0, 60.0]),
            ("<< /Subtype /PolyLine /Rect [10 10 60 30] /Vertices [10 10 35 30 60 10] >>", b"Vertices", vec![20.0, 20.0, 70.0, 60.0, 120.0, 20.0]),
        ];
        for (annot, key, want) in cases {
            for inline in [false, true] {
                let (out, _) = resize(&annot_pdf(annot, inline), None, 400.0, 600.0, 0).unwrap();
                assert_eq!(annot_numbers(&out, key), want, "{} inline={inline}", String::from_utf8_lossy(key));
            }
        }
    }

    #[test]
    fn centring_offset_applies_to_inline_annotations_too() {
        // 200x300 into 400x400: k = 4/3, centred horizontally: tx = (400 - 200*k)/2.
        let src = annot_pdf("<< /Subtype /Square /Rect [0 0 60 30] >>", true);
        let (out, _) = resize(&src, None, 400.0, 400.0, 0).unwrap();
        let r = annot_numbers(&out, b"Rect");
        let (k, tx) = (400.0 / 300.0, (400.0 - 200.0 * 400.0 / 300.0) / 2.0);
        assert!((r[0] - tx).abs() < 1e-6 && (r[2] - (60.0 * k + tx)).abs() < 1e-6 && (r[3] - 30.0 * k).abs() < 1e-6, "{r:?}");
    }

    #[test]
    fn garbage_is_error_and_bad_size_rejected() {
        assert!(resize(b"nope", None, 100.0, 100.0, 0).unwrap_err().contains("No se pudo abrir"));
        let src = text_pdf(1, 200.0, 300.0, "");
        assert!(resize(&src, None, 0.0, 100.0, 0).is_err());
    }
}
