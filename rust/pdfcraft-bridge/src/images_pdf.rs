//! Image -> PDF: pdfcraft-create `from_images_with`, plus the page margin (own code).

use pdfcraft_create::{from_images_with, ImagePage, ImageResolution};
use pdfcraft_cos::{write_full, SaveOptions};
use pdfcraft_organize::{set_page_box, BoxSpec, PageBox};

/// Page layout requested by the UI. `mode` 0 = page fits the image; 1 = fixed `width`x`height` pt.
#[derive(Clone, Copy, Debug)]
pub struct Layout {
    pub mode: i32,
    pub width: f64,
    pub height: f64,
    /// Let pdfcraft turn the sheet to match each image (orientation "Auto").
    pub turn: bool,
    /// Margin in points on every side.
    pub margin: f64,
}

pub fn images_to_pdf(paths: &[String], layout: Layout) -> Result<Vec<u8>, String> {
    if paths.is_empty() {
        return Err("Se necesita al menos una imagen".into());
    }
    let mut images = Vec::with_capacity(paths.len());
    for p in paths {
        let bytes = std::fs::read(p).map_err(|e| format!("Cannot read image {p}: {e}"))?;
        images.push((p.rsplit('/').next().unwrap_or(p).to_string(), bytes));
    }
    let m = layout.margin.max(0.0);
    // Own code (authorized): pdfcraft lays the image out inside a box smaller by the margin on every
    // side; the media box is then grown by the margin around it, so the content keeps its place.
    let page = if layout.mode == 1 {
        ImagePage::fixed(((layout.width - 2.0 * m).max(3.0), (layout.height - 2.0 * m).max(3.0)), layout.turn)
    } else {
        ImagePage::Image
    };
    let mut doc = from_images_with(&images, ImageResolution::Embedded, page).map_err(|e| format!("Failed to create PDF: {e}"))?;
    if m > 0.0 {
        let boxes = pdfcraft_organize::page_boxes(&doc).map_err(|e| e.to_string())?;
        for (i, b) in boxes.iter().enumerate() {
            let r = [b[0][0] - m, b[0][1] - m, b[0][2] + m, b[0][3] + m];
            set_page_box(&mut doc, &[i], PageBox::Media, BoxSpec::Rect(r)).map_err(|e| format!("Failed to set margin: {e}"))?;
        }
    }
    write_full(&doc, &SaveOptions::default()).map_err(|e| format!("Failed writing PDF bytes: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    fn lay(mode: i32, w: f64, h: f64, turn: bool, margin: f64) -> Layout {
        Layout { mode, width: w, height: h, turn, margin }
    }

    #[test]
    fn one_page_per_image_fit_without_margin() {
        let a = tmp("a.bmp", &bmp(144, 72, [255, 0, 0]));
        let b = tmp("b.bmp", &bmp(72, 144, [0, 255, 0]));
        let out = images_to_pdf(&[a, b], lay(0, 0.0, 0.0, false, 0.0)).unwrap();
        let boxes = media_boxes(&out);
        assert_eq!(boxes.len(), 2);
        assert_eq!(boxes[0], [0.0, 0.0, 144.0, 72.0]);
        assert_eq!(boxes[1], [0.0, 0.0, 72.0, 144.0]);
    }

    #[test]
    fn margin_makes_page_larger_than_image_box() {
        let a = tmp("m.bmp", &bmp(144, 72, [0, 0, 255]));
        let out = images_to_pdf(&[a], lay(0, 0.0, 0.0, false, 28.0)).unwrap();
        let b = media_boxes(&out)[0];
        assert_eq!((b[2] - b[0], b[3] - b[1]), (144.0 + 56.0, 72.0 + 56.0));
    }

    #[test]
    fn fixed_a4_keeps_page_size_with_margin_and_turns() {
        let a = tmp("w.bmp", &bmp(200, 100, [9, 9, 9]));
        let out = images_to_pdf(&[a.clone()], lay(1, 595.0, 842.0, true, 28.0)).unwrap();
        let b = media_boxes(&out)[0];
        assert_eq!((b[2] - b[0], b[3] - b[1]), (842.0, 595.0));
        let out = images_to_pdf(&[a], lay(1, 595.0, 842.0, false, 0.0)).unwrap();
        let b = media_boxes(&out)[0];
        assert_eq!((b[2] - b[0], b[3] - b[1]), (595.0, 842.0));
    }

    #[test]
    fn bad_image_and_empty_are_errors() {
        let g = tmp("g.bmp", b"garbage");
        assert!(images_to_pdf(&[g], lay(0, 0.0, 0.0, false, 0.0)).is_err());
        assert!(images_to_pdf(&[], lay(0, 0.0, 0.0, false, 0.0)).is_err());
    }
}
