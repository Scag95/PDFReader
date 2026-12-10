//! Merging several PDF files into one (pure Rust, host-testable).

use pdfcraft_cos::{write_full, Document, SaveOptions};
use pdfcraft_organize::combine;
use std::sync::Arc;

/// Merges the PDFs at `paths` (in order) into one document and returns its bytes.
/// `passwords[i]` is the optional password of `paths[i]` (a shorter slice means "no password").
pub fn merge_files(paths: &[String], passwords: &[Option<String>]) -> Result<Vec<u8>, String> {
    if paths.len() < 2 {
        return Err("Se necesitan al menos 2 PDF para unir".into());
    }
    let mut docs: Vec<(String, Document)> = Vec::with_capacity(paths.len());
    for (i, path) in paths.iter().enumerate() {
        let bytes = std::fs::read(path).map_err(|e| format!("Cannot read PDF file {path}: {e}"))?;
        let pwd = passwords.get(i).and_then(|p| p.as_deref()).filter(|p| !p.is_empty());
        let doc = Document::open_with_password(Arc::new(bytes), pwd)
            .map_err(|e| format!("Cannot open PDF {path}: {e}"))?;
        let title = std::path::Path::new(path)
            .file_stem()
            .map(|s| s.to_string_lossy().into_owned())
            .unwrap_or_else(|| format!("PDF {}", i + 1));
        docs.push((title, doc));
    }
    let sources: Vec<(&str, &Document)> = docs.iter().map(|(t, d)| (t.as_str(), d)).collect();
    let merged = combine(&sources).map_err(|e| format!("Failed to merge PDFs: {e}"))?;
    write_full(&merged, &SaveOptions::default()).map_err(|e| format!("Failed writing PDF bytes: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use pdfcraft_render::inspect;
    use std::path::PathBuf;

    /// Builds a minimal valid PDF whose page `i` has MediaBox `[0 0 widths[i] 200]`
    /// and shows the text "P<widths[i]>".
    pub fn build_pdf(widths: &[u32]) -> Vec<u8> {
        let n = widths.len();
        let mut objs: Vec<String> = Vec::new();
        objs.push("<< /Type /Catalog /Pages 2 0 R >>".into());
        let kids: Vec<String> = (0..n).map(|i| format!("{} 0 R", 4 + i * 2)).collect();
        objs.push(format!("<< /Type /Pages /Kids [{}] /Count {} >>", kids.join(" "), n));
        objs.push("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".into());
        for (i, w) in widths.iter().enumerate() {
            let content_id = 5 + i * 2;
            objs.push(format!(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {w} 200] /Contents {content_id} 0 R /Resources << /Font << /F1 3 0 R >> >> >>"
            ));
            let s = format!("BT /F1 12 Tf 10 100 Td (P{w}) Tj ET");
            objs.push(format!("<< /Length {} >>\nstream\n{}\nendstream", s.len(), s));
        }
        let mut out = b"%PDF-1.4\n".to_vec();
        let mut offs = Vec::new();
        for (i, o) in objs.iter().enumerate() {
            offs.push(out.len());
            out.extend_from_slice(format!("{} 0 obj\n{}\nendobj\n", i + 1, o).as_bytes());
        }
        let xref = out.len();
        out.extend_from_slice(format!("xref\n0 {}\n0000000000 65535 f \n", objs.len() + 1).as_bytes());
        for o in offs {
            out.extend_from_slice(format!("{o:010} 00000 n \n").as_bytes());
        }
        out.extend_from_slice(
            format!("trailer\n<< /Size {} /Root 1 0 R >>\nstartxref\n{}\n%%EOF\n", objs.len() + 1, xref).as_bytes(),
        );
        out
    }

    fn tmp(name: &str, bytes: &[u8]) -> String {
        let mut p: PathBuf = std::env::temp_dir();
        p.push(format!("pdfcraft_merge_test_{}_{}", std::process::id(), name));
        std::fs::write(&p, bytes).unwrap();
        p.to_string_lossy().into_owned()
    }

    fn widths_of(bytes: Vec<u8>) -> Vec<u32> {
        let info = inspect(Arc::new(bytes), None).expect("merged output must parse");
        info.pages.iter().map(|p| p.width.round() as u32).collect()
    }

    #[test]
    fn fixture_is_valid() {
        assert_eq!(widths_of(build_pdf(&[300, 400])), vec![300, 400]);
    }

    #[test]
    fn merge_sums_pages_and_keeps_order() {
        let a = tmp("a.pdf", &build_pdf(&[300, 310]));
        let b = tmp("b.pdf", &build_pdf(&[400]));
        let c = tmp("c.pdf", &build_pdf(&[500, 510, 520]));
        let out = merge_files(&[b.clone(), a.clone(), c.clone()], &[]).unwrap();
        assert_eq!(widths_of(out), vec![400, 300, 310, 500, 510, 520]);
        for p in [a, b, c] {
            let _ = std::fs::remove_file(p);
        }
    }

    #[test]
    fn merge_bad_path_is_error() {
        let a = tmp("ok.pdf", &build_pdf(&[300]));
        let r = merge_files(&[a.clone(), "/nonexistent/zzz.pdf".into()], &[]);
        assert!(r.is_err());
        let _ = std::fs::remove_file(a);
    }

    #[test]
    fn merge_garbage_file_is_error() {
        let a = tmp("ok2.pdf", &build_pdf(&[300]));
        let g = tmp("garbage.pdf", b"not a pdf");
        assert!(merge_files(&[a.clone(), g.clone()], &[]).is_err());
        let _ = std::fs::remove_file(a);
        let _ = std::fs::remove_file(g);
    }

    #[test]
    fn merge_requires_two_files() {
        let a = tmp("one.pdf", &build_pdf(&[300]));
        assert!(merge_files(&[a.clone()], &[]).is_err());
        let _ = std::fs::remove_file(a);
    }
}
