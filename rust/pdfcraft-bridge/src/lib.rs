use jni::objects::{JClass, JIntArray, JString};
use jni::sys::{jboolean, jbyteArray, jfloat, jfloatArray, jint, jlong, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;
use pdfcraft_cos::{write_full, Document, SaveOptions};
use pdfcraft_organize::{extract_pages, rotate_pages};
use pdfcraft_render::{inspect, PageInfo, PageRenderer, RenderConfig, RenderRequest, RequestKind};
use std::collections::HashMap;
use std::sync::atomic::{AtomicI64, Ordering};
use std::sync::{Arc, Mutex, OnceLock};

struct PdfHandle {
    bytes: Arc<Vec<u8>>,
    password: Option<String>,
    pages: Vec<PageInfo>,
    renderer: Mutex<PageRenderer>,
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
    });

    if let Ok(mut map) = handles().lock() {
        map.insert(id, handle);
        id
    } else {
        throw_runtime(&mut env, "Handle registry lock poisoned");
        0
    }
}

#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeClose(
    _env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
) {
    if let Ok(mut map) = handles().lock() {
        map.remove(&handle_id);
    }
}

#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativePageCount(
    _env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
) -> jint {
    get_handle(handle_id)
        .map(|h| h.pages.len() as jint)
        .unwrap_or(0)
}

/// Returns a flat float array `[w0, h0, w1, h1, ...]` of page dimensions in PDF points.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativePageSizes(
    mut env: JNIEnv,
    _class: JClass,
    handle_id: jlong,
) -> jfloatArray {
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
}
