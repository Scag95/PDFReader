//! JNI entry points of the Convertir tools. All logic lives in the plain modules
//! (`compress`, `images_pdf`, `extract`, `grayscale`); these only convert arguments.

use crate::{compress, extract, grayscale, images_pdf};
use jni::objects::{JClass, JObject, JObjectArray, JString};
use jni::sys::{jboolean, jfloat, jint, jlongArray, JNI_FALSE, JNI_TRUE};
use crate::guard::guarded;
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
