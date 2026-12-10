//! Grayscale: pdfcraft-edit `convert_colours` with pdfcraft-optimize `recolour_image`.

use pdfcraft_cos::{write_full, Document, SaveOptions};
use pdfcraft_edit::{convert_colours, ColourTarget, ConvertColours};
use pdfcraft_optimize::{recolour_image, ImageTarget};
use std::sync::Arc;

/// Returns the grayscale PDF and how many images stayed in colour.
pub fn grayscale(bytes: &[u8], password: Option<&str>, annotations: bool) -> Result<(Vec<u8>, usize), String> {
    let mut doc = Document::open_with_password(Arc::new(bytes.to_vec()), password.filter(|p| !p.is_empty()))
        .map_err(|e| format!("Cannot open PDF: {e}"))?;
    let pages: Vec<usize> = (0..pdfcraft_model::pages(&doc).len()).collect();
    let settings = ConvertColours { target: ColourTarget::Gray, annotations, ..ConvertColours::default() };
    let mut recolour = |d: &Document, s: &pdfcraft_cos::Stream, _t: ColourTarget| recolour_image(d, s, ImageTarget::Gray);
    let done = convert_colours(&mut doc, &pages, &settings, &mut recolour).map_err(|e| format!("Failed to convert to grayscale: {e}"))?;
    let out = write_full(&doc, &SaveOptions::default()).map_err(|e| format!("Failed writing PDF bytes: {e}"))?;
    Ok((out, done.images_left))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    #[test]
    fn removes_rgb_operators_and_recolours_images() {
        let src = image_pdf(1, 100, "");
        assert!(page_contents(&src)[0].contains(" rg"));
        let (out, left) = grayscale(&src, None, false).unwrap();
        let c = &page_contents(&out)[0];
        assert!(!c.contains(" rg"), "{c}");
        assert!(c.contains(" g"), "{c}");
        assert_eq!(left, 0);
        assert_eq!(media_boxes(&out).len(), 1);
    }

    #[test]
    fn reports_images_left_in_colour() {
        // A colour-key /Mask is not handled by recolour_image: the image stays in colour.
        let src = image_pdf(1, 100, "/Mask [0 0 0 0 0 0]");
        let (_out, left) = grayscale(&src, None, false).unwrap();
        assert_eq!(left, 1);
    }

    #[test]
    fn garbage_is_error() {
        assert!(grayscale(b"nope", None, false).is_err());
    }
}
