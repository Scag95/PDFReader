//! Compress PDF: pdfcraft-optimize with three levels.

use pdfcraft_cos::{write_full, Document, SaveOptions};
use pdfcraft_optimize::{optimize, Compression, ImageSettings, Preset, Settings};
use std::sync::Arc;

/// Level 0 "Baja" (gentle): 200 ppi above 300, JPEG 80.
/// Level 1 "Media": [`Preset::Standard`] (150 ppi above 225, JPEG 60).
/// Level 2 "Alta": Mobile geometry (96 ppi above 144) with JPEG 45.
pub fn settings_for(level: i32) -> Settings {
    match level {
        0 => {
            let img = ImageSettings { downsample: true, target_ppi: 200.0, above_ppi: 300.0, compression: Compression::Jpeg(80) };
            Settings { color: img, gray: img, ..Settings::default() }
        }
        2 => {
            let img = ImageSettings { compression: Compression::Jpeg(45), ..ImageSettings::MOBILE };
            Settings { color: img, gray: img, ..Preset::Mobile.settings() }
        }
        _ => Preset::Standard.settings(),
    }
}

/// Optimizes `bytes` and returns the new PDF.
pub fn compress(bytes: &[u8], password: Option<&str>, level: i32) -> Result<Vec<u8>, String> {
    let mut doc = Document::open_with_password(Arc::new(bytes.to_vec()), password.filter(|p| !p.is_empty()))
        .map_err(|e| format!("Cannot open PDF: {e}"))?;
    let settings = settings_for(level);
    optimize(&mut doc, &settings).map_err(|e| format!("Failed to compress PDF: {e}"))?;
    let opts = SaveOptions { object_streams: settings.effective_object_streams(), ..SaveOptions::default() };
    write_full(&doc, &opts).map_err(|e| format!("Failed writing PDF bytes: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    #[test]
    fn compress_keeps_pages_and_shrinks_large_image() {
        let src = image_pdf(2, 600, "");
        for level in 0..=2 {
            let out = compress(&src, None, level).expect("compress");
            assert_eq!(media_boxes(&out).len(), 2, "level {level}");
            assert!(out.len() < src.len() / 2, "level {level}: {} -> {}", src.len(), out.len());
        }
    }

    #[test]
    fn higher_level_is_not_bigger() {
        let src = image_pdf(1, 800, "");
        let low = compress(&src, None, 0).unwrap().len();
        let high = compress(&src, None, 2).unwrap().len();
        assert!(high <= low, "{high} > {low}");
    }

    #[test]
    fn compress_garbage_is_error() {
        assert!(compress(b"nope", None, 1).is_err());
    }
}
