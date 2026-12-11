//! Extract images: pdfcraft-create `extract_images`, one page at a time; every image is written
//! to the output directory as soon as it is produced (nothing accumulates in memory).
//!
//! Manifest contract with Kotlin (`parseExtractManifest` in `ConvertHelpers.kt`), one line each:
//! `I\t<page 1-based>\t<ext>\t<file path>` and `S\t<page 1-based>\t<reason>`.

use pdfcraft_create::extract_images;
use pdfcraft_cos::Document;
use std::collections::HashSet;
use std::sync::Arc;

/// Manifest line of an extracted image.
pub fn image_line(page: usize, ext: &str, file: &str) -> String {
    format!("I\t{page}\t{ext}\t{file}")
}

/// Manifest line of a skipped image (tabs/newlines in the reason would break the format).
pub fn skipped_line(page: usize, why: &str) -> String {
    format!("S\t{page}\t{}", why.replace(['\t', '\n'], " "))
}

/// Extracts the images of `bytes` into `dir` as `p<page>_<n>.<ext>`; returns the manifest
/// (all `I` lines in document order, then the `S` lines). Images are written one by one.
pub fn extract_to_dir(bytes: &[u8], password: Option<&str>, min_side: u32, dir: &str) -> Result<Vec<String>, String> {
    let doc = Document::open_with_password(Arc::new(bytes.to_vec()), password.filter(|p| !p.is_empty()))
        .map_err(|e| format!("Cannot open PDF: {e}"))?;
    let page_count = pdfcraft_model::pages(&doc).len();
    let mut lines = Vec::new();
    let mut skipped = Vec::new();
    let mut seen = HashSet::new();
    let mut n = 0usize;
    for p in 0..page_count {
        // One page per call keeps only that page's images in memory; `seen` keeps the
        // "each image once, on the first page using it" rule across pages.
        let export = extract_images(&doc, &[p], min_side);
        for img in export.images {
            if !seen.insert(img.object) {
                continue;
            }
            n += 1;
            let ext = img.extension;
            let file = format!("{dir}/p{}_{n}.{ext}", img.page + 1);
            std::fs::write(&file, &img.data).map_err(|e| format!("Failed saving image: {e}"))?;
            lines.push(image_line(img.page + 1, ext, &file));
        }
        for (page, obj, why) in export.skipped {
            if seen.insert(obj) {
                skipped.push(skipped_line(page + 1, &why));
            }
        }
    }
    lines.extend(skipped);
    Ok(lines)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;

    fn scratch(name: &str) -> String {
        let d = std::env::temp_dir().join(format!("pdfcraft_extract_{name}_{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&d);
        std::fs::create_dir_all(&d).unwrap();
        d.to_string_lossy().into_owned()
    }

    #[test]
    fn manifest_format_matches_kotlin_parser() {
        assert_eq!(image_line(3, "png", "/tmp/x/p3_1.png"), "I\t3\tpng\t/tmp/x/p3_1.png");
        assert_eq!(skipped_line(2, "JPEG 2000 not supported"), "S\t2\tJPEG 2000 not supported");
        // Tabs/newlines in a reason must not add fields or lines.
        assert_eq!(skipped_line(1, "a\tb\nc"), "S\t1\ta b c");
        // A path with a tab stays in the last field (Kotlin re-joins fields from index 3).
        assert_eq!(image_line(1, "jpg", "/a\tb.jpg").split('\t').count(), 5);
    }

    #[test]
    fn writes_each_image_and_returns_manifest() {
        let dir = scratch("ok");
        let lines = extract_to_dir(&image_pdf(2, 120, ""), None, 0, &dir).unwrap();
        assert_eq!(lines.len(), 2);
        for (i, l) in lines.iter().enumerate() {
            let f: Vec<&str> = l.split('\t').collect();
            assert_eq!(f[0], "I");
            assert_eq!(f[1], (i + 1).to_string());
            assert_eq!(f[2], "png");
            assert_eq!(f[3], format!("{dir}/p{}_{}.png", i + 1, i + 1));
            assert_eq!(&std::fs::read(f[3]).unwrap()[1..4], b"PNG");
        }
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn min_side_filters_small_images() {
        let dir = scratch("min");
        assert!(extract_to_dir(&image_pdf(1, 50, ""), None, 64, &dir).unwrap().is_empty());
        assert_eq!(extract_to_dir(&image_pdf(1, 50, ""), None, 0, &dir).unwrap().len(), 1);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn jpeg2000_is_skipped_with_reason() {
        let dir = scratch("jpx");
        let lines = extract_to_dir(&jpx_pdf(), None, 0, &dir).unwrap();
        assert_eq!(lines.len(), 1);
        let f: Vec<&str> = lines[0].splitn(3, '\t').collect();
        assert_eq!((f[0], f[1]), ("S", "1"));
        assert!(!f[2].is_empty());
        assert_eq!(std::fs::read_dir(&dir).unwrap().count(), 0);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn garbage_is_error() {
        assert!(extract_to_dir(b"nope", None, 0, "/nonexistent").is_err());
    }

    #[test]
    fn unwritable_dir_is_error() {
        let r = extract_to_dir(&image_pdf(1, 120, ""), None, 0, "/nonexistent/dir");
        assert!(r.unwrap_err().starts_with("Failed saving image"));
    }
}
