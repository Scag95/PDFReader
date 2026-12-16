mod annotate;
mod compress;
mod edit_tools;
mod extract;
mod grayscale;
mod guard;
mod images_pdf;
mod merge;
mod outline;
mod resize;
mod security;
mod text_edit;
mod tools_jni;
#[cfg(test)]
mod testutil;

use jni::objects::{JClass, JIntArray, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jbyteArray, jfloat, jfloatArray, jint, jintArray, jlong, jstring, JNI_FALSE, JNI_TRUE};
use crate::guard::guarded;
use jni::JNIEnv;
use pdfcraft_cos::{write_full, Document, SaveOptions};
use pdfcraft_organize::{extract_pages, rotate_pages};
use pdfcraft_render::{inspect, PageInfo, PageRenderer, PageText, RenderConfig, RenderRequest, RequestKind};
use std::collections::HashMap;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};

struct PdfHandle {
    bytes: Arc<Vec<u8>>,
    password: Option<String>,
    pages: Vec<PageInfo>,
    renderer: Mutex<PageRenderer>,
    text_cache: Mutex<HashMap<usize, Arc<PageText>>>,
}

static NEXT_HANDLE: AtomicI64 = AtomicI64::new(1);

fn handles() -> &'static Mutex<HashMap<i64, Arc<PdfHandle>>> {
    static MAP: OnceLock<Mutex<HashMap<i64, Arc<PdfHandle>>>> = OnceLock::new();
    MAP.get_or_init(|| Mutex::new(HashMap::new()))
}

fn get_handle(id: i64) -> Option<Arc<PdfHandle>> {
    handles().lock().ok()?.get(&id).cloned()
}

fn throw_runtime(env: &mut JNIEnv, msg: &str) {
    let _ = env.throw_new("java/lang/RuntimeException", msg);
}

#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeOpen(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
) -> jlong {
    guarded!(env, 0, {
        let path_str: String = match env.get_string(&path) {
            Ok(s) => s.into(),
            Err(e) => {
                throw_runtime(&mut env, &format!("Invalid path string: {e}"));
                return 0;
            }
        };

        let pwd_opt: Option<String> = if password.is_null() {
            None
        } else {
            match env.get_string(&password) {
                Ok(s) => {
                    let s: String = s.into();
                    if s.is_empty() { None } else { Some(s) }
                }
                Err(_) => None,
            }
        };

        let raw_bytes = match std::fs::read(&path_str) {
            Ok(b) => Arc::new(b),
            Err(e) => {
                throw_runtime(&mut env, &format!("Cannot read PDF file: {e}"));
                return 0;
            }
        };

        let doc_info = match inspect(raw_bytes.clone(), pwd_opt.as_deref()) {
            Ok(info) => info,
            Err(e) => {
                throw_runtime(&mut env, &format!("Cannot open PDF: {e}"));
                return 0;
            }
        };

        let config = RenderConfig {
            password: pwd_opt.as_deref().map(Arc::from),
            ..Default::default()
        }
        .on_screen();

        let renderer = PageRenderer::new(raw_bytes.clone(), config);
        let id = NEXT_HANDLE.fetch_add(1, Ordering::Relaxed);
        let handle = Arc::new(PdfHandle {
            bytes: raw_bytes,
            password: pwd_opt,
            pages: doc_info.pages,
            renderer: Mutex::new(renderer),
            text_cache: Mutex::new(HashMap::new()),
        });

        if let Ok(mut map) = handles().lock() {
            map.insert(id, handle);
            id
        } else {
            throw_runtime(&mut env, "Handle registry lock poisoned");
            0
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeClose(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
) {
    guarded!(env, (), {
        if let Ok(mut map) = handles().lock() {
            map.remove(&handle_id);
        }
    })
}

#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativePageCount(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
) -> jint {
    guarded!(env, 0, {
        get_handle(handle_id)
            .map(|h| h.pages.len() as jint)
            .unwrap_or(0)
    })
}

/// Returns a flat float array `[w0, h0, w1, h1, ...]` of page dimensions in PDF points.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativePageSizes(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
) -> jfloatArray {
    guarded!(env, std::ptr::null_mut(), {
        let Some(handle) = get_handle(handle_id) else {
            return std::ptr::null_mut();
        };

        let mut flat = Vec::with_capacity(handle.pages.len() * 2);
        for p in &handle.pages {
            flat.push(p.width);
            flat.push(p.height);
        }

        let Ok(arr) = env.new_float_array(flat.len() as i32) else {
            return std::ptr::null_mut();
        };
        if env.set_float_array_region(&arr, 0, &flat).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    })
}

/// Renders a single page at `scale` (device pixels per PDF point).
/// Returns a byte array with an 8-byte header (`width: u32 LE`, `height: u32 LE`)
/// followed by premultiplied RGBA8 pixel data (`width * height * 4` bytes).
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeRenderPage(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
    page_index: jint,
    scale: jfloat,
    preview: jboolean,
) -> jbyteArray {
    guarded!(env, std::ptr::null_mut(), {
        let Some(handle) = get_handle(handle_id) else {
            return std::ptr::null_mut();
        };
        if page_index < 0 || (page_index as usize) >= handle.pages.len() {
            return std::ptr::null_mut();
        }

        let req = RenderRequest {
            page: page_index as usize,
            kind: RequestKind::Pixels,
            tile: None,
            scale: scale.max(0.05),
            tag: 0,
            preview: preview != JNI_FALSE,
        };

        let rendered = {
            let Ok(mut renderer) = handle.renderer.lock() else {
                return std::ptr::null_mut();
            };
            renderer.render(req)
        };

        if let Some(err) = rendered.error {
            throw_runtime(&mut env, &format!("Render error: {err}"));
            return std::ptr::null_mut();
        }

        let rgba: &[u8] = &rendered.rgba;
        if rendered.width == 0 || rendered.height == 0 || rgba.is_empty() {
            return std::ptr::null_mut();
        }

        let mut out = Vec::with_capacity(8 + rgba.len());
        out.extend_from_slice(&rendered.width.to_le_bytes());
        out.extend_from_slice(&rendered.height.to_le_bytes());
        out.extend_from_slice(rgba);

        match env.byte_array_from_slice(&out) {
            Ok(arr) => arr.into_raw(),
            Err(_) => std::ptr::null_mut(),
        }
    })
}

/// Builds a new PDF containing `page_indices` (0-based, in the desired output order)
/// with optional per-page clockwise rotation deltas (`rotations_deg`, multiples of 90),
/// and writes it to `output_path`.
/// Handles both "Extract pages" and "Reorganize (reorder / rotate / delete) pages".
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeSaveReorganized(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
    page_indices: JIntArray,
    rotations_deg: JIntArray,
    output_path: JString,
) -> jboolean {
    guarded!(env, JNI_FALSE, {
        let Some(handle) = get_handle(handle_id) else {
            throw_runtime(&mut env, "Invalid PDF handle");
            return JNI_FALSE;
        };

        let out_path: String = match env.get_string(&output_path) {
            Ok(s) => s.into(),
            Err(e) => {
                throw_runtime(&mut env, &format!("Invalid output path: {e}"));
                return JNI_FALSE;
            }
        };

        let idx_len = match env.get_array_length(&page_indices) {
            Ok(n) if n > 0 => n as usize,
            _ => {
                throw_runtime(&mut env, "At least one page must be selected");
                return JNI_FALSE;
            }
        };

        let mut raw_indices = vec![0i32; idx_len];
        if let Err(e) = env.get_int_array_region(&page_indices, 0, &mut raw_indices) {
            throw_runtime(&mut env, &format!("Failed reading page indices: {e}"));
            return JNI_FALSE;
        }

        let mut raw_rotations = vec![0i32; idx_len];
        if !rotations_deg.is_null() {
            let rot_len = env.get_array_length(&rotations_deg).unwrap_or(0) as usize;
            if rot_len == idx_len {
                let _ = env.get_int_array_region(&rotations_deg, 0, &mut raw_rotations);
            }
        }

        let indices: Vec<usize> = raw_indices.iter().map(|&i| i.max(0) as usize).collect();

        let src_doc = match Document::open_with_password(handle.bytes.clone(), handle.password.as_deref()) {
            Ok(d) => d,
            Err(e) => {
                throw_runtime(&mut env, &format!("Cannot parse PDF for editing: {e}"));
                return JNI_FALSE;
            }
        };

        let mut new_doc = match extract_pages(&src_doc, &indices) {
            Ok(d) => d,
            Err(e) => {
                throw_runtime(&mut env, &format!("Failed to organize/extract pages: {e}"));
                return JNI_FALSE;
            }
        };

        for (new_idx, &rot) in raw_rotations.iter().enumerate() {
            let norm = ((rot % 360) + 360) % 360;
            if norm != 0 {
                if let Err(e) = rotate_pages(&mut new_doc, &[new_idx], norm as i64) {
                    throw_runtime(&mut env, &format!("Failed rotating page {}: {e}", new_idx + 1));
                    return JNI_FALSE;
                }
            }
        }

        let out_bytes = match write_full(&new_doc, &SaveOptions::default()) {
            Ok(b) => b,
            Err(e) => {
                throw_runtime(&mut env, &format!("Failed writing PDF bytes: {e}"));
                return JNI_FALSE;
            }
        };

        if let Err(e) = std::fs::write(&out_path, &out_bytes) {
            throw_runtime(&mut env, &format!("Failed saving PDF to disk: {e}"));
            return JNI_FALSE;
        }

        JNI_TRUE
    })
}

/// Merges the PDFs at `paths` (in order) into `output_path`. `passwords` may be null or hold one
/// (nullable) password per path.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeMerge(
    mut env: JNIEnv,
    _class: JClass,
    paths: JObjectArray,
    passwords: JObjectArray,
    output_path: JString,
) -> jboolean {
    guarded!(env, JNI_FALSE, {
        fn read_str(env: &mut JNIEnv, arr: &JObjectArray, i: i32) -> Option<String> {
            let obj: JObject = env.get_object_array_element(arr, i).ok()?;
            if obj.is_null() {
                return None;
            }
            let js = JString::from(obj);
            let s: String = env.get_string(&js).ok()?.into();
            Some(s)
        }

        let out_path: String = match env.get_string(&output_path) {
            Ok(s) => s.into(),
            Err(e) => {
                throw_runtime(&mut env, &format!("Invalid output path: {e}"));
                return JNI_FALSE;
            }
        };
        let n = env.get_array_length(&paths).unwrap_or(0);
        let mut path_list = Vec::with_capacity(n as usize);
        for i in 0..n {
            match read_str(&mut env, &paths, i) {
                Some(p) => path_list.push(p),
                None => {
                    throw_runtime(&mut env, "Invalid input path");
                    return JNI_FALSE;
                }
            }
        }
        let mut pwd_list: Vec<Option<String>> = Vec::new();
        if !passwords.is_null() {
            let pn = env.get_array_length(&passwords).unwrap_or(0);
            for i in 0..pn {
                pwd_list.push(read_str(&mut env, &passwords, i));
            }
        }
        let bytes = match merge::merge_files(&path_list, &pwd_list) {
            Ok(b) => b,
            Err(e) => {
                throw_runtime(&mut env, &e);
                return JNI_FALSE;
            }
        };
        if let Err(e) = std::fs::write(&out_path, &bytes) {
            throw_runtime(&mut env, &format!("Failed saving PDF to disk: {e}"));
            return JNI_FALSE;
        }
        JNI_TRUE
    })
}

fn get_or_extract_text(handle: &PdfHandle, page_index: usize) -> Option<Arc<PageText>> {
    if page_index >= handle.pages.len() {
        return None;
    }
    if let Ok(cache) = handle.text_cache.lock() {
        if let Some(cached) = cache.get(&page_index) {
            return Some(cached.clone());
        }
    }

    let req = RenderRequest {
        page: page_index,
        kind: RequestKind::Text,
        tile: None,
        scale: 1.0,
        tag: 0,
        preview: false,
    };

    let rendered = {
        let mut renderer = handle.renderer.lock().ok()?;
        renderer.render(req)
    };

    let text = rendered.text?;
    if let Ok(mut cache) = handle.text_cache.lock() {
        cache.insert(page_index, text.clone());
    }
    Some(text)
}

/// Returns the plain extracted text of a page for native copy/selection.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativePageText(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
    page_index: jint,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let text = get_handle(handle_id)
            .and_then(|h| {
                if page_index < 0 {
                    None
                } else {
                    get_or_extract_text(&h, page_index as usize)
                }
            })
            .map(|pt| pt.plain_text())
            .unwrap_or_default();

        env.new_string(text)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    })
}

fn format_selection(pt: &PageText, lo: usize, hi: usize) -> Option<String> {
    let range = lo..(hi + 1);
    let text = pt.text_of(range.clone()).trim().to_string();
    if text.is_empty() {
        return None;
    }
    let rects = pt.line_rects(range);
    let rects_str = rects
        .iter()
        .map(|r| format!("{},{},{},{}", r[0], r[1], r[2], r[3]))
        .collect::<Vec<_>>()
        .join(";");
    Some(format!("{lo},{hi}\n{rects_str}\n{text}"))
}

/// Given view-space PDF point coordinates `(x_pt, y_pt)` on `page_index`,
/// selects the word at that point and returns:
/// `"startGlyph,endGlyph\nx0,y0,x1,y1;...\n<selected text>"`
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeSelectWordAt(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
    page_index: jint,
    x_pt: jfloat,
    y_pt: jfloat,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let result = get_handle(handle_id)
            .and_then(|h| {
                if page_index < 0 {
                    return None;
                }
                let pt = get_or_extract_text(&h, page_index as usize)?;
                if pt.is_empty() {
                    return None;
                }
                let glyph = pt.nearest(x_pt, y_pt)?;
                let (first, last) = pt.word_at(glyph).unwrap_or((glyph, glyph));
                format_selection(&pt, first, last)
            })
            .unwrap_or_default();

        env.new_string(result)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    })
}

/// Updates an active text selection by keeping `anchor_glyph` fixed and moving the other end
/// to the glyph nearest `(drag_x_pt, drag_y_pt)`.
/// Returns `"startGlyph,endGlyph\nx0,y0,x1,y1;...\n<selected text>"`.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeUpdateSelection(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
    page_index: jint,
    anchor_glyph: jint,
    drag_x_pt: jfloat,
    drag_y_pt: jfloat,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let result = get_handle(handle_id)
            .and_then(|h| {
                if page_index < 0 || anchor_glyph < 0 {
                    return None;
                }
                let pt = get_or_extract_text(&h, page_index as usize)?;
                if pt.is_empty() {
                    return None;
                }
                let head = pt.nearest(drag_x_pt, drag_y_pt)?;
                let anchor = anchor_glyph as usize;
                let (lo, hi) = if anchor <= head { (anchor, head) } else { (head, anchor) };
                format_selection(&pt, lo, hi)
            })
            .unwrap_or_default();

        env.new_string(result)
            .map(|s| s.into_raw())
            .unwrap_or(std::ptr::null_mut())
    })
}

/// Searches all pages case-insensitively for `query` and returns matching 0-based page indices.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeSearchPages(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
    query: JString,
) -> jintArray {
    guarded!(env, std::ptr::null_mut(), {
        let Some(handle) = get_handle(handle_id) else {
            return std::ptr::null_mut();
        };
        let needle: String = match env.get_string(&query) {
            Ok(s) => s.into(),
            Err(_) => return std::ptr::null_mut(),
        };
        let needle = needle.trim();
        if needle.is_empty() {
            return env
                .new_int_array(0)
                .map(|a| a.into_raw())
                .unwrap_or(std::ptr::null_mut());
        }

        let mut matches = Vec::new();
        for idx in 0..handle.pages.len() {
            if let Some(pt) = get_or_extract_text(&handle, idx) {
                if !pt.find(needle).is_empty() {
                    matches.push(idx as jint);
                }
            }
        }

        let Ok(arr) = env.new_int_array(matches.len() as i32) else {
            return std::ptr::null_mut();
        };
        if !matches.is_empty() && env.set_int_array_region(&arr, 0, &matches).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    })
}

/// Outline of the document behind a viewer handle: one line per item,
/// `depth\tpageIndex\ttitle` (see `outline::outline_lines`); `""` without an outline.
/// Unknown handle or an unreadable document → `null` + `RuntimeException`.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeOutline(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(handle) = get_handle(handle_id) else {
            throw_runtime(&mut env, "Invalid handle");
            return std::ptr::null_mut();
        };
        let doc = match Document::open_with_password(handle.bytes.clone(), handle.password.as_deref()) {
            Ok(d) => d,
            Err(e) => {
                throw_runtime(&mut env, &format!("Cannot read outline: {e}"));
                return std::ptr::null_mut();
            }
        };
        let text = outline::outline_lines(&doc);
        match env.new_string(text) {
            Ok(s) => s.into_raw(),
            Err(e) => {
                throw_runtime(&mut env, &format!("Cannot read outline: {e}"));
                std::ptr::null_mut()
            }
        }
    })
}
