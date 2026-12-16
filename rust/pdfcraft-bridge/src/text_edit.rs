//! Editar texto: the paragraphs on a page and rewriting one of them in place, all by pdfcraft-edit
//! (`text_blocks`, `TextSession`). A rewrite keeps the paragraph's font, size and colour and rewraps
//! the new text to the paragraph's width; when the font cannot show a character the engine sets it
//! in a substitute font and says which.

use crate::edit_tools::{open, save};
use pdfcraft_cos::Document;
use pdfcraft_edit::{text_blocks, BlockStyle, EditError, TextBlock, TextSession};
use std::borrow::Cow;

/// One paragraph as the app shows it: its box as fractions of the page as displayed (origin
/// top-left, after `/Rotate` and CropBox) and the text to edit, wraps joined with spaces.
#[derive(Debug, PartialEq)]
pub struct Paragraph {
    pub rect: [f64; 4],
    pub invisible: bool,
    pub text: String,
}

fn message(e: EditError, page: usize) -> String {
    match e {
        EditError::NoSuchPage(_) => format!("La página {} no existe", page + 1),
        e => format!("No se pudo editar el texto: {e}"),
    }
}

fn check_page(doc: &Document, page: usize) -> Result<(), String> {
    let count = pdfcraft_model::pages(doc).len();
    if page >= count {
        return Err(format!("La página {} no existe: el PDF tiene {count}", page + 1));
    }
    Ok(())
}

/// Maps a user-space rectangle to fractions `[left, top, right, bottom]` of the displayed page.
fn user_rect_to_display(doc: &Document, page: usize, r: [f64; 4]) -> Option<[f64; 4]> {
    let p = pdfcraft_model::page_at(doc, page)?;
    let (crop, unit, rotation) = (p.crop(doc), p.user_unit(doc), p.rotation(doc));
    let (cw, ch) = ((crop[2] - crop[0]) * unit, (crop[3] - crop[1]) * unit);
    let (dw, dh) = if rotation % 180 == 0 { (cw, ch) } else { (ch, cw) };
    if !(dw.is_finite() && dh.is_finite() && dw > 0.0 && dh > 0.0) {
        return None;
    }
    // Displayed points (bottom-left, y up) → user space is `view_matrix_for` scaled by 1/unit
    // (see `security::display_rect_to_user`); invert it.
    let m = pdfcraft_model::view_matrix_for(rotation, crop);
    let (a, b, c, d) = (m[0] / unit, m[1] / unit, m[2] / unit, m[3] / unit);
    let det = a * d - b * c;
    if det == 0.0 || !det.is_finite() {
        return None;
    }
    let to_display = |x: f64, y: f64| {
        let (x, y) = (x - m[4], y - m[5]);
        let dx = (d * x - c * y) / det;
        let dy = (-b * x + a * y) / det;
        [dx / dw, (dh - dy) / dh]
    };
    let (p0, p1) = (to_display(r[0], r[1]), to_display(r[2], r[3]));
    let out = [p0[0].min(p1[0]), p0[1].min(p1[1]), p0[0].max(p1[0]), p0[1].max(p1[1])];
    out.iter().all(|v| v.is_finite()).then_some(out)
}

/// The paragraphs on `page` (0-based), in the engine's order: their index is what [`apply`] takes.
pub fn paragraphs<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, page: usize) -> Result<Vec<Paragraph>, String> {
    let doc = open(bytes, password)?;
    check_page(&doc, page)?;
    let blocks = text_blocks(&doc, page).map_err(|e| message(e, page))?;
    blocks
        .iter()
        .map(|b| {
            let rect = user_rect_to_display(&doc, page, b.rect).ok_or_else(|| format!("No se pudo leer la geometría de la página {}", page + 1))?;
            Ok(Paragraph { rect, invisible: b.invisible, text: b.reflow_text.clone() })
        })
        .collect()
}

/// The paragraphs in the line format the app reads: one per line,
/// `left top right bottom invisible(0|1)` TAB text, with `\\`, tab and newline escaped.
pub fn paragraphs_text(list: &[Paragraph]) -> String {
    let mut out = String::new();
    for p in list {
        let text = p.text.replace('\\', "\\\\").replace('\t', "\\t").replace('\n', "\\n").replace('\r', "");
        out.push_str(&format!(
            "{:.5} {:.5} {:.5} {:.5} {}\t{}\n",
            p.rect[0],
            p.rect[1],
            p.rect[2],
            p.rect[3],
            u8::from(p.invisible),
            text
        ));
    }
    out
}

/// The style a plain text edit uses: the paragraph's own, except that invisible OCR text is drawn
/// in black over a white cover and only the words that change are redrawn (as the engine does).
fn style_for(block: &TextBlock) -> BlockStyle {
    let mut style = BlockStyle::default();
    if block.invisible {
        style.cover = Some([1.0, 1.0, 1.0]);
        style.color = Some([0.0, 0.0, 0.0]);
        style.changed_words_only = true;
    }
    style
}

fn session(doc: &Document, page: usize, block: usize, text: &str) -> Result<(TextSession, BlockStyle), String> {
    if text.trim().is_empty() {
        return Err("Escribe el texto del párrafo".into());
    }
    check_page(doc, page)?;
    let count = text_blocks(doc, page).map_err(|e| message(e, page))?.len();
    if block >= count {
        return Err(format!("El párrafo {} no existe en la página {}", block + 1, page + 1));
    }
    let s = TextSession::open(doc, page, block).map_err(|e| message(e, page))?;
    let style = style_for(s.source());
    Ok((s, style))
}

/// Whether `text` fits in paragraph `block`'s current box; `false` means the rewrapped text grows
/// past it (it can still be applied).
pub fn fits<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, page: usize, block: usize, text: &str) -> Result<bool, String> {
    let doc = open(bytes, password)?;
    let (s, style) = session(&doc, page, block, text)?;
    let layout = s.layout(text, &style).map_err(|e| message(e, page))?;
    Ok(!layout.overflow)
}

/// Rewrites paragraph `block` on `page` with `text`. Returns the new PDF and the substitute font the
/// engine used for characters the paragraph's font cannot show, if any.
pub fn apply<'a>(
    bytes: impl Into<Cow<'a, [u8]>>,
    password: Option<&str>,
    page: usize,
    block: usize,
    text: &str,
) -> Result<(Vec<u8>, Option<String>), String> {
    let mut doc = open(bytes, password)?;
    let (s, style) = session(&doc, page, block, text)?;
    let edit = s.commit(&mut doc, Some(text), &style).map_err(|e| message(e, page))?;
    Ok((save(&doc)?, edit.substituted))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    /// A 300x400 page with two paragraphs: "Hola mundo" at (20, 300) and "Adios" at (20, 100).
    fn two_paragraphs(extra: &str) -> Vec<u8> {
        assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R] /Count 1 >>".to_vec(),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".to_vec(),
            format!("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 400] /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> >> {extra} >>")
                .into_bytes(),
            stream("", b"BT /F1 12 Tf 20 300 Td (Hola mundo) Tj ET BT /F1 12 Tf 20 100 Td (Adios) Tj ET"),
        ])
    }

    fn texts(bytes: &[u8]) -> Vec<String> {
        paragraphs(bytes, None, 0).unwrap().into_iter().map(|p| p.text).collect()
    }

    #[test]
    fn lists_paragraphs_with_displayed_fractions() {
        let list = paragraphs(two_paragraphs(""), None, 0).unwrap();
        assert_eq!(list.iter().map(|p| p.text.as_str()).collect::<Vec<_>>(), ["Hola mundo", "Adios"]);
        let r = list[0].rect;
        // Left edge at x = 20 of 300; baseline 300 of 400 → about a quarter down from the top.
        assert!((r[0] - 20.0 / 300.0).abs() < 0.01, "{r:?}");
        assert!(r[1] > 0.15 && r[1] < 0.25 && r[3] > 0.22 && r[3] < 0.3 && r[1] < r[3], "{r:?}");
        assert!(r[2] > r[0] && r[2] < 0.5, "{r:?}");
        assert!(list[1].rect[1] > r[3], "the second paragraph is lower: {:?}", list[1].rect);
        assert!(!list[0].invisible);
    }

    #[test]
    fn rotated_page_fractions_follow_the_display() {
        // /Rotate 90: the horizontal line is shown vertical, so its box is taller than wide.
        let list = paragraphs(two_paragraphs("/Rotate 90"), None, 0).unwrap();
        let r = list[0].rect;
        assert!(r.iter().all(|v| (-0.01..=1.01).contains(v)), "{r:?}");
        let (w, h) = ((r[2] - r[0]) * 400.0, (r[3] - r[1]) * 300.0);
        assert!(h > w, "displayed {w}x{h}, {r:?}");
    }

    #[test]
    fn apply_rewrites_only_the_chosen_paragraph() {
        let (out, substituted) = apply(two_paragraphs(""), None, 0, 0, "Hola amigos").unwrap();
        assert_eq!(substituted, None);
        assert_eq!(texts(&out), ["Hola amigos", "Adios"]);
        assert!(!page_contents(&out)[0].contains("Hola mundo"));
    }

    #[test]
    fn apply_keeps_accents_in_the_paragraph_font() {
        let (out, substituted) = apply(two_paragraphs(""), None, 0, 1, "Adiós, señor").unwrap();
        assert_eq!(substituted, None);
        assert_eq!(texts(&out), ["Hola mundo", "Adiós, señor"]);
    }

    /// A two-row paragraph at (20, 300) with 14 pt leading, and "Adios" lower down.
    fn two_row_paragraph() -> Vec<u8> {
        assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R] /Count 1 >>".to_vec(),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 400] /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> >> >>".to_vec(),
            stream("", b"BT /F1 12 Tf 14 TL 20 300 Td (Primera linea del parrafo) Tj T* (y segunda linea) Tj ET BT /F1 12 Tf 20 100 Td (Adios) Tj ET"),
        ])
    }

    #[test]
    fn a_one_line_paragraph_that_grows_does_not_fit() {
        let src = two_paragraphs("");
        assert!(!fits(&src, None, 0, 0, "Hola mundo, este párrafo es bastante más largo").unwrap());
        assert!(fits(&src, None, 0, 0, "Hola").unwrap());
    }

    #[test]
    fn longer_text_rewraps_to_the_paragraph_width() {
        let src = two_row_paragraph();
        let list = paragraphs(&src, None, 0).unwrap();
        assert_eq!(list[0].text, "Primera linea del parrafo y segunda linea");
        let before = list[0].rect;
        let long = "Primera línea del párrafo, ahora con bastante más texto que antes y segunda línea";
        assert!(!fits(&src, None, 0, 0, long).unwrap());
        let (out, _) = apply(&src, None, 0, 0, long).unwrap();
        let after = paragraphs(&out, None, 0).unwrap();
        let p = after.iter().find(|p| p.text.starts_with("Primera línea del párrafo, ahora")).expect("rewritten paragraph");
        assert!(p.rect[2] - p.rect[0] <= before[2] - before[0] + 0.02, "wrapped to the old width: {:?} vs {before:?}", p.rect);
        assert!(p.rect[3] - p.rect[1] > (before[3] - before[1]) * 1.5, "more than one row: {:?}", p.rect);
        assert_eq!(p.text, long);
    }

    #[test]
    fn reports_a_substitute_font_for_characters_the_font_lacks() {
        let (out, substituted) = apply(two_paragraphs(""), None, 0, 1, "Adios Ω").unwrap();
        assert!(substituted.is_some(), "Ω is not in WinAnsi Helvetica");
        assert!(texts(&out)[1].contains('Ω'), "{:?}", texts(&out));
    }

    #[test]
    fn errors_are_spanish_and_leave_nothing_written() {
        let src = two_paragraphs("");
        assert_eq!(paragraphs(&src, None, 3).unwrap_err(), "La página 4 no existe: el PDF tiene 1");
        assert_eq!(apply(&src, None, 0, 9, "x").unwrap_err(), "El párrafo 10 no existe en la página 1");
        assert_eq!(apply(&src, None, 0, 0, "  ").unwrap_err(), "Escribe el texto del párrafo");
        assert_eq!(fits(&src, None, 1, 0, "x").unwrap_err(), "La página 2 no existe: el PDF tiene 1");
        assert!(paragraphs(b"nope".as_slice(), None, 0).unwrap_err().starts_with("No se pudo abrir el PDF"));
    }

    #[test]
    fn protected_pdf_needs_its_password() {
        let src = two_paragraphs("");
        let locked = crate::security::protect(&src, None, "abc", "owner", true, true, true).unwrap();
        assert!(paragraphs(&locked, None, 0).is_err());
        let (out, _) = apply(&locked, Some("abc"), 0, 1, "Chao").unwrap();
        assert!(paragraphs(&out, None, 0).is_err(), "output stays encrypted");
        let list = paragraphs(&out, Some("abc"), 0).unwrap();
        assert_eq!(list[1].text, "Chao");
    }

    #[test]
    fn line_format_escapes_text() {
        let s = paragraphs_text(&[Paragraph { rect: [0.1, 0.2, 0.3, 0.4], invisible: true, text: "a\tb\nc\\d".into() }]);
        assert_eq!(s, "0.10000 0.20000 0.30000 0.40000 1\ta\\tb\\nc\\\\d\n");
    }
}
