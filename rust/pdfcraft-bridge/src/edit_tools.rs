//! Editar tools: watermark, page numbers, crop, flatten (pdfcraft-edit / pdfcraft-organize).

use pdfcraft_cos::{write_full, Document, SaveOptions};
use pdfcraft_edit::{add_header_footer, add_watermark, Context, HeaderFooter, Watermark};
use pdfcraft_organize::{set_page_box, BoxSpec, PageBox};
use std::sync::Arc;

pub(crate) fn open(bytes: &[u8], password: Option<&str>) -> Result<Document, String> {
    Document::open_with_password(Arc::new(bytes.to_vec()), password.filter(|p| !p.is_empty()))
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

pub fn watermark(bytes: &[u8], password: Option<&str>, o: &WatermarkOpts, pages: Option<&[usize]>) -> Result<(Vec<u8>, usize), String> {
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
pub fn page_numbers(
    bytes: &[u8],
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
pub fn crop(bytes: &[u8], password: Option<&str>, m: [f64; 4], pages: Option<&[usize]>) -> Result<(Vec<u8>, usize), String> {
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
pub fn flatten(bytes: &[u8], password: Option<&str>, comments: bool, fields: bool) -> Result<(Vec<u8>, usize), String> {
    let mut doc = open(bytes, password)?;
    let pages = select(&doc, None)?;
    let n = pdfcraft_edit::flatten(&mut doc, &pages, comments, fields).map_err(|e| format!("No se pudo aplanar: {e}"))?;
    Ok((save(&doc)?, n))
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
}
