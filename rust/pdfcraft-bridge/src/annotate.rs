use crate::edit_tools::{open, save};
use pdfcraft_annot::{add_annotation, appearance, Meta, NewAnnotation, NoteIcon, Shape, Style};
use pdfcraft_cos::Document;

/// One parsed annotation; positions are fractions of the page as displayed (origin top-left).
#[derive(Debug, PartialEq)]
enum Item {
    Ink { page: usize, color: [f64; 3], width: f64, strokes: Vec<Vec<[f64; 2]>> },
    Text { page: usize, color: [f64; 3], size: f64, left: f64, top: f64, width: f64, text: String },
    Note { page: usize, color: [f64; 3], at: [f64; 2], text: String },
}

fn bad(n: usize, why: &str) -> String {
    format!("Anotación {n} no válida: {why}")
}

fn num(s: &str, n: usize, what: &str) -> Result<f64, String> {
    s.trim().parse::<f64>().ok().filter(|v| v.is_finite()).ok_or_else(|| bad(n, &format!("{what} no es un número")))
}

fn frac(s: &str, n: usize, what: &str) -> Result<f64, String> {
    let v = num(s, n, what)?;
    if (0.0..=1.0).contains(&v) {
        Ok(v)
    } else {
        Err(bad(n, &format!("{what} queda fuera de la página")))
    }
}

fn colour(s: &str, n: usize) -> Result<[f64; 3], String> {
    if s.len() != 6 || !s.is_ascii() {
        return Err(bad(n, "color incorrecto"));
    }
    let c = |i: usize| u8::from_str_radix(&s[i..i + 2], 16).map(|v| v as f64 / 255.0).map_err(|_| bad(n, "color incorrecto"));
    Ok([c(0)?, c(2)?, c(4)?])
}

/// `\n` → newline, `\\` → backslash.
fn unescape(s: &str) -> String {
    let mut out = String::new();
    let mut it = s.chars();
    while let Some(c) = it.next() {
        if c == '\\' {
            match it.next() {
                Some('n') => out.push('\n'),
                Some(o) => out.push(o),
                None => {}
            }
        } else {
            out.push(c);
        }
    }
    out
}

/// Lines: `I|page|rrggbb|width|x,y x,y;x,y x,y` (strokes split by `;`),
/// `T|page|rrggbb|size|left|top|width|text`, `N|page|rrggbb|x|y|text`. Pages are 0-based; the
/// text is last and escapes newline as `\n` and backslash as `\\`.
fn parse(spec: &str, pages: usize) -> Result<Vec<Item>, String> {
    let mut items = Vec::new();
    for (i, line) in spec.lines().filter(|l| !l.trim().is_empty()).enumerate() {
        let n = i + 1;
        let kind = line.split('|').next().unwrap_or("");
        let want = match kind {
            "I" => 5,
            "T" => 8,
            "N" => 6,
            _ => return Err(bad(n, "tipo desconocido")),
        };
        let f: Vec<&str> = line.splitn(want, '|').collect();
        if f.len() != want {
            return Err(bad(n, "faltan campos"));
        }
        let page: usize = f[1].trim().parse().map_err(|_| bad(n, "la página no es un número"))?;
        if page >= pages {
            return Err(bad(n, &format!("la página {} no existe", page + 1)));
        }
        let color = colour(f[2], n)?;
        items.push(match kind {
            "I" => {
                let width = num(f[3], n, "el grosor")?;
                if !(0.1..=50.0).contains(&width) {
                    return Err(bad(n, "grosor fuera de rango"));
                }
                let mut strokes = Vec::new();
                for stroke in f[4].split(';').filter(|s| !s.trim().is_empty()) {
                    let mut pts = Vec::new();
                    for p in stroke.split_whitespace() {
                        let (x, y) = p.split_once(',').ok_or_else(|| bad(n, "punto incorrecto"))?;
                        pts.push([frac(x, n, "x")?, frac(y, n, "y")?]);
                    }
                    if pts.len() == 1 {
                        pts.push(pts[0]);
                    }
                    if pts.is_empty() {
                        return Err(bad(n, "trazo vacío"));
                    }
                    strokes.push(pts);
                }
                if strokes.is_empty() {
                    return Err(bad(n, "el dibujo no tiene trazos"));
                }
                Item::Ink { page, color, width, strokes }
            }
            "T" => {
                let size = num(f[3], n, "el tamaño")?;
                if !(4.0..=200.0).contains(&size) {
                    return Err(bad(n, "tamaño de letra fuera de rango"));
                }
                let text = unescape(f[7]);
                if text.trim().is_empty() {
                    return Err(bad(n, "Escribe el texto"));
                }
                let width = frac(f[6], n, "el ancho")?;
                if width < 0.02 {
                    return Err(bad(n, "el cuadro es demasiado estrecho"));
                }
                Item::Text { page, color, size, left: frac(f[4], n, "x")?, top: frac(f[5], n, "y")?, width, text }
            }
            _ => {
                let text = unescape(f[5]);
                if text.trim().is_empty() {
                    return Err(bad(n, "Escribe el texto de la nota"));
                }
                Item::Note { page, color, at: [frac(f[3], n, "x")?, frac(f[4], n, "y")?], text }
            }
        });
    }
    if items.is_empty() {
        return Err("No hay anotaciones que guardar: dibuja, escribe o añade una nota".into());
    }
    Ok(items)
}

fn pdf_date() -> String {
    let secs = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_or(0, |d| d.as_secs()) as i64;
    let (days, rem) = (secs.div_euclid(86_400), secs.rem_euclid(86_400));
    // Civil date from days since 1970-01-01 (Howard Hinnant's algorithm).
    let z = days + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = yoe + era * 400 + i64::from(m <= 2);
    format!("D:{y:04}{m:02}{d:02}{:02}{:02}{:02}Z", rem / 3600, rem % 3600 / 60, rem % 60)
}

/// Adds the annotations described by `spec` (see [`parse`]); returns the output and how many.
pub fn annotate<'a>(bytes: impl Into<std::borrow::Cow<'a, [u8]>>, password: Option<&str>, spec: &str) -> Result<(Vec<u8>, usize), String> {
    let mut doc = open(bytes, password)?;
    let pages = pdfcraft_model::pages(&doc);
    let items = parse(spec, pages.len())?;
    let date = pdf_date();
    let stamp = date.trim_start_matches("D:").to_string();
    for (i, item) in items.iter().enumerate() {
        let new = build(&doc, item)?;
        let meta = Meta { date: Some(date.clone()), id: format!("pdfcraft-{stamp}-{i}") };
        add_annotation(&mut doc, &new, &meta).map_err(|e| format!("No se pudo añadir la anotación {}: {e}", i + 1))?;
    }
    Ok((save(&doc)?, items.len()))
}

fn build(doc: &Document, item: &Item) -> Result<NewAnnotation, String> {
    let page = match item {
        Item::Ink { page, .. } | Item::Text { page, .. } | Item::Note { page, .. } => *page,
    };
    let p = pdfcraft_model::pages(doc).into_iter().nth(page).ok_or("La página no existe")?;
    let (pw, ph) = p.display_size(doc);
    let m = p.view_matrix(doc);
    // Displayed fraction (origin top-left) -> display points (y up) -> user space.
    let map = |x: f64, y: f64| {
        let (dx, dy) = (x * pw, (1.0 - y) * ph);
        [m[0] * dx + m[2] * dy + m[4], m[1] * dx + m[3] * dy + m[5]]
    };
    let style = |color| Style { color, ..Style::default() };
    Ok(match item {
        Item::Ink { page, color, width, strokes } => NewAnnotation {
            page: *page,
            shape: Shape::Ink { strokes: strokes.iter().map(|s| s.iter().map(|p| map(p[0], p[1])).collect()).collect() },
            style: Style { width: *width, ..style(*color) },
            contents: String::new(),
            author: String::new(),
        },
        Item::Text { page, color, size, left, top, width, text } => {
            // Height from the wrapped text, as the engine lays it out (padding 2 + 2 either side).
            let box_w = (width * pw).max(1.0);
            let lines = appearance::wrap(text, *size, (box_w - 4.0).max(1.0));
            let box_h = (appearance::text_lines_height(&lines, *size) + 6.0).min(ph);
            let (l, t) = (*left, *top);
            // Keep the box on the page: shift up if it would overflow the bottom.
            let t = t.min((1.0 - box_h / ph).max(0.0));
            let (a, b) = (map(l, t), map(l + width, t + box_h / ph));
            NewAnnotation {
                page: *page,
                shape: Shape::TextBox { rect: [a[0], a[1], b[0], b[1]], font_size: *size },
                style: style(*color),
                contents: text.clone(),
                author: String::new(),
            }
        }
        Item::Note { page, color, at, text } => NewAnnotation {
            page: *page,
            shape: Shape::Note { at: map(at[0], at[1]), icon: NoteIcon::Comment },
            style: style(*color),
            contents: text.clone(),
            author: String::new(),
        },
    })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::testutil::*;
    use pdfcraft_cos::{Document, Object};
    use std::sync::Arc;

    struct A {
        subtype: String,
        has_ap: bool,
        contents: String,
        ink: Option<Vec<Vec<f64>>>,
        rect: Vec<f64>,
        color: Vec<f64>,
    }

    fn nums(doc: &Document, o: Option<&Object>) -> Option<Vec<f64>> {
        o.map(|o| doc.resolve(o)).and_then(|o| o.as_array().map(|a| a.iter().filter_map(|v| doc.resolve(v).as_f64()).collect()))
    }

    fn annots(bytes: &[u8]) -> Vec<Vec<A>> {
        let doc = Document::open_with_password(Arc::new(bytes.to_vec()), None).unwrap();
        pdfcraft_model::pages(&doc)
            .iter()
            .map(|p| {
                let list = p.dict.get(b"Annots").map(|a| doc.resolve(a)).unwrap();
                list.as_array()
                    .unwrap()
                    .iter()
                    .filter_map(|r| {
                        let d = doc.resolve(r);
                        let d = d.as_dict()?.clone();
                        let sub = String::from_utf8_lossy(d.name(b"Subtype")?).into_owned();
                        if sub == "Square" || sub == "Popup" {
                            return None;
                        }
                        let ap = d.get(b"AP").map(|a| doc.resolve(a)).and_then(|a| a.as_dict().map(|a| a.get(b"N").is_some())).unwrap_or(false);
                        let contents = d.get(b"Contents").map(|c| doc.resolve(c)).and_then(|c| c.as_string().map(|s| s.to_text())).unwrap_or_default();
                        let ink = d.get(b"InkList").map(|l| doc.resolve(l)).and_then(|l| {
                            l.as_array().map(|a| a.iter().map(|s| nums(&doc, Some(s)).unwrap_or_default()).collect())
                        });
                        Some(A {
                            subtype: sub,
                            has_ap: ap,
                            contents,
                            ink,
                            rect: nums(&doc, d.get(b"Rect")).unwrap_or_default(),
                            color: nums(&doc, d.get(b"C")).unwrap_or_default(),
                        })
                    })
                    .collect()
            })
            .collect()
    }

    fn close(a: f64, b: f64) -> bool {
        (a - b).abs() < 0.01
    }

    #[test]
    fn ink_lands_on_its_page_with_inklist_and_appearance() {
        let src = text_pdf(2, 200.0, 300.0, "");
        let (out, n) = annotate(&src, None, "I|1|0000ff|3|0.1,0.1 0.5,0.5;0.2,0.8 0.9,0.9").unwrap();
        assert_eq!(n, 1);
        let a = annotates(&out);
        assert!(a[0].is_empty());
        assert_eq!(a[1].len(), 1);
        let ink = &a[1][0];
        assert_eq!(ink.subtype, "Ink");
        assert!(ink.has_ap, "ink needs /AP");
        let list = ink.ink.as_ref().unwrap();
        assert_eq!(list.len(), 2);
        // fraction (0.1, 0.1) from top-left of a 200x300 page = user (20, 270)
        assert!(close(list[0][0], 20.0) && close(list[0][1], 270.0), "{:?}", list[0]);
        assert!(close(list[0][2], 100.0) && close(list[0][3], 150.0), "{:?}", list[0]);
        assert_eq!(ink.color, vec![0.0, 0.0, 1.0]);
    }

    fn annotates(b: &[u8]) -> Vec<Vec<A>> {
        annots(b)
    }

    #[test]
    fn text_box_keeps_spanish_text_and_has_appearance() {
        let src = text_pdf(1, 200.0, 300.0, "");
        let (out, n) = annotate(&src, None, "T|0|ff0000|14|0.1|0.2|0.6|Hola señor").unwrap();
        assert_eq!(n, 1);
        let a = &annots(&out)[0][0];
        assert_eq!(a.subtype, "FreeText");
        assert!(a.has_ap);
        assert_eq!(a.contents, "Hola señor");
        // left = 20, top = 300 - 60 = 240, width 120
        assert!(close(a.rect[0], 20.0) && close(a.rect[2], 140.0) && close(a.rect[3], 240.0), "{:?}", a.rect);
        assert!(a.rect[1] < 240.0);
    }

    #[test]
    fn note_has_contents_and_appearance() {
        let src = text_pdf(1, 200.0, 300.0, "");
        let (out, _) = annotate(&src, None, "N|0|000000|0.5|0.5|Revisar esto\\ncon cuidado").unwrap();
        let a = &annots(&out)[0][0];
        assert_eq!(a.subtype, "Text");
        assert!(a.has_ap);
        assert_eq!(a.contents, "Revisar esto\ncon cuidado");
        // icon's top-left at (100, 150)
        assert!(close(a.rect[0], 100.0) && close(a.rect[3], 150.0), "{:?}", a.rect);
    }

    #[test]
    fn several_annotations_over_two_pages_in_one_run() {
        let src = text_pdf(2, 200.0, 300.0, "");
        let spec = "I|0|000000|2|0.1,0.1 0.3,0.3\nT|1|0000ff|12|0.1|0.1|0.5|Uno\nN|0|ff0000|0.8|0.8|Dos\n";
        let (out, n) = annotate(&src, None, spec).unwrap();
        assert_eq!(n, 3);
        let a = annots(&out);
        assert_eq!(a[0].iter().map(|x| x.subtype.as_str()).collect::<Vec<_>>(), ["Ink", "Text"]);
        assert_eq!(a[1].iter().map(|x| x.subtype.as_str()).collect::<Vec<_>>(), ["FreeText"]);
        assert!(a.iter().flatten().all(|x| x.has_ap));
        assert_eq!(annot_counts(&src), vec![1, 1], "the original square stays");
    }

    #[test]
    fn coordinates_follow_page_rotation_and_cropbox() {
        // /Rotate 90 shows the 200x300 page as 300 wide x 200 high.
        let src = text_pdf(1, 200.0, 300.0, "/Rotate 90");
        let (out, _) = annotate(&src, None, "N|0|000000|0.25|0.5|x").unwrap();
        let a = &annots(&out)[0][0];
        // display (75, 100) -> user via view matrix [0 1 -1 0 200 0]: x = 200 - 100, y = 75
        assert!(close(a.rect[0], 100.0) && close(a.rect[3], 75.0), "{:?}", a.rect);
        let src = text_pdf(1, 200.0, 300.0, "/CropBox [20 30 120 230]");
        let (out, _) = annotate(&src, None, "N|0|000000|0.5|0.5|x").unwrap();
        let a = &annots(&out)[0][0];
        assert!(close(a.rect[0], 70.0) && close(a.rect[3], 130.0), "{:?}", a.rect);
    }

    #[test]
    fn malformed_input_is_rejected_in_spanish_without_output() {
        let src = text_pdf(1, 200.0, 300.0, "");
        for bad in [
            "",
            "   \n",
            "Z|0|000000|1|0.1,0.1",
            "I|5|000000|2|0.1,0.1 0.2,0.2",
            "I|0|zzzzzz|2|0.1,0.1 0.2,0.2",
            "I|0|000000|2|abc",
            "I|0|000000|2|",
            "T|0|000000|12|0.1|0.1|0.5|",
            "T|0|000000|12|0.1|0.1|0.5",
            "N|0|000000|2.5|0.5|hola",
            "N|0|000000|0.5|0.5|   ",
            "N|x|000000|0.5|0.5|hola",
        ] {
            let e = annotate(&src, None, bad).unwrap_err();
            assert!(e.contains("anotaci") || e.contains("Anotaci") || e.contains("página") || e.contains("Escribe"), "{bad:?} -> {e}");
        }
        assert!(annotate(b"nope", None, "N|0|000000|0.5|0.5|x").unwrap_err().contains("No se pudo abrir"));
    }

    #[test]
    fn a_bad_line_after_a_good_one_leaves_nothing_applied() {
        let src = text_pdf(1, 200.0, 300.0, "");
        assert!(annotate(&src, None, "N|0|000000|0.5|0.5|ok\nN|0|000000|9|9|mal").is_err());
    }
}
