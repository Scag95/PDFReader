//! Panic guard shared by every JNI entry point: a Rust panic must never unwind into the JVM
//! (that aborts the process); it becomes a thrown `java.lang.RuntimeException` instead.

use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

/// Runs `f`; a panic becomes `Err(message)`.
pub fn run_guarded<R>(f: impl FnOnce() -> R) -> Result<R, String> {
    catch_unwind(AssertUnwindSafe(f)).map_err(panic_message)
}

fn panic_message(p: Box<dyn std::any::Any + Send>) -> String {
    if let Some(s) = p.downcast_ref::<&str>() {
        (*s).to_string()
    } else if let Some(s) = p.downcast_ref::<String>() {
        s.clone()
    } else {
        "unknown panic".to_string()
    }
}

/// Throws the `RuntimeException` for a panic message (no-op if an exception is already pending).
pub fn throw_panic(env: &mut JNIEnv, msg: &str) {
    if !env.exception_check().unwrap_or(false) {
        let _ = env.throw_new("java/lang/RuntimeException", format!("Internal error: {msg}"));
    }
}

/// `guarded!(env, default, { body })` — `body` may `return`; on panic throws and yields `default`.
macro_rules! guarded {
    ($env:ident, $default:expr, $body:block) => {{
        match $crate::guard::run_guarded(|| $body) {
            Ok(v) => v,
            Err(m) => {
                $crate::guard::throw_panic(&mut $env, &m);
                $default
            }
        }
    }};
}
pub(crate) use guarded;

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ok_value_passes_through() {
        assert_eq!(run_guarded(|| 7), Ok(7));
    }

    #[test]
    fn str_panic_becomes_err_with_message() {
        assert_eq!(run_guarded(|| -> i32 { panic!("boom") }), Err("boom".to_string()));
    }

    #[test]
    fn string_panic_becomes_err_with_message() {
        let n = 3;
        assert_eq!(run_guarded(|| -> i32 { panic!("bad {n}") }), Err("bad 3".to_string()));
    }

    #[test]
    fn early_return_inside_guard_works() {
        let r = run_guarded(|| {
            if true {
                return 1;
            }
            2
        });
        assert_eq!(r, Ok(1));
    }
}
