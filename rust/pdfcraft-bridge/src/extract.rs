//! Extract images: pdfcraft-create `extract_images`; files are written to `out_dir`.

use pdfcraft_create::extract_images;
use pdfcraft_cos::Document;
use std::sync::Arc;

/// One extracted file and the skipped images.
#[derive(Debug, Default, PartialEq)]
pub struct Extracted {
    /// `(page_1_based, extension, bytes)` in document order.
    pub images: Vec<(usize, String, Vec<u8>)>,
    /// `(page_1_based, reason)`.
    pub skipped: Vec<(usize, String)>,
}

pub fn extract(bytes: &[u8], password: Option<&str>, min_side: u32) -> Result<Extracted, String> {
    let doc = Document::open_with_password(Arc::new(bytes.to_vec()), password.filter(|p| !p.is_empty()))
        .map_err(|e| format!("Cannot open PDF: {e}"))?;
    let pages: Vec<usize> = (0..pdfcraft_model::pages(&doc).len()).collect();
    let export = extract_images(&doc, &pages, min_side);
    let mut out = Extracted::default();
    for img in export.images {
        out.images.push((img.page + 1, img.extension.to_string(), img.data));
    }
    for (page, _obj, why) in export.skipped {
        out.skipped.push((page + 1, why));
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    #[test]
    fn extracts_embedded_image_as_png() {
        let r = extract(&image_pdf(2, 120, ""), None, 0).unwrap();
        assert_eq!(r.images.len(), 2);
        assert_eq!(r.images[0].0, 1);
        assert_eq!(r.images[0].1, "png");
        assert_eq!(&r.images[0].2[1..4], b"PNG");
        assert!(r.skipped.is_empty());
    }

    #[test]
    fn min_side_filters_small_images() {
        let r = extract(&image_pdf(1, 50, ""), None, 64).unwrap();
        assert!(r.images.is_empty());
        let r = extract(&image_pdf(1, 50, ""), None, 0).unwrap();
        assert_eq!(r.images.len(), 1);
    }

    #[test]
    fn jpeg2000_is_skipped_with_reason() {
        let r = extract(&jpx_pdf(), None, 0).unwrap();
        assert!(r.images.is_empty());
        assert_eq!(r.skipped.len(), 1);
        assert!(!r.skipped[0].1.is_empty());
    }

    #[test]
    fn garbage_is_error() {
        assert!(extract(b"nope", None, 0).is_err());
    }
}
