//! Fixtures for host unit tests: PDFs with raw images and tiny BMPs, built by hand.
#![cfg(test)]

use pdfcraft_cos::{Document, Object};
use std::sync::Arc;

/// A noisy-ish RGB pattern of `w`x`h` pixels (hard to compress losslessly).
pub fn rgb_pixels(w: usize, h: usize) -> Vec<u8> {
    let mut v = Vec::with_capacity(w * h * 3);
    let mut seed = 12345u32;
    for y in 0..h {
        for x in 0..w {
            seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
            let n = (seed >> 24) as u8 / 4;
            v.push(((x * 255 / w) as u8).saturating_add(n));
            v.push(((y * 255 / h) as u8).saturating_add(n));
            v.push(128u8.saturating_add(n));
        }
    }
    v
}

/// Builds a PDF from raw objects (1-based numbering; object 1 must be the catalog).
pub fn assemble(objs: Vec<Vec<u8>>) -> Vec<u8> {
    let mut out = b"%PDF-1.4\n".to_vec();
    let mut offs = Vec::new();
    for (i, o) in objs.iter().enumerate() {
        offs.push(out.len());
        out.extend_from_slice(format!("{} 0 obj\n", i + 1).as_bytes());
        out.extend_from_slice(o);
        out.extend_from_slice(b"\nendobj\n");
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

pub fn stream(dict: &str, data: &[u8]) -> Vec<u8> {
    let mut o = format!("<< {dict} /Length {} >>\nstream\n", data.len()).into_bytes();
    o.extend_from_slice(data);
    o.extend_from_slice(b"\nendstream");
    o
}

/// `pages` pages of 200x200 pt, each drawing one `px`x`px` unencoded 8-bit RGB image (extra image
/// dict entries in `image_extra`, e.g. "/Mask [0 0 0 0 0 0]") scaled to 100 pt, plus a red square.
pub fn image_pdf(pages: usize, px: usize, image_extra: &str) -> Vec<u8> {
    let mut objs: Vec<Vec<u8>> = vec![b"<< /Type /Catalog /Pages 2 0 R >>".to_vec()];
    let kids: Vec<String> = (0..pages).map(|i| format!("{} 0 R", 3 + i * 3)).collect();
    objs.push(format!("<< /Type /Pages /Kids [{}] /Count {pages} >>", kids.join(" ")).into_bytes());
    for i in 0..pages {
        let page = 3 + i * 3;
        objs.push(
            format!(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents {} 0 R /Resources << /XObject << /Im0 {} 0 R >> >> >>",
                page + 1,
                page + 2
            )
            .into_bytes(),
        );
        objs.push(stream("", b"1 0 0 rg 0 0 50 50 re f q 100 0 0 100 50 50 cm /Im0 Do Q"));
        objs.push(stream(
            &format!("/Type /XObject /Subtype /Image /Width {px} /Height {px} /ColorSpace /DeviceRGB /BitsPerComponent 8 {image_extra}"),
            &rgb_pixels(px, px),
        ));
    }
    assemble(objs)
}

/// A PDF with one page and one fake JPEG 2000 image (not decodable).
pub fn jpx_pdf() -> Vec<u8> {
    assemble(vec![
        b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>".to_vec(),
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R /Resources << /XObject << /Im0 5 0 R >> >> >>".to_vec(),
        stream("", b"q 100 0 0 100 50 50 cm /Im0 Do Q"),
        stream("/Type /XObject /Subtype /Image /Width 100 /Height 100 /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /JPXDecode", &[0u8; 64]),
    ])
}

/// A solid-colour 24-bit BMP of `w`x`h` pixels.
pub fn bmp(w: u32, h: u32, rgb: [u8; 3]) -> Vec<u8> {
    let row = ((w * 3 + 3) / 4 * 4) as usize;
    let size = 54 + row * h as usize;
    let mut v = Vec::with_capacity(size);
    v.extend_from_slice(b"BM");
    v.extend_from_slice(&(size as u32).to_le_bytes());
    v.extend_from_slice(&[0; 4]);
    v.extend_from_slice(&54u32.to_le_bytes());
    v.extend_from_slice(&40u32.to_le_bytes());
    v.extend_from_slice(&(w as i32).to_le_bytes());
    v.extend_from_slice(&(h as i32).to_le_bytes());
    v.extend_from_slice(&1u16.to_le_bytes());
    v.extend_from_slice(&24u16.to_le_bytes());
    v.extend_from_slice(&[0; 24]);
    for _ in 0..h {
        let mut r = Vec::new();
        for _ in 0..w {
            r.extend_from_slice(&[rgb[2], rgb[1], rgb[0]]);
        }
        r.resize(row, 0);
        v.extend_from_slice(&r);
    }
    v
}

pub fn tmp(name: &str, bytes: &[u8]) -> String {
    let mut p = std::env::temp_dir();
    p.push(format!("pdfcraft_t4_{}_{}", std::process::id(), name));
    std::fs::write(&p, bytes).unwrap();
    p.to_string_lossy().into_owned()
}

/// `(width, height)` of each page's MediaBox and the media box origin.
pub fn media_boxes(bytes: &[u8]) -> Vec<[f64; 4]> {
    let doc = Document::open_with_password(Arc::new(bytes.to_vec()), None).unwrap();
    pdfcraft_organize::page_boxes(&doc).unwrap().iter().map(|b| b[0]).collect()
}

/// The decoded content of every page, concatenated per page.
pub fn page_contents(bytes: &[u8]) -> Vec<String> {
    let doc = Document::open_with_password(Arc::new(bytes.to_vec()), None).unwrap();
    pdfcraft_model::pages(&doc)
        .iter()
        .map(|p| {
            let mut out = Vec::new();
            let c = p.dict.get(b"Contents").map(|c| doc.resolve(c)).unwrap();
            let items: Vec<Object> = match &*c {
                Object::Array(a) => a.iter().map(|o| (*doc.resolve(o)).clone()).collect(),
                o => vec![o.clone()],
            };
            for o in items {
                if let Object::Stream(s) = o {
                    out.extend(s.decoded().unwrap().iter().copied());
                    out.push(b'\n');
                }
            }
            String::from_utf8_lossy(&out).into_owned()
        })
        .collect()
}

/// `pages` text pages of `w`x`h` pt (`extra` = more page-dict entries, e.g. "/Rotate 90"), each with one
/// Helvetica line and a red square annotation that has an appearance stream.
pub fn text_pdf(pages: usize, w: f64, h: f64, extra: &str) -> Vec<u8> {
    let mut objs: Vec<Vec<u8>> = vec![b"<< /Type /Catalog /Pages 2 0 R >>".to_vec()];
    let kids: Vec<String> = (0..pages).map(|i| format!("{} 0 R", 4 + i * 4)).collect();
    objs.push(format!("<< /Type /Pages /Kids [{}] /Count {pages} >>", kids.join(" ")).into_bytes());
    objs.push(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>".to_vec());
    for i in 0..pages {
        let page = 4 + i * 4;
        objs.push(
            format!(
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 {w} {h}] /Contents {} 0 R /Annots [{} 0 R] /Resources << /Font << /F1 3 0 R >> >> {extra} >>",
                page + 1,
                page + 2
            )
            .into_bytes(),
        );
        objs.push(stream("", b"BT /F1 12 Tf 20 100 Td (Hola) Tj ET"));
        objs.push(
            format!("<< /Type /Annot /Subtype /Square /Rect [10 10 60 30] /C [1 0 0] /F 4 /AP << /N {} 0 R >> >>", page + 3).into_bytes(),
        );
        objs.push(stream("/Type /XObject /Subtype /Form /BBox [0 0 50 20]", b"1 0 0 rg 0 0 50 20 re f"));
    }
    assemble(objs)
}

pub fn annot_counts(bytes: &[u8]) -> Vec<usize> {
    let doc = Document::open_with_password(Arc::new(bytes.to_vec()), None).unwrap();
    pdfcraft_model::pages(&doc)
        .iter()
        .map(|p| p.dict.get(b"Annots").map(|a| doc.resolve(a)).and_then(|a| a.as_array().map(|a| a.len())).unwrap_or(0))
        .collect()
}

/// The page dictionary entry `key` as numbers (resolved), per page.
pub fn page_numbers_of(bytes: &[u8], key: &[u8]) -> Vec<Option<Vec<f64>>> {
    let doc = Document::open_with_password(Arc::new(bytes.to_vec()), None).unwrap();
    pdfcraft_model::pages(&doc)
        .iter()
        .map(|p| {
            p.dict.get(key).map(|o| doc.resolve(o)).and_then(|o| o.as_array().map(|a| a.iter().filter_map(|v| doc.resolve(v).as_f64()).collect()))
        })
        .collect()
}

/// An 8-bit RGBA PNG (stored deflate, no compression) of `w`x`h` pixels: a fully opaque black
/// square in the middle, transparent elsewhere.
pub fn rgba_png(w: u32, h: u32) -> Vec<u8> {
    fn crc(data: &[u8]) -> u32 {
        let mut c = 0xFFFF_FFFFu32;
        for &b in data {
            c ^= b as u32;
            for _ in 0..8 {
                c = if c & 1 != 0 { 0xEDB8_8320 ^ (c >> 1) } else { c >> 1 };
            }
        }
        !c
    }
    fn chunk(out: &mut Vec<u8>, kind: &[u8; 4], data: &[u8]) {
        out.extend_from_slice(&(data.len() as u32).to_be_bytes());
        let mut body = kind.to_vec();
        body.extend_from_slice(data);
        out.extend_from_slice(&body);
        out.extend_from_slice(&crc(&body).to_be_bytes());
    }
    let mut raw = Vec::new();
    for y in 0..h {
        raw.push(0);
        for x in 0..w {
            let inside = x >= w / 4 && x < w * 3 / 4 && y >= h / 4 && y < h * 3 / 4;
            raw.extend_from_slice(&[0, 0, 0, if inside { 255 } else { 0 }]);
        }
    }
    let (mut a, mut b) = (1u32, 0u32);
    for &v in &raw {
        a = (a + v as u32) % 65521;
        b = (b + a) % 65521;
    }
    let mut z = vec![0x78, 0x01];
    let blocks: Vec<&[u8]> = raw.chunks(65535).collect();
    for (i, blk) in blocks.iter().enumerate() {
        z.push(if i + 1 == blocks.len() { 1 } else { 0 });
        z.extend_from_slice(&(blk.len() as u16).to_le_bytes());
        z.extend_from_slice(&(!(blk.len() as u16)).to_le_bytes());
        z.extend_from_slice(blk);
    }
    z.extend_from_slice(&((b << 16) | a).to_be_bytes());
    let mut out = vec![0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A];
    let mut ihdr = Vec::new();
    ihdr.extend_from_slice(&w.to_be_bytes());
    ihdr.extend_from_slice(&h.to_be_bytes());
    ihdr.extend_from_slice(&[8, 6, 0, 0, 0]);
    chunk(&mut out, b"IHDR", &ihdr);
    chunk(&mut out, b"IDAT", &z);
    chunk(&mut out, b"IEND", &[]);
    out
}

/// Per page: the names in `/Resources /XObject` and whether any of those images has an `/SMask`.
pub fn page_xobjects(bytes: &[u8]) -> Vec<(Vec<String>, bool)> {
    let doc = Document::open_with_password(Arc::new(bytes.to_vec()), None).unwrap();
    pdfcraft_model::pages(&doc)
        .iter()
        .map(|p| {
            let res = p.dict.get(b"Resources").map(|r| doc.resolve(r)).and_then(|r| r.as_dict().cloned());
            let xo = res.and_then(|r| r.get(b"XObject").map(|x| doc.resolve(x))).and_then(|x| x.as_dict().cloned());
            let mut names = Vec::new();
            let mut smask = false;
            if let Some(xo) = xo {
                for (k, v) in xo.iter() {
                    names.push(String::from_utf8_lossy(k).into_owned());
                    if let Object::Stream(s) = &*doc.resolve(v) {
                        smask |= s.dict.contains(b"SMask");
                    }
                }
            }
            names.sort();
            (names, smask)
        })
        .collect()
}
