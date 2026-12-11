//! Viewer outline export: one line per outline item, `depth\tpageIndex\ttitle`.
//! The outline itself is read by pdfcraft-organize (`bookmarks`); nothing is parsed here.

use pdfcraft_cos::Document;

/// Replaces tabs and line breaks so a title stays on one line / one field.
fn clean_title(title: &str) -> String {
    title
        .chars()
        .map(|c| if c == '\t' || c == '\n' || c == '\r' { ' ' } else { c })
        .collect()
}

/// `depth\tpageIndex\ttitle` per item, joined by `\n` (no trailing newline); depth is 0-based,
/// pageIndex is 0-based or -1 when the destination does not resolve; `""` without an outline.
pub fn outline_lines(doc: &Document) -> String {
    pdfcraft_organize::bookmarks(doc)
        .iter()
        .map(|b| {
            let depth = b.path.len().saturating_sub(1);
            let page = b.page.map(|p| p as i64).unwrap_or(-1);
            format!("{depth}\t{page}\t{}", clean_title(&b.title))
        })
        .collect::<Vec<_>>()
        .join("\n")
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::{assemble, stream};
    use std::sync::Arc;

    fn open(bytes: Vec<u8>) -> Document {
        Document::open_with_password(Arc::new(bytes), None).unwrap()
    }

    fn two_pages(catalog_extra: &str, outline_objs: Vec<Vec<u8>>) -> Vec<u8> {
        // 1 catalog, 2 pages, 3 page A, 4 page B, 5 contents, 6.. outline objects
        let mut objs = vec![
            format!("<< /Type /Catalog /Pages 2 0 R {catalog_extra} >>").into_bytes(),
            b"<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 5 0 R >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 5 0 R >>".to_vec(),
            stream("", b"q Q"),
        ];
        objs.extend(outline_objs);
        assemble(objs)
    }

    #[test]
    fn exports_nested_named_and_unresolved_items() {
        // 6 root, 7 "Capítulo 1" (page 1, child 8 via named dest -> page 2), 9 unresolved, 10 tab/newline title
        let outline = vec![
            b"<< /Type /Outlines /First 7 0 R /Last 10 0 R /Count 4 >>".to_vec(),
            b"<< /Title (Cap\\355tulo 1) /Parent 6 0 R /Next 9 0 R /First 8 0 R /Last 8 0 R /Count 1 /Dest [3 0 R /Fit] >>".to_vec(),
            b"<< /Title (Secci\\363n named) /Parent 7 0 R /Dest (chap) >>".to_vec(),
            b"<< /Title (Roto) /Parent 6 0 R /Prev 7 0 R /Next 10 0 R /Dest (nowhere) >>".to_vec(),
            b"<< /Title (A\\tB\\nC) /Parent 6 0 R /Prev 9 0 R /Dest [4 0 R /Fit] >>".to_vec(),
        ];
        let bytes = two_pages("/Outlines 6 0 R /Dests << /chap [4 0 R /Fit] >>", outline);
        let got = outline_lines(&open(bytes));
        assert_eq!(got, "0\t0\tCapítulo 1\n1\t1\tSección named\n0\t-1\tRoto\n0\t1\tA B C");
    }

    #[test]
    fn no_outline_is_empty_string() {
        let bytes = two_pages("", vec![]);
        assert_eq!(outline_lines(&open(bytes)), "");
    }
}
