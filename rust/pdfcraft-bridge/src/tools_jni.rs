//! JNI entry points of the Convertir and Editar tools. All logic lives in the plain modules
//! (`compress`, `images_pdf`, `extract`, `grayscale`, `edit_tools`, `resize`, `annotate`,
//! `text_edit`); these
//! only convert arguments. Every entry point runs inside `guarded!` so a panic becomes a
//! `RuntimeException` instead of aborting the app.

use crate::guard::guarded;
use crate::{annotate, compress, edit_tools, extract, grayscale, images_pdf, resize, security, text_edit};
use jni::objects::{JClass, JFloatArray, JIntArray, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jdouble, jfloat, jint, jlongArray, jstring, JNI_FALSE, JNI_TRUE};
use jni::JNIEnv;

fn throw(env: &mut JNIEnv, msg: &str) {
    let _ = env.throw_new("java/lang/RuntimeException", msg);
}

fn jstr(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    env.get_string(s).ok().map(Into::into)
}

fn read_input(env: &mut JNIEnv, path: &JString) -> Option<Vec<u8>> {
    let Some(p) = jstr(env, path) else {
        throw(env, "Invalid path string");
        return None;
    };
    match std::fs::read(&p) {
        Ok(b) => Some(b),
        Err(e) => {
            throw(env, &format!("Cannot read PDF file: {e}"));
            None
        }
    }
}

fn write_output(env: &mut JNIEnv, out_path: &JString, bytes: &[u8]) -> bool {
    let Some(p) = jstr(env, out_path) else {
        throw(env, "Invalid output path");
        return false;
    };
    if let Err(e) = std::fs::write(&p, bytes) {
        throw(env, &format!("Failed saving file to disk: {e}"));
        return false;
    }
    true
}

/// Compresses a PDF (`level` 0 Baja, 1 Media, 2 Alta) into `out_path`; returns `[bytes_before, bytes_after]`.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeCompress(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    level: jint,
    out_path: JString,
) -> jlongArray {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        let out = match compress::compress(&bytes, pwd.as_deref(), level) {
            Ok(o) => o,
            Err(e) => {
                throw(&mut env, &e);
                return std::ptr::null_mut();
            }
        };
        if !write_output(&mut env, &out_path, &out) {
            return std::ptr::null_mut();
        }
        let sizes = [bytes.len() as i64, out.len() as i64];
        let Ok(arr) = env.new_long_array(2) else { return std::ptr::null_mut() };
        if env.set_long_array_region(&arr, 0, &sizes).is_err() {
            return std::ptr::null_mut();
        }
        arr.into_raw()
    })
}

/// Builds a PDF from the image files at `paths` (see [`images_pdf::Layout`]).
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeImagesToPdf(
    mut env: JNIEnv,
    _class: JClass,
    paths: JObjectArray,
    mode: jint,
    width_pt: jfloat,
    height_pt: jfloat,
    turn: jboolean,
    margin_pt: jfloat,
    out_path: JString,
) -> jboolean {
    guarded!(env, JNI_FALSE, {
        let n = env.get_array_length(&paths).unwrap_or(0);
        let mut list = Vec::with_capacity(n as usize);
        for i in 0..n {
            let obj: JObject = match env.get_object_array_element(&paths, i) {
                Ok(o) => o,
                Err(_) => {
                    throw(&mut env, "Invalid input path");
                    return JNI_FALSE;
                }
            };
            match jstr(&mut env, &JString::from(obj)) {
                Some(s) => list.push(s),
                None => {
                    throw(&mut env, "Invalid input path");
                    return JNI_FALSE;
                }
            }
        }
        let layout = images_pdf::Layout {
            mode,
            width: width_pt as f64,
            height: height_pt as f64,
            turn: turn != JNI_FALSE,
            margin: margin_pt as f64,
        };
        match images_pdf::images_to_pdf(&list, layout) {
            Ok(bytes) => {
                if write_output(&mut env, &out_path, &bytes) {
                    JNI_TRUE
                } else {
                    JNI_FALSE
                }
            }
            Err(e) => {
                throw(&mut env, &e);
                JNI_FALSE
            }
        }
    })
}

/// Extracts the images of a PDF into `out_dir` as `p<page>_<n>.<ext>`. Returns a manifest:
/// `"I\t<page>\t<ext>\t<file path>"` per image and `"S\t<page>\t<reason>"` per skipped image.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeExtractImages<'a>(
    mut env: JNIEnv<'a>,
    _class: JClass<'a>,
    path: JString<'a>,
    password: JString<'a>,
    min_side: jint,
    out_dir: JString<'a>,
) -> JObjectArray<'a> {
    guarded!(env, JObjectArray::from(JObject::null()), {
        let null = || JObjectArray::from(JObject::null());
        let Some(bytes) = read_input(&mut env, &path) else { return null() };
        let pwd = jstr(&mut env, &password);
        let Some(dir) = jstr(&mut env, &out_dir) else {
            throw(&mut env, "Invalid output directory");
            return null();
        };
        let lines = match extract::extract_to_dir(&bytes, pwd.as_deref(), min_side.max(0) as u32, &dir) {
            Ok(l) => l,
            Err(e) => {
                throw(&mut env, &e);
                return null();
            }
        };
        let Ok(string_class) = env.find_class("java/lang/String") else { return null() };
        let Ok(arr) = env.new_object_array(lines.len() as i32, string_class, JObject::null()) else { return null() };
        for (i, l) in lines.iter().enumerate() {
            let Ok(s) = env.new_string(l) else { return null() };
            if env.set_object_array_element(&arr, i as i32, s).is_err() {
                return null();
            }
        }
        arr
    })
}

/// Converts a PDF to grayscale into `out_path`; returns how many images stayed in colour.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeGrayscale(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    annotations: jboolean,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let Some(bytes) = read_input(&mut env, &path) else { return -1 };
        let pwd = jstr(&mut env, &password);
        match grayscale::grayscale(&bytes, pwd.as_deref(), annotations != JNI_FALSE) {
            Ok((out, left)) => {
                if write_output(&mut env, &out_path, &out) {
                    left as jint
                } else {
                    -1
                }
            }
            Err(e) => {
                throw(&mut env, &e);
                -1
            }
        }
    })
}

/// Page indices read from Java (already 0-based): any negative one is an error, never clamped.
fn checked_pages(raw: Vec<i32>) -> Result<Vec<usize>, String> {
    raw.into_iter().map(|p| usize::try_from(p).map_err(|_| "El número de página no es válido".to_string())).collect()
}

/// 0-based page indices from a Java `int[]`; `Ok(None)` for null (= all pages). On any failure an
/// exception is pending (thrown here, or the JNI one that caused it) and the caller must return
/// its default value without further JNI calls; it never falls back to "all pages".
fn page_list(env: &mut JNIEnv, pages: &JIntArray) -> Result<Option<Vec<usize>>, ()> {
    if pages.is_null() {
        return Ok(None);
    }
    let read = env.get_array_length(pages).map_err(|_| ()).and_then(|n| {
        let mut buf = vec![0i32; n.max(0) as usize];
        env.get_int_array_region(pages, 0, &mut buf).map(|_| buf).map_err(|_| ())
    });
    match read {
        Ok(buf) => match checked_pages(buf) {
            Ok(v) => Ok(Some(v)),
            Err(e) => {
                throw(env, &e);
                Err(())
            }
        },
        Err(()) => {
            if !env.exception_check().unwrap_or(false) {
                throw(env, "No se pudo leer la lista de páginas");
            }
            Err(())
        }
    }
}

/// Shared tail of the Editar entry points: runs `f` on the input, writes the output, returns its count.
fn run_edit(
    env: &mut JNIEnv,
    path: &JString,
    password: &JString,
    out_path: &JString,
    f: impl FnOnce(Vec<u8>, Option<&str>) -> Result<(Vec<u8>, usize), String>,
) -> jint {
    let Some(bytes) = read_input(env, path) else { return -1 };
    let pwd = jstr(env, password);
    match f(bytes, pwd.as_deref()) {
        Ok((out, n)) => {
            if write_output(env, out_path, &out) {
                n as jint
            } else {
                -1
            }
        }
        Err(e) => {
            throw(env, &e);
            -1
        }
    }
}

/// Adds a text watermark to `pages` (null = all); `rgb` is 0xRRGGBB. Returns the pages marked.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeWatermark(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    text: JString,
    opacity: jfloat,
    rotation: jfloat,
    font_size: jfloat,
    rgb: jint,
    pages: JIntArray,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let text = jstr(&mut env, &text).unwrap_or_default();
        let Ok(pages) = page_list(&mut env, &pages) else { return -1 };
        let color = [((rgb >> 16) & 255) as f64 / 255.0, ((rgb >> 8) & 255) as f64 / 255.0, (rgb & 255) as f64 / 255.0];
        let opts = edit_tools::WatermarkOpts { text, opacity: opacity as f64, rotation: rotation as f64, font_size: font_size as f64, color };
        run_edit(&mut env, &path, &password, &out_path, |b, p| edit_tools::watermark(b, p, &opts, pages.as_deref()))
    })
}

/// Stamps page numbers from `template` (`<<1>>`, `<<n>>`) at `position` (see `edit_tools::page_numbers`).
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativePageNumbers(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    template: JString,
    position: jint,
    start: jint,
    font_size: jfloat,
    pages: JIntArray,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let template = jstr(&mut env, &template).unwrap_or_default();
        let Ok(pages) = page_list(&mut env, &pages) else { return -1 };
        run_edit(&mut env, &path, &password, &out_path, |b, p| {
            edit_tools::page_numbers(b, p, &template, position, start.max(0) as u32, font_size as f64, pages.as_deref())
        })
    })
}

/// Crops `pages` (null = all) by margins in points: left, bottom, right, top.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeCrop(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    left: jfloat,
    bottom: jfloat,
    right: jfloat,
    top: jfloat,
    pages: JIntArray,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let Ok(pages) = page_list(&mut env, &pages) else { return -1 };
        let m = [left as f64, bottom as f64, right as f64, top as f64];
        run_edit(&mut env, &path, &password, &out_path, |b, p| edit_tools::crop(b, p, m, pages.as_deref()))
    })
}

/// Resizes every page to the given portrait size; `orientation` 0 auto, 1 vertical, 2 horizontal.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeResize(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    width_pt: jdouble,
    height_pt: jdouble,
    orientation: jint,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        run_edit(&mut env, &path, &password, &out_path, |b, p| resize::resize(b, p, width_pt, height_pt, orientation))
    })
}

/// Flattens annotations and/or form fields; returns how many were merged into the pages.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeFlatten(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    comments: jboolean,
    fields: jboolean,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        run_edit(&mut env, &path, &password, &out_path, |b, p| edit_tools::flatten(b, p, comments != JNI_FALSE, fields != JNI_FALSE))
    })
}

/// Stamps the PNG signature at `png_path` on one page (0-based); `l`, `t`, `w`, `h` are fractions of
/// the page as displayed (origin top-left). Returns 1.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeSign(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    png_path: JString,
    page: jint,
    l: jfloat,
    t: jfloat,
    w: jfloat,
    h: jfloat,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let Some(png) = read_input(&mut env, &png_path) else { return -1 };
        let rect = [l as f64, t as f64, w as f64, h as f64];
        run_edit(&mut env, &path, &password, &out_path, |b, p| edit_tools::sign(b, p, &png, page.max(0) as usize, rect))
    })
}

/// Adds the annotations in `spec` (one per line, see `annotate::annotate`); returns how many.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeAnnotate(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    spec: JString,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let Some(spec) = jstr(&mut env, &spec) else {
            throw(&mut env, "No hay anotaciones que guardar");
            return -1;
        };
        run_edit(&mut env, &path, &password, &out_path, |b, p| annotate::annotate(b, p, &spec))
    })
}

/// Writes `bytes` to `out_path`; 0 = ok, -1 = error (exception pending).
fn finish(env: &mut JNIEnv, out_path: &JString, result: Result<Vec<u8>, String>) -> jint {
    match result {
        Ok(out) if write_output(env, out_path, &out) => 0,
        Ok(_) => -1,
        Err(e) => {
            throw(env, &e);
            -1
        }
    }
}

fn string_array(env: &mut JNIEnv, arr: &JObjectArray) -> Result<Vec<String>, ()> {
    let n = env.get_array_length(arr).map_err(|_| ())?;
    let mut v = Vec::with_capacity(n.max(0) as usize);
    for i in 0..n {
        let o = env.get_object_array_element(arr, i).map_err(|_| ())?;
        v.push(jstr(env, &JString::from(o)).ok_or(())?);
    }
    Ok(v)
}

/// AES-256 protection with the three permission toggles. 0 = ok, -1 = error.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeProtect(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    user_password: JString,
    owner_password: JString,
    allow_print: jboolean,
    allow_copy: jboolean,
    allow_modify: jboolean,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let Some(bytes) = read_input(&mut env, &path) else { return -1 };
        let pwd = jstr(&mut env, &password);
        let user = jstr(&mut env, &user_password).unwrap_or_default();
        let owner = jstr(&mut env, &owner_password).unwrap_or_default();
        let r = security::protect(bytes, pwd.as_deref(), &user, &owner, allow_print != JNI_FALSE, allow_copy != JNI_FALSE, allow_modify != JNI_FALSE);
        finish(&mut env, &out_path, r)
    })
}

/// Opens with `password` and saves without encryption. 0 = ok, -1 = error.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeUnlock(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let Some(bytes) = read_input(&mut env, &path) else { return -1 };
        let pwd = jstr(&mut env, &password).unwrap_or_default();
        let r = security::unlock(bytes, &pwd);
        finish(&mut env, &out_path, r)
    })
}

/// Redacts one rectangle per entry of `pages` (`rects` = x0, y0, x1, y1 each, in displayed-page points: origin top-left of the page as shown, see `security::display_rect_to_user`).
/// Returns the report line, or null with an exception pending.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeRedact(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    pages: JIntArray,
    rects: JFloatArray,
    out_path: JString,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Ok(pages) = page_list(&mut env, &pages) else { return std::ptr::null_mut() };
        let Some(pages) = pages else {
            throw(&mut env, "Marca al menos una zona para censurar");
            return std::ptr::null_mut();
        };
        if rects.is_null() {
            throw(&mut env, "Las zonas a censurar no son válidas");
            return std::ptr::null_mut();
        }
        let n = env.get_array_length(&rects).unwrap_or(-1);
        let mut buf = vec![0f32; n.max(0) as usize];
        if n < 0 || env.get_float_array_region(&rects, 0, &mut buf).is_err() {
            if !env.exception_check().unwrap_or(false) {
                throw(&mut env, "No se pudo leer las zonas a censurar");
            }
            return std::ptr::null_mut();
        }
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        match security::redact(bytes, pwd.as_deref(), &pages, &buf) {
            Ok((out, report)) => {
                if !write_output(&mut env, &out_path, &out) {
                    return std::ptr::null_mut();
                }
                match env.new_string(report) {
                    Ok(s) => s.into_raw(),
                    Err(_) => std::ptr::null_mut(),
                }
            }
            Err(e) => {
                throw(&mut env, &e);
                std::ptr::null_mut()
            }
        }
    })
}

/// Lines `Key\tValue` of the document information; null with an exception pending on error.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeGetMetadata(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        match security::get_metadata(bytes, pwd.as_deref()) {
            Ok(s) => match env.new_string(s) {
                Ok(s) => s.into_raw(),
                Err(_) => std::ptr::null_mut(),
            },
            Err(e) => {
                throw(&mut env, &e);
                std::ptr::null_mut()
            }
        }
    })
}

/// Sets (empty value clears) the metadata `keys` → `values`, optionally removing all first. 0 = ok, -1 = error.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeSetMetadata(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    keys: JObjectArray,
    values: JObjectArray,
    remove_all: jboolean,
    out_path: JString,
) -> jint {
    guarded!(env, -1, {
        let (Ok(k), Ok(v)) = (string_array(&mut env, &keys), string_array(&mut env, &values)) else {
            if !env.exception_check().unwrap_or(false) {
                throw(&mut env, "Los metadatos no son válidos");
            }
            return -1;
        };
        if k.len() != v.len() {
            throw(&mut env, "Los metadatos no son válidos");
            return -1;
        }
        let Some(bytes) = read_input(&mut env, &path) else { return -1 };
        let pwd = jstr(&mut env, &password);
        let entries: Vec<(String, String)> = k.into_iter().zip(v).collect();
        let r = security::set_metadata(bytes, pwd.as_deref(), &entries, remove_all != JNI_FALSE);
        finish(&mut env, &out_path, r)
    })
}

/// The paragraphs on `page` (0-based) in `text_edit::paragraphs_text`'s line format.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeTextParagraphs(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        match text_edit::paragraphs(bytes, pwd.as_deref(), page.max(0) as usize) {
            Ok(list) => match env.new_string(text_edit::paragraphs_text(&list)) {
                Ok(s) => s.into_raw(),
                Err(_) => std::ptr::null_mut(),
            },
            Err(e) => {
                throw(&mut env, &e);
                std::ptr::null_mut()
            }
        }
    })
}

/// 1 when `text` fits in paragraph `block`'s box, 0 when it grows past it, -1 after throwing.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeTextFits(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
    block: jint,
    text: JString,
) -> jint {
    guarded!(env, -1, {
        let Some(bytes) = read_input(&mut env, &path) else { return -1 };
        let pwd = jstr(&mut env, &password);
        let text = jstr(&mut env, &text).unwrap_or_default();
        match text_edit::fits(bytes, pwd.as_deref(), page.max(0) as usize, block.max(0) as usize, &text) {
            Ok(f) => f as jint,
            Err(e) => {
                throw(&mut env, &e);
                -1
            }
        }
    })
}

/// Rewrites paragraph `block` on `page` with `text` into `out_path`. Returns the substitute font
/// the engine used ("" when none), or null after throwing.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeEditText(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
    block: jint,
    text: JString,
    out_path: JString,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        let text = jstr(&mut env, &text).unwrap_or_default();
        match text_edit::apply(bytes, pwd.as_deref(), page.max(0) as usize, block.max(0) as usize, &text) {
            Ok((out, substituted)) => {
                if !write_output(&mut env, &out_path, &out) {
                    return std::ptr::null_mut();
                }
                match env.new_string(substituted.unwrap_or_default()) {
                    Ok(s) => s.into_raw(),
                    Err(_) => std::ptr::null_mut(),
                }
            }
            Err(e) => {
                throw(&mut env, &e);
                std::ptr::null_mut()
            }
        }
    })
}

/// A text result as a Java string, or null after throwing `Err`'s Spanish message.
fn text_result(env: &mut JNIEnv, r: Result<String, String>) -> jstring {
    match r {
        Ok(s) => match env.new_string(s) {
            Ok(s) => s.into_raw(),
            Err(_) => std::ptr::null_mut(),
        },
        Err(e) => {
            throw(env, &e);
            std::ptr::null_mut()
        }
    }
}

/// The paragraphs on `page` with their runs, in `text_edit::paragraphs_styled_text`'s `P`/`R` format.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeTextParagraphsStyled(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        let r = text_edit::paragraphs(bytes, pwd.as_deref(), page.max(0) as usize).map(|l| text_edit::paragraphs_styled_text(&l));
        text_result(&mut env, r)
    })
}

/// The page's font inventory in `text_edit::fonts_text`'s format, or null after throwing.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeTextFonts(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        let r = text_edit::fonts(bytes, pwd.as_deref(), page.max(0) as usize).map(|l| text_edit::fonts_text(&l));
        text_result(&mut env, r)
    })
}

/// The page's distinct text colours, one `RRGGBB` per line, or null after throwing.
#[no_mangle]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeTextColors(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        let r = text_edit::colors(bytes, pwd.as_deref(), page.max(0) as usize).map(|l| l.iter().map(|c| format!("{c}\n")).collect());
        text_result(&mut env, r)
    })
}

/// 1 when `text` styled by `spec` (`text_edit` module doc) fits in paragraph `block`'s box, 0 when
/// it grows past it, -1 after throwing.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeTextFitsStyled(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
    block: jint,
    text: JString,
    spec: JString,
) -> jint {
    guarded!(env, -1, {
        let Some(bytes) = read_input(&mut env, &path) else { return -1 };
        let pwd = jstr(&mut env, &password);
        let text = jstr(&mut env, &text).unwrap_or_default();
        let spec = jstr(&mut env, &spec).unwrap_or_default();
        match text_edit::fits_styled(bytes, pwd.as_deref(), page.max(0) as usize, block.max(0) as usize, &text, &spec) {
            Ok(f) => f as jint,
            Err(e) => {
                throw(&mut env, &e);
                -1
            }
        }
    })
}

/// Rewrites paragraph `block` on `page` with `text` styled by `spec` (`text_edit` module doc) into
/// `out_path`. Returns the substitute font the engine used ("" when none), or null after throwing.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_pdfcraft_mobile_nativebridge_PdfCraftBridge_nativeEditTextStyled(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
    password: JString,
    page: jint,
    block: jint,
    text: JString,
    spec: JString,
    out_path: JString,
) -> jstring {
    guarded!(env, std::ptr::null_mut(), {
        let Some(bytes) = read_input(&mut env, &path) else { return std::ptr::null_mut() };
        let pwd = jstr(&mut env, &password);
        let text = jstr(&mut env, &text).unwrap_or_default();
        let spec = jstr(&mut env, &spec).unwrap_or_default();
        match text_edit::apply_styled(bytes, pwd.as_deref(), page.max(0) as usize, block.max(0) as usize, &text, &spec) {
            Ok((out, substituted)) => {
                if !write_output(&mut env, &out_path, &out) {
                    return std::ptr::null_mut();
                }
                text_result(&mut env, Ok(substituted.unwrap_or_default()))
            }
            Err(e) => {
                throw(&mut env, &e);
                std::ptr::null_mut()
            }
        }
    })
}

#[cfg(test)]
mod tests {
    use super::checked_pages;

    #[test]
    fn valid_indices_pass_through_unchanged() {
        assert_eq!(checked_pages(vec![0, 2, 2, 7]), Ok(vec![0, 2, 2, 7]));
        assert_eq!(checked_pages(vec![]), Ok(vec![]));
    }

    #[test]
    fn any_negative_index_is_rejected_not_clamped() {
        for raw in [vec![-1], vec![0, 3, -5], vec![i32::MIN]] {
            let e = checked_pages(raw.clone()).unwrap_err();
            assert!(e == "El número de página no es válido", "{raw:?}: {e}");
        }
    }
}
