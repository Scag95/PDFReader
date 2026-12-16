//! Editar texto: the paragraphs on a page and rewriting one of them in place, all by pdfcraft-edit
//! (`text_blocks`, `TextSession`). A rewrite keeps the paragraph's font, size and colour and rewraps
//! the new text to the paragraph's width; when the font cannot show a character the engine sets it
//! in a substitute font and says which.
//!
//! # Styled editing (S9, S10)
//!
//! **Which text the app edits.** The app edits each paragraph's `reflow_text` (the text
//! [`paragraphs`] returns: soft wraps joined with spaces, typed breaks kept as `\n`), exactly as the
//! plain edit does: the rewrite rewraps it to the paragraph's width. `editor_text` (a newline
//! between every visual row) is not used, because a newline is a hard break for the rewrite and the
//! rows would stop reflowing. Run styles are read back over `reflow_text` with the engine's own
//! alignment (`TextBlock::edited_spans`), so they are exactly the runs an apply keeps.
//!
//! **Offsets** are UTF-16 code units of the (unescaped) text, i.e. Kotlin `String` indexes, both in
//! what this module returns and in the style specs it reads; `end` is exclusive. An offset inside a
//! surrogate pair is an error. They are converted to the engine's UTF-8 byte ranges here.
//!
//! **Escaping.** Free text in every format below escapes `\` as `\\`, tab as `\t`, newline as
//! `\n` (and drops `\r`); in `key=value` lists `;` is also escaped as `\;`.
//!
//! **Paragraphs with runs** ([`paragraphs_styled_text`], JNI `nativeTextParagraphsStyled`): per
//! paragraph one `P` line, then one `R` line per run, in order, covering the text:
//! ```text
//! P<TAB>left top right bottom invisible(0|1)<TAB>text
//! R<TAB>start end<TAB>font=Helvetica-Bold;res=F2;size=12.00;bold=1;italic=0;color=000000
//! ```
//! `font` is the base font without its subset tag (what the UI shows), `res` the page font resource
//! (the inventory id is `res:` + it), `size` the run's size (pt, as `size=` writes it), `color`
//! `RRGGBB`. Underline is not read back: the engine does not report it for existing text.
//!
//! **Style spec** (input of [`apply_styled`] / [`fits_styled`], JNI `nativeTextFitsStyled`,
//! `nativeEditTextStyled`): lines over the NEW text; blank lines are ignored.
//! ```text
//! * key=value;key=value          paragraph defaults (optional, at most one): the whole text
//! start end key=value;key=value  a range; ranges must not overlap
//! ```
//! A range's keys override the defaults' keys. Text no line covers keeps its own run style (the
//! engine's `edited_spans`: untouched words keep their run, typed text takes the run before it).
//! Keys (all optional):
//! - `font`: `std:Helvetica` | `std:Times` | `std:Courier` (standard families, bold/italic
//!   variants available), `res:<resource>` (a font of the page's inventory, [`fonts`]), or
//!   `file:<path>` (a TTF/OTF file, embedded on that page with the engine's `register_text_font`;
//!   after the apply it is listed as `registered`).
//! - `bold`, `italic`: `0` | `1`. Without `font`, unset ones keep each run's own. The engine can make
//!   only standard fonts bold or italic: on a run in a document or registered font (`variants=0`
//!   in [`fonts`]) asking for a weight/slant the font does not have is an error (nothing is faked).
//! - `size`: points (`12`, `18.5`), 1 to 1000.
//! - `color`: `RRGGBB` (hex) or `r,g,b` with each 0–1.
//! - `underline`: `0` | `1`.
//!
//! **Font inventory** ([`fonts_text`], JNI `nativeTextFonts`): one line per font,
//! `kind<TAB>id<TAB>label<TAB>variants(0|1)<TAB>bold(0|1)<TAB>italic(0|1)`, kind `document` |
//! `registered` | `standard`; `id` is what `font=` takes; `variants=1` means bold/italic can be
//! chosen (standard families), `bold`/`italic` say what the face itself is.
//!
//! **Document colours** ([`colors`], JNI `nativeTextColors`): the distinct text colours on the page,
//! one `RRGGBB` per line, in order of appearance, at most [`MAX_COLORS`].

use crate::edit_tools::{open, save};
use pdfcraft_cos::Document;
use pdfcraft_edit::text::{register_text_font, text_editor_fonts};
use pdfcraft_edit::{strip_subset_tag, text_blocks, text_lines, BlockStyle, EditError, Family, RangeStyle, TextBlock, TextLine, TextSession};
use std::borrow::Cow;

/// The most document colours [`colors`] lists.
pub const MAX_COLORS: usize = 12;

/// One paragraph as the app shows it: its box as fractions of the page as displayed (origin
/// top-left, after `/Rotate` and CropBox) and the text to edit, wraps joined with spaces.
#[derive(Debug, PartialEq)]
pub struct Paragraph {
    pub rect: [f64; 4],
    pub invisible: bool,
    pub text: String,
    /// The text's runs in order, `start..end` in UTF-16 code units of `text`.
    pub runs: Vec<Run>,
}

/// A stretch of a paragraph's text in one style, as the engine reads it.
#[derive(Clone, Debug, PartialEq)]
pub struct Run {
    pub start: usize,
    pub end: usize,
    /// Base font without its subset tag (`ABCDEF+Arial` → `Arial`).
    pub font: String,
    /// The page font resource the run is drawn in.
    pub resource: String,
    pub size: f64,
    pub bold: bool,
    pub italic: bool,
    pub color: [f64; 3],
}

fn message(e: EditError, page: usize) -> String {
    match e {
        EditError::NoSuchPage(_) => format!("La página {} no existe", page + 1),
        EditError::Invalid(s) if s.starts_with("the selected font resource") => {
            let code = s.rsplit(' ').next().unwrap_or_default();
            format!("La fuente elegida no puede mostrar el carácter {code}: elige otra fuente")
        }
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
    let lines = text_lines(&doc, page).map_err(|e| message(e, page))?;
    let blocks = text_blocks(&doc, page).map_err(|e| message(e, page))?;
    blocks
        .iter()
        .map(|b| {
            let rect = user_rect_to_display(&doc, page, b.rect).ok_or_else(|| format!("No se pudo leer la geometría de la página {}", page + 1))?;
            Ok(Paragraph { rect, invisible: b.invisible, text: b.reflow_text.clone(), runs: runs_of(b, &lines) })
        })
        .collect()
}

/// The runs of `block`'s `reflow_text`: the engine's own alignment of it to the paragraph's source
/// runs (what an apply of that text keeps), neighbours in one style merged.
fn runs_of(block: &TextBlock, lines: &[TextLine]) -> Vec<Run> {
    let text = &block.reflow_text;
    let mut runs: Vec<Run> = Vec::new();
    for (range, source) in block.edited_spans(text) {
        let Some(line) = lines.get(source) else { continue };
        let (start, end) = (utf16_len(&text[..range.start]), utf16_len(&text[..range.end]));
        let run = Run {
            start,
            end,
            font: display_font(line),
            resource: line.font.clone(),
            size: line.size,
            bold: line.bold,
            italic: line.italic,
            color: line.color,
        };
        match runs.last_mut() {
            Some(last) if last.end == start && Run { start: last.start, end: last.end, ..run.clone() } == *last => last.end = end,
            _ => runs.push(run),
        }
    }
    runs
}

fn display_font(line: &TextLine) -> String {
    let name = strip_subset_tag(&line.base_font);
    if name.is_empty() { line.font.clone() } else { name.to_owned() }
}

fn utf16_len(s: &str) -> usize {
    s.encode_utf16().count()
}

/// The UTF-8 byte offset of UTF-16 offset `at` in `text`, if it falls between two characters.
fn byte_offset(text: &str, at: usize) -> Option<usize> {
    let mut units = 0;
    for (byte, ch) in text.char_indices() {
        if units == at {
            return Some(byte);
        }
        if units > at {
            return None;
        }
        units += ch.len_utf16();
    }
    (units == at).then_some(text.len())
}

fn escape(s: &str) -> String {
    s.replace('\\', "\\\\").replace('\t', "\\t").replace('\n', "\\n").replace('\r', "")
}

fn escape_value(s: &str) -> String {
    escape(s).replace(';', "\\;")
}

fn hex(c: [f64; 3]) -> String {
    let b = |v: f64| (v.clamp(0.0, 1.0) * 255.0).round() as u8;
    format!("{:02X}{:02X}{:02X}", b(c[0]), b(c[1]), b(c[2]))
}

/// The paragraphs with their runs, in the `P`/`R` line format of the module doc.
pub fn paragraphs_styled_text(list: &[Paragraph]) -> String {
    let mut out = String::new();
    for p in list {
        out.push_str(&format!(
            "P\t{:.5} {:.5} {:.5} {:.5} {}\t{}\n",
            p.rect[0],
            p.rect[1],
            p.rect[2],
            p.rect[3],
            u8::from(p.invisible),
            escape(&p.text)
        ));
        for r in &p.runs {
            out.push_str(&format!(
                "R\t{} {}\tfont={};res={};size={:.2};bold={};italic={};color={}\n",
                r.start,
                r.end,
                escape_value(&r.font),
                escape_value(&r.resource),
                r.size,
                u8::from(r.bold),
                u8::from(r.italic),
                hex(r.color)
            ));
        }
    }
    out
}

/// The paragraphs in the line format the app reads: one per line,
/// `left top right bottom invisible(0|1)` TAB text, with `\\`, tab and newline escaped.
pub fn paragraphs_text(list: &[Paragraph]) -> String {
    let mut out = String::new();
    for p in list {
        let text = escape(&p.text);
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

fn check_edit(doc: &Document, page: usize, block: usize, text: &str) -> Result<(), String> {
    if text.trim().is_empty() {
        return Err("Escribe el texto del párrafo".into());
    }
    check_page(doc, page)?;
    let count = text_blocks(doc, page).map_err(|e| message(e, page))?.len();
    if block >= count {
        return Err(format!("El párrafo {} no existe en la página {}", block + 1, page + 1));
    }
    Ok(())
}

fn session(doc: &Document, page: usize, block: usize, text: &str) -> Result<(TextSession, BlockStyle), String> {
    check_edit(doc, page, block, text)?;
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

/// A font choice of the bar.
#[derive(Clone, Debug, PartialEq)]
pub enum FontKind {
    Document,
    Registered,
    Standard,
}

/// One font of the page's inventory ([`fonts`]).
#[derive(Clone, Debug, PartialEq)]
pub struct FontChoice {
    pub kind: FontKind,
    /// What a style spec's `font=` takes: `std:<Family>` or `res:<resource>`.
    pub id: String,
    pub label: String,
    /// Bold and italic can be chosen (standard families only).
    pub variants: bool,
    pub bold: bool,
    pub italic: bool,
}

const FAMILIES: [Family; 3] = [Family::Helvetica, Family::Times, Family::Courier];

/// Fonts registered by `register_text_font` are written as `PCFull…` resources.
fn registered(resource: &str) -> bool {
    resource.starts_with("PCFull")
}

fn font_inventory(doc: &Document, page: usize) -> Result<Vec<FontChoice>, String> {
    let lines = text_lines(doc, page).map_err(|e| message(e, page))?;
    let mut list: Vec<FontChoice> = Vec::new();
    let flags_of = |resource: &str, label: &str| {
        lines
            .iter()
            .find(|l| l.font == resource)
            .or_else(|| lines.iter().find(|l| strip_subset_tag(&l.base_font) == label))
            .map_or_else(
                || {
                    let name = label.to_ascii_lowercase();
                    (name.contains("bold"), name.contains("italic") || name.contains("oblique"))
                },
                |l| (l.bold, l.italic),
            )
    };
    let push = |list: &mut Vec<FontChoice>, resource: &str, label: String| {
        let id = format!("res:{resource}");
        if list.iter().any(|f| f.id == id || (f.label == label && f.kind == FontKind::Document && !registered(resource))) {
            return;
        }
        let (bold, italic) = flags_of(resource, &label);
        let kind = if registered(resource) { FontKind::Registered } else { FontKind::Document };
        list.push(FontChoice { kind, id, label, variants: false, bold, italic });
    };
    for line in &lines {
        push(&mut list, &line.font, display_font(line));
    }
    for f in text_editor_fonts(doc, page).map_err(|e| message(e, page))? {
        // `choice_only` (a bundled Thai face) and `PCApproved…` (preview faces) are not page resources.
        if f.choice_only || f.resource.starts_with("PCApproved") {
            continue;
        }
        let label = if f.face.is_empty() { f.resource.clone() } else { f.face.clone() };
        push(&mut list, &f.resource, label);
    }
    for family in FAMILIES {
        let label = family.label().to_owned();
        list.push(FontChoice { kind: FontKind::Standard, id: format!("std:{label}"), label, variants: true, bold: false, italic: false });
    }
    Ok(list)
}

/// The fonts the bar offers for `page`: the page's own (document fonts and fonts registered by an
/// earlier edit), then Helvetica, Times and Courier.
pub fn fonts<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, page: usize) -> Result<Vec<FontChoice>, String> {
    let doc = open(bytes, password)?;
    check_page(&doc, page)?;
    font_inventory(&doc, page)
}

/// The inventory in the line format of the module doc.
pub fn fonts_text(list: &[FontChoice]) -> String {
    let mut out = String::new();
    for f in list {
        let kind = match f.kind {
            FontKind::Document => "document",
            FontKind::Registered => "registered",
            FontKind::Standard => "standard",
        };
        out.push_str(&format!(
            "{kind}\t{}\t{}\t{}\t{}\t{}\n",
            escape(&f.id),
            escape(&f.label),
            u8::from(f.variants),
            u8::from(f.bold),
            u8::from(f.italic)
        ));
    }
    out
}

/// The distinct text colours on `page` as `RRGGBB`, in order of appearance (at most [`MAX_COLORS`]).
pub fn colors<'a>(bytes: impl Into<Cow<'a, [u8]>>, password: Option<&str>, page: usize) -> Result<Vec<String>, String> {
    let doc = open(bytes, password)?;
    check_page(&doc, page)?;
    let mut out: Vec<String> = Vec::new();
    for line in text_lines(&doc, page).map_err(|e| message(e, page))? {
        let c = hex(line.color);
        if !out.contains(&c) {
            out.push(c);
            if out.len() == MAX_COLORS {
                break;
            }
        }
    }
    Ok(out)
}

#[derive(Clone, Debug, PartialEq)]
enum FontSel {
    Std(Family),
    Res(String),
    File(String),
}

#[derive(Clone, Debug, Default, PartialEq)]
struct Opts {
    font: Option<FontSel>,
    bold: Option<bool>,
    italic: Option<bool>,
    size: Option<f64>,
    color: Option<[f64; 3]>,
    underline: Option<bool>,
}

impl Opts {
    fn over(&self, defaults: &Opts) -> Opts {
        Opts {
            font: self.font.clone().or_else(|| defaults.font.clone()),
            bold: self.bold.or(defaults.bold),
            italic: self.italic.or(defaults.italic),
            size: self.size.or(defaults.size),
            color: self.color.or(defaults.color),
            underline: self.underline.or(defaults.underline),
        }
    }
}

/// A parsed style spec: paragraph defaults and ranges (UTF-8 byte ranges of the new text).
#[derive(Debug, Default, PartialEq)]
struct Spec {
    defaults: Opts,
    ranges: Vec<(std::ops::Range<usize>, Opts)>,
}

fn unescape(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut chars = s.chars();
    while let Some(c) = chars.next() {
        if c != '\\' {
            out.push(c);
            continue;
        }
        match chars.next() {
            Some('n') => out.push('\n'),
            Some('t') => out.push('\t'),
            Some(other) => out.push(other),
            None => out.push('\\'),
        }
    }
    out
}

/// Splits on `;` not escaped by `\`.
fn split_pairs(s: &str) -> Vec<String> {
    let (mut parts, mut cur, mut esc) = (Vec::new(), String::new(), false);
    for c in s.chars() {
        match c {
            _ if esc => {
                cur.push('\\');
                cur.push(c);
                esc = false;
            }
            '\\' => esc = true,
            ';' => parts.push(std::mem::take(&mut cur)),
            _ => cur.push(c),
        }
    }
    if esc {
        cur.push('\\');
    }
    parts.push(cur);
    parts
}

fn parse_flag(v: &str) -> Option<bool> {
    match v {
        "1" | "true" => Some(true),
        "0" | "false" => Some(false),
        _ => None,
    }
}

fn parse_color(v: &str) -> Option<[f64; 3]> {
    if v.contains(',') {
        let parts: Vec<f64> = v.split(',').map(|p| p.trim().parse::<f64>()).collect::<Result<_, _>>().ok()?;
        let [r, g, b] = parts[..] else { return None };
        return [r, g, b].iter().all(|c| c.is_finite() && (0.0..=1.0).contains(c)).then_some([r, g, b]);
    }
    let v = v.trim_start_matches('#');
    if v.len() != 6 || !v.chars().all(|c| c.is_ascii_hexdigit()) {
        return None;
    }
    let n = u32::from_str_radix(v, 16).ok()?;
    Some([(n >> 16) & 0xFF, (n >> 8) & 0xFF, n & 0xFF].map(|c| c as f64 / 255.0))
}

fn parse_opts(s: &str) -> Result<Opts, String> {
    let mut o = Opts::default();
    for pair in split_pairs(s) {
        if pair.trim().is_empty() {
            continue;
        }
        let Some((key, value)) = pair.split_once('=') else {
            return Err(format!("El estilo «{}» no es válido", unescape(&pair)));
        };
        let value = unescape(value);
        let bad = || format!("El valor «{value}» de «{}» no es válido", key.trim());
        match key.trim() {
            "font" => {
                o.font = Some(if let Some(f) = value.strip_prefix("std:") {
                    FontSel::Std(FAMILIES.into_iter().find(|fam| fam.label().eq_ignore_ascii_case(f)).ok_or_else(bad)?)
                } else if let Some(r) = value.strip_prefix("res:").filter(|r| !r.is_empty()) {
                    FontSel::Res(r.to_owned())
                } else if let Some(p) = value.strip_prefix("file:").filter(|p| !p.is_empty()) {
                    FontSel::File(p.to_owned())
                } else {
                    return Err(bad());
                })
            }
            "bold" => o.bold = Some(parse_flag(&value).ok_or_else(bad)?),
            "italic" => o.italic = Some(parse_flag(&value).ok_or_else(bad)?),
            "underline" => o.underline = Some(parse_flag(&value).ok_or_else(bad)?),
            "size" => {
                let size = value.trim().parse::<f64>().ok().filter(|s| s.is_finite() && (1.0..=1000.0).contains(s));
                o.size = Some(size.ok_or_else(|| "El tamaño de letra debe estar entre 1 y 1000 pt".to_string())?);
            }
            "color" => o.color = Some(parse_color(&value).ok_or_else(|| format!("El color «{value}» no es válido"))?),
            other => return Err(format!("El estilo «{other}» no existe")),
        }
    }
    Ok(o)
}

/// Parses a style spec (module doc) over `text`, turning UTF-16 offsets into byte offsets.
fn parse_spec(spec: &str, text: &str) -> Result<Spec, String> {
    let mut out = Spec::default();
    let mut seen_defaults = false;
    for (n, line) in spec.lines().enumerate() {
        let line = line.trim_end_matches('\r');
        if line.trim().is_empty() {
            continue;
        }
        let invalid = || format!("El formato de estilo no es válido (línea {})", n + 1);
        if let Some(rest) = line.strip_prefix('*') {
            if seen_defaults {
                return Err(invalid());
            }
            seen_defaults = true;
            out.defaults = parse_opts(rest.trim_start())?;
            continue;
        }
        let mut parts = line.splitn(3, ' ');
        let (Some(a), Some(b)) = (parts.next(), parts.next()) else { return Err(invalid()) };
        let (Ok(a), Ok(b)) = (a.parse::<usize>(), b.parse::<usize>()) else { return Err(invalid()) };
        let range = match (byte_offset(text, a), byte_offset(text, b)) {
            (Some(s), Some(e)) if s < e => s..e,
            _ => return Err(format!("El tramo {a}-{b} no está dentro del texto")),
        };
        out.ranges.push((range, parse_opts(parts.next().unwrap_or_default())?));
    }
    out.ranges.sort_by_key(|(r, _)| r.start);
    if out.ranges.windows(2).any(|w| w[0].0.end > w[1].0.start) {
        return Err("Los tramos de estilo se solapan".into());
    }
    Ok(out)
}

/// Spanish for `register_text_font`'s refusals.
fn font_file_message(e: EditError) -> String {
    let s = e.to_string();
    if s.contains("openly licensed") {
        "La fuente no declara una licencia libre (OFL, Apache, Ubuntu, Bitstream Vera o MIT) y no se puede incrustar".into()
    } else if s.contains("excluded") {
        "Esta familia de fuentes no se puede incrustar".into()
    } else {
        "El archivo no es una fuente TrueType u OpenType válida".into()
    }
}

/// Registers every `file:` font of `spec` on `page` and replaces it with its resource.
fn register_files(doc: &mut Document, page: usize, spec: &mut Spec) -> Result<(), String> {
    let mut done: Vec<(String, String)> = Vec::new();
    let fonts = std::iter::once(&mut spec.defaults.font).chain(spec.ranges.iter_mut().map(|(_, o)| &mut o.font));
    for font in fonts {
        let Some(FontSel::File(path)) = font else { continue };
        let resource = match done.iter().find(|(p, _)| p == path) {
            Some((_, r)) => r.clone(),
            None => {
                let bytes = std::fs::read(&*path).map_err(|_| "No se pudo leer el archivo de fuente".to_string())?;
                let r = register_text_font(doc, page, &bytes).map_err(font_file_message)?;
                done.push((path.clone(), r.clone()));
                r
            }
        };
        *font = Some(FontSel::Res(resource));
    }
    Ok(())
}

/// The standard family a base font is one of the standard 14 faces of.
fn std_family(base_font: &str) -> Option<Family> {
    let name = strip_subset_tag(base_font);
    FAMILIES.into_iter().find(|f| [(false, false), (true, false), (false, true), (true, true)].iter().any(|&(b, i)| f.base_font(b, i) == name))
}

fn no_variant(label: &str) -> String {
    format!("La fuente «{label}» no tiene negrita ni cursiva: elige Helvetica, Times o Courier")
}

/// The engine range style for `range` (bytes of `text`) drawn from source run `line`, or `None`
/// when it changes nothing.
fn range_style(range: std::ops::Range<usize>, o: &Opts, line: &TextLine, inventory: &[FontChoice]) -> Result<Option<RangeStyle>, String> {
    let mut r = RangeStyle { range, family: None, resource: None, size: o.size, color: o.color, underline: o.underline, char_spacing: None, scale: None };
    match &o.font {
        Some(FontSel::Std(f)) => r.family = Some((*f, o.bold.unwrap_or(line.bold), o.italic.unwrap_or(line.italic))),
        Some(FontSel::Res(res)) => {
            let id = format!("res:{res}");
            let font = inventory.iter().find(|f| f.id == id).ok_or_else(|| format!("La fuente «{res}» no está en esta página"))?;
            if o.bold.is_some_and(|b| b != font.bold) || o.italic.is_some_and(|i| i != font.italic) {
                return Err(no_variant(&font.label));
            }
            r.resource = Some(res.clone());
        }
        Some(FontSel::File(_)) => return Err("No se pudo leer el archivo de fuente".into()),
        None => {
            let (bold, italic) = (o.bold.unwrap_or(line.bold), o.italic.unwrap_or(line.italic));
            if (bold, italic) != (line.bold, line.italic) {
                let family = std_family(&line.base_font).ok_or_else(|| no_variant(&display_font(line)))?;
                r.family = Some((family, bold, italic));
            }
        }
    }
    let changes = r.family.is_some() || r.resource.is_some() || r.size.is_some() || r.color.is_some() || r.underline.is_some();
    Ok(changes.then_some(r))
}

/// Opens the session for a styled edit: registers `file:` fonts on `doc` first (the session must
/// see them), then maps the spec to the engine's [`BlockStyle`] ranges, split at the source runs
/// the engine will keep (`edited_spans`) so unset bold/italic keep each run's own.
fn styled_session(doc: &mut Document, page: usize, block: usize, text: &str, spec: &str) -> Result<(TextSession, BlockStyle), String> {
    check_edit(doc, page, block, text)?;
    let mut spec = parse_spec(spec, text)?;
    register_files(doc, page, &mut spec)?;
    let s = TextSession::open(doc, page, block).map_err(|e| message(e, page))?;
    let mut style = style_for(s.source());
    let lines = text_lines(doc, page).map_err(|e| message(e, page))?;
    let inventory = font_inventory(doc, page)?;
    // Elementary segments: the defaults everywhere, a range's keys over them where it lies.
    let mut cuts = vec![0, text.len()];
    cuts.extend(spec.ranges.iter().flat_map(|(r, _)| [r.start, r.end]));
    cuts.sort_unstable();
    cuts.dedup();
    let spans = s.source().edited_spans(text);
    for w in cuts.windows(2) {
        let (start, end) = (w[0], w[1]);
        let opts = match spec.ranges.iter().find(|(r, _)| r.start <= start && end <= r.end) {
            Some((_, o)) => o.over(&spec.defaults),
            None => spec.defaults.clone(),
        };
        if opts == Opts::default() {
            continue;
        }
        for (span, source) in &spans {
            let (a, b) = (span.start.max(start), span.end.min(end));
            if a >= b {
                continue;
            }
            let line = lines.get(*source).ok_or_else(|| "No se pudo leer el estilo del párrafo".to_string())?;
            if let Some(r) = range_style(a..b, &opts, line, &inventory)? {
                style.ranges.push(r);
            }
        }
    }
    if !style.ranges.is_empty() {
        // Formatting was asked for: OCR text is redrawn whole, not word by word.
        style.changed_words_only = false;
    }
    Ok((s, style))
}

/// [`fits`] with a style spec (module doc).
pub fn fits_styled<'a>(
    bytes: impl Into<Cow<'a, [u8]>>,
    password: Option<&str>,
    page: usize,
    block: usize,
    text: &str,
    spec: &str,
) -> Result<bool, String> {
    let mut doc = open(bytes, password)?;
    let (s, style) = styled_session(&mut doc, page, block, text, spec)?;
    let layout = s.layout(text, &style).map_err(|e| message(e, page))?;
    Ok(!layout.overflow)
}

/// [`apply`] with a style spec (module doc): rewrites paragraph `block` on `page` with `text`, styled.
/// Returns the new PDF and the substitute font the engine used, if any.
pub fn apply_styled<'a>(
    bytes: impl Into<Cow<'a, [u8]>>,
    password: Option<&str>,
    page: usize,
    block: usize,
    text: &str,
    spec: &str,
) -> Result<(Vec<u8>, Option<String>), String> {
    let mut doc = open(bytes, password)?;
    let (s, style) = styled_session(&mut doc, page, block, text, spec)?;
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
        let s = paragraphs_text(&[Paragraph { rect: [0.1, 0.2, 0.3, 0.4], invisible: true, text: "a\tb\nc\\d".into(), runs: vec![] }]);
        assert_eq!(s, "0.10000 0.20000 0.30000 0.40000 1\ta\\tb\\nc\\\\d\n");
    }

    // ---- Styled editing (T6: S9, S10) ----

    /// One paragraph "Año nuevo feliz" at (20, 300): "Año " in Helvetica, "nuevo" in
    /// Helvetica-Bold, " feliz" in Helvetica again (red when `red_tail`); "Adios" lower down.
    fn mixed(red_tail: bool) -> Vec<u8> {
        let tail = if red_tail { "1 0 0 rg " } else { "" };
        assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R] /Count 1 >>".to_vec(),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 400] /Contents 5 0 R /Resources << /Font << /F1 3 0 R /F2 6 0 R >> >> >>".to_vec(),
            stream(
                "",
                format!("BT /F1 12 Tf 20 300 Td (A\\361o ) Tj /F2 12 Tf (nuevo) Tj /F1 12 Tf {tail}( feliz) Tj ET BT 0 g /F1 12 Tf 20 100 Td (Adios) Tj ET")
                    .as_bytes(),
            ),
            b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>".to_vec(),
        ])
    }

    /// `(text, base font, size, colour)` of every engine text line on page 0.
    fn styled_lines(bytes: &[u8]) -> Vec<(String, String, f64, [f64; 3])> {
        let doc = open(bytes, None).unwrap();
        text_lines(&doc, 0).unwrap().into_iter().map(|l| (l.text.trim().to_owned(), l.base_font.clone(), l.size, l.color)).collect()
    }

    fn line_with<'a>(lines: &'a [(String, String, f64, [f64; 3])], word: &str) -> &'a (String, String, f64, [f64; 3]) {
        lines.iter().find(|l| l.0.split_whitespace().any(|w| w == word)).unwrap_or_else(|| panic!("no line with {word}: {lines:?}"))
    }

    #[test]
    fn reads_back_runs_in_utf16_offsets() {
        let list = paragraphs(mixed(false), None, 0).unwrap();
        let p = &list[0];
        assert_eq!(p.text, "Año nuevo feliz");
        let summary: Vec<_> = p.runs.iter().map(|r| (r.start, r.end, r.font.as_str(), r.resource.as_str(), r.bold)).collect();
        // ñ is 2 UTF-8 bytes but 1 UTF-16 unit: the bold run starts at 4, not 5.
        assert_eq!(summary, [(0, 4, "Helvetica", "F1", false), (4, 9, "Helvetica-Bold", "F2", true), (9, 15, "Helvetica", "F1", false)]);
        assert!(p.runs.iter().all(|r| (r.size - 12.0).abs() < 1e-6 && r.color == [0.0, 0.0, 0.0] && !r.italic), "{:?}", p.runs);
        let s = paragraphs_styled_text(&list);
        assert!(s.starts_with("P\t"), "{s}");
        assert!(s.contains("\tAño nuevo feliz\nR\t0 4\tfont=Helvetica;res=F1;size=12.00;bold=0;italic=0;color=000000\nR\t4 9\tfont=Helvetica-Bold;res=F2;size=12.00;bold=1;italic=0;color=000000\n"), "{s}");
        // The plain format is unchanged.
        assert!(paragraphs_text(&list).starts_with(&format!("{:.5} ", p.rect[0])));
    }

    #[test]
    fn styled_apply_bolds_a_range_and_keeps_untouched_runs() {
        // "feliz" bytes 11..16, UTF-16 10..15.
        let (out, _) = apply_styled(mixed(false), None, 0, 0, "Año nuevo feliz", "10 15 bold=1").unwrap();
        let lines = styled_lines(&out);
        assert_eq!(line_with(&lines, "feliz").1, "Helvetica-Bold", "{lines:?}");
        assert_eq!(line_with(&lines, "nuevo").1, "Helvetica-Bold", "untouched bold run stays: {lines:?}");
        assert_eq!(line_with(&lines, "Año").1, "Helvetica", "untouched regular run stays: {lines:?}");
        assert_eq!(texts(&out)[0], "Año nuevo feliz");
    }

    #[test]
    fn styled_apply_sets_family_italic_size_colour_and_underline() {
        let src = two_paragraphs("");
        let text = "Uno dos tres cuatro cinco seis";
        let spec = "0 3 font=std:Times;italic=1\n4 7 font=std:Courier;bold=1\n8 12 size=18\n13 19 color=FF0000\n20 25 underline=1\n";
        let (out, substituted) = apply_styled(&src, None, 0, 0, text, spec).unwrap();
        assert_eq!(substituted, None);
        let lines = styled_lines(&out);
        assert_eq!(line_with(&lines, "Uno").1, "Times-Italic", "{lines:?}");
        assert_eq!(line_with(&lines, "dos").1, "Courier-Bold", "{lines:?}");
        assert!((line_with(&lines, "tres").2 - 18.0).abs() < 1e-6, "{lines:?}");
        assert_eq!(line_with(&lines, "cuatro").3, [1.0, 0.0, 0.0], "{lines:?}");
        let seis = line_with(&lines, "seis");
        assert_eq!((seis.1.as_str(), seis.2, seis.3), ("Helvetica", 12.0, [0.0, 0.0, 0.0]), "unstyled text keeps the run: {lines:?}");
        let content = &page_contents(&out)[0];
        assert!(!page_contents(&src)[0].contains(" l\n"));
        assert!(content.lines().any(|l| l.ends_with(" l")) && content.lines().any(|l| l.trim() == "S"), "underline stroked: {content}");
        let read = paragraphs(&out, None, 0).unwrap();
        let p = read.iter().find(|p| p.text.starts_with("Uno")).unwrap();
        assert_eq!(p.text, text);
        let run_at = |i: usize| p.runs.iter().find(|r| r.start <= i && i < r.end).unwrap();
        assert_eq!((run_at(0).font.as_str(), run_at(0).italic), ("Times-Italic", true));
        assert_eq!(hex(run_at(14).color), "FF0000");
    }

    #[test]
    fn paragraph_defaults_apply_where_no_range_overrides() {
        let spec = "* color=0,0,1;size=14\n0 4 color=00FF00";
        let (out, _) = apply_styled(two_paragraphs(""), None, 0, 0, "Hola mundo", spec).unwrap();
        let lines = styled_lines(&out);
        assert_eq!(line_with(&lines, "Hola").3, [0.0, 1.0, 0.0], "{lines:?}");
        assert_eq!(line_with(&lines, "mundo").3, [0.0, 0.0, 1.0], "{lines:?}");
        assert!(lines.iter().filter(|l| l.0.contains("Hola") || l.0.contains("mundo")).all(|l| (l.2 - 14.0).abs() < 1e-6), "{lines:?}");
        assert_eq!(line_with(&lines, "Adios").3, [0.0, 0.0, 0.0], "other paragraph untouched");
    }

    #[test]
    fn styled_fits_measures_the_style() {
        let src = two_paragraphs("");
        assert!(fits_styled(&src, None, 0, 1, "Adios", "").unwrap());
        assert!(!fits_styled(&src, None, 0, 1, "Adios", "0 5 size=40").unwrap());
    }

    #[test]
    fn inventory_lists_document_and_standard_fonts() {
        let list = fonts(mixed(false), None, 0).unwrap();
        let summary: Vec<_> = list.iter().map(|f| (f.kind.clone(), f.id.as_str(), f.label.as_str(), f.variants, f.bold)).collect();
        assert_eq!(
            summary,
            [
                (FontKind::Document, "res:F1", "Helvetica", false, false),
                (FontKind::Document, "res:F2", "Helvetica-Bold", false, true),
                (FontKind::Standard, "std:Helvetica", "Helvetica", true, false),
                (FontKind::Standard, "std:Times", "Times", true, false),
                (FontKind::Standard, "std:Courier", "Courier", true, false),
            ]
        );
        assert_eq!(fonts_text(&list[1..3]), "document\tres:F2\tHelvetica-Bold\t0\t1\t0\nstandard\tstd:Helvetica\tHelvetica\t1\t0\t0\n");
        // A document font can be chosen for a range.
        let (out, _) = apply_styled(mixed(false), None, 0, 1, "Adios amigo", "6 11 font=res:F2").unwrap();
        assert_eq!(line_with(&styled_lines(&out), "amigo").1, "Helvetica-Bold");
    }

    #[test]
    fn colours_are_distinct_and_in_order() {
        assert_eq!(colors(mixed(true), None, 0).unwrap(), ["000000", "FF0000"]);
        assert_eq!(colors(mixed(false), None, 0).unwrap(), ["000000"]);
    }

    #[test]
    fn a_font_file_is_registered_and_used() {
        let path = tmp("t6_font.ttf", include_bytes!("../../../third_party/pdfcraft/assets/fonts/JetBrainsMono-Regular.ttf"));
        let spec = format!("5 10 font=file:{}", path.replace('\\', "\\\\").replace(';', "\\;"));
        let result = apply_styled(two_paragraphs(""), None, 0, 0, "Hola mundo", &spec);
        let _ = std::fs::remove_file(&path);
        let (out, _) = result.unwrap();
        let lines = styled_lines(&out);
        assert!(line_with(&lines, "mundo").1.contains("JetBrainsMono"), "{lines:?}");
        assert!(line_with(&lines, "Hola").1 == "Helvetica", "{lines:?}");
        let list = fonts(&out, None, 0).unwrap();
        let reg = list.iter().find(|f| f.kind == FontKind::Registered).unwrap_or_else(|| panic!("{list:?}"));
        assert!(reg.label.contains("JetBrainsMono") && !reg.variants, "{reg:?}");
        // The registered font can be chosen again by its id, and has no bold to fake.
        let (again, _) = apply_styled(&out, None, 0, 1, "Adios amigo", &format!("6 11 font={}", reg.id)).unwrap();
        assert!(line_with(&styled_lines(&again), "amigo").1.contains("JetBrainsMono"));
        let e = apply_styled(&out, None, 0, 1, "Adios amigo", &format!("6 11 font={};bold=1", reg.id)).unwrap_err();
        assert_eq!(e, format!("La fuente «{}» no tiene negrita ni cursiva: elige Helvetica, Times o Courier", reg.label));
    }

    #[test]
    fn bad_font_files_are_refused_in_spanish() {
        let src = two_paragraphs("");
        let missing = std::env::temp_dir().join("pdfcraft_t6_no_such_font.ttf");
        let e = apply_styled(&src, None, 0, 0, "Hola", &format!("0 4 font=file:{}", missing.display())).unwrap_err();
        assert_eq!(e, "No se pudo leer el archivo de fuente");
        let path = tmp("t6_not_a_font.ttf", &bmp(2, 2, [0, 0, 0]));
        let e = apply_styled(&src, None, 0, 0, "Hola", &format!("0 4 font=file:{path}"));
        let _ = std::fs::remove_file(&path);
        assert_eq!(e.unwrap_err(), "El archivo no es una fuente TrueType u OpenType válida");
    }

    #[test]
    fn styled_errors_are_spanish() {
        let src = two_paragraphs("");
        let err = |spec: &str| apply_styled(&src, None, 0, 0, "Hola mundo", spec).unwrap_err();
        assert_eq!(err("hola"), "El formato de estilo no es válido (línea 1)");
        assert_eq!(err("* bold=1\n* bold=0"), "El formato de estilo no es válido (línea 2)");
        assert_eq!(err("0 40 bold=1"), "El tramo 0-40 no está dentro del texto");
        assert_eq!(err("3 3 bold=1"), "El tramo 3-3 no está dentro del texto");
        assert_eq!(err("0 5 bold=1\n4 8 italic=1"), "Los tramos de estilo se solapan");
        assert_eq!(err("0 4 size=0"), "El tamaño de letra debe estar entre 1 y 1000 pt");
        assert_eq!(err("0 4 color=red"), "El color «red» no es válido");
        assert_eq!(err("0 4 color=1,0,2"), "El color «1,0,2» no es válido");
        assert_eq!(err("0 4 bold=si"), "El valor «si» de «bold» no es válido");
        assert_eq!(err("0 4 font=Arial"), "El valor «Arial» de «font» no es válido");
        assert_eq!(err("0 4 shadow=1"), "El estilo «shadow» no existe");
        assert_eq!(err("0 4 bold"), "El estilo «bold» no es válido");
        assert_eq!(err("0 4 font=res:F9"), "La fuente «F9» no está en esta página");
        assert_eq!(apply_styled(&src, None, 0, 0, "Ωx", "0 1 font=res:F1").unwrap_err(), "La fuente elegida no puede mostrar el carácter U+03A9: elige otra fuente");
        // A surrogate pair is two UTF-16 units: an offset between them is not a boundary.
        assert_eq!(apply_styled(&src, None, 0, 0, "a😀b", "0 2 bold=1").unwrap_err(), "El tramo 0-2 no está dentro del texto");
        assert_eq!(apply_styled(&src, None, 0, 9, "x", "").unwrap_err(), "El párrafo 10 no existe en la página 1");
        assert_eq!(fits_styled(&src, None, 0, 0, " ", "").unwrap_err(), "Escribe el texto del párrafo");
        assert_eq!(fonts(&src, None, 2).unwrap_err(), "La página 3 no existe: el PDF tiene 1");
        assert_eq!(colors(&src, None, 2).unwrap_err(), "La página 3 no existe: el PDF tiene 1");
    }

    #[test]
    fn bold_on_a_non_standard_document_font_is_refused_not_faked() {
        // A TrueType Arial (not one of the standard 14): the engine has no bold for it per range.
        let src = assemble(vec![
            b"<< /Type /Catalog /Pages 2 0 R >>".to_vec(),
            b"<< /Type /Pages /Kids [4 0 R] /Count 1 >>".to_vec(),
            b"<< /Type /Font /Subtype /TrueType /BaseFont /ABCDEF+Arial /Encoding /WinAnsiEncoding >>".to_vec(),
            b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 400] /Contents 5 0 R /Resources << /Font << /F1 3 0 R >> >> >>".to_vec(),
            stream("", b"BT /F1 12 Tf 20 300 Td (Hola mundo) Tj ET"),
        ]);
        assert_eq!(paragraphs(&src, None, 0).unwrap()[0].runs[0].font, "Arial", "subset tag stripped");
        assert_eq!(
            apply_styled(&src, None, 0, 0, "Hola mundo", "5 10 bold=1").unwrap_err(),
            "La fuente «Arial» no tiene negrita ni cursiva: elige Helvetica, Times o Courier"
        );
        // Choosing a standard family makes it bold.
        let (out, _) = apply_styled(&src, None, 0, 0, "Hola mundo", "5 10 font=std:Helvetica;bold=1").unwrap();
        assert_eq!(line_with(&styled_lines(&out), "mundo").1, "Helvetica-Bold");
    }

    #[test]
    fn styled_protected_pdf_keeps_its_password() {
        let locked = crate::security::protect(&mixed(false), None, "abc", "owner", true, true, true).unwrap();
        assert!(apply_styled(&locked, None, 0, 0, "Año nuevo feliz", "0 3 bold=1").is_err());
        let (out, _) = apply_styled(&locked, Some("abc"), 0, 0, "Año nuevo feliz", "0 3 bold=1").unwrap();
        assert!(paragraphs(&out, None, 0).is_err(), "output stays encrypted");
        let p = &paragraphs(&out, Some("abc"), 0).unwrap()[0];
        assert!(p.runs[0].bold && p.runs[0].start == 0, "{:?}", p.runs);
        assert_eq!(fonts(&locked, Some("abc"), 0).unwrap().len(), 5);
        assert_eq!(colors(&locked, Some("abc"), 0).unwrap(), ["000000"]);
    }

    #[test]
    fn spec_values_unescape() {
        let o = parse_opts(r"font=file:/tmp/a\;b.ttf;color=#00ff00").unwrap();
        assert_eq!(o.font, Some(FontSel::File("/tmp/a;b.ttf".into())));
        assert_eq!(o.color, Some([0.0, 1.0, 0.0]));
    }
}
