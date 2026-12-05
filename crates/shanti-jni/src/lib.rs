//! JNI bindings for the Shanti engine.
//!
//! This crate depends on `shanti-core` and `jni`, providing the `extern "C"`
//! exports that the Kotlin `JniBridge` calls into. `shanti-core` itself remains
//! platform-free; all JNI glue lives here.

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jobject, jstring};
use jni::JNIEnv;
use shanti_core::{Engine, KeyMode, KeyResult, VirtualKey};
use std::mem::ManuallyDrop;
use std::path::Path;
use std::sync::Mutex;

/// Global engine pointer (single IME instance per process).
static ENGINE: Mutex<Option<Box<Engine>>> = Mutex::new(None);

fn with_engine<F, R>(f: F) -> Option<R>
where
    F: FnOnce(&mut Engine) -> R,
{
    let mut guard = ENGINE.lock().unwrap();
    guard.as_mut().map(|eng| f(eng))
}

/// Encode a key result for the Kotlin host as JSON: the result code plus the
/// payload text (commit/compose). The engine clears its own state after a
/// commit, so the text must travel in this call.
fn key_result_json(result: &KeyResult) -> String {
    let (code, text) = match result {
        KeyResult::Commit(text) => (0, text.as_str()),
        KeyResult::Compose(text) => (1, text.as_str()),
        KeyResult::ClearCompose => (2, ""),
        KeyResult::None => (3, ""),
    };
    serde_json::json!({ "code": code, "text": text }).to_string()
}

/// Convert a `JString` into a raw `jstring` without running its destructor.
///
/// `ManuallyDrop` prevents the local reference from being deleted. The returned
/// `jstring` remains valid for the duration of the JNI call.
fn jstring_into_raw(jstr: JString) -> jstring {
    let md = ManuallyDrop::new(jstr);
    unsafe {
        let raw: jobject = std::ptr::read(&*md as *const JString as *const jobject);
        raw as jstring
    }
}

/// `native_init(files_dir: String)` — create the engine rooted at the app's
/// internal files dir. Called once from Kotlin `JniBridge.init`.
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeInit(
    mut env: JNIEnv,
    _class: JClass,
    files_dir: JString,
) {
    let dir: String = env.get_string(&files_dir).expect("files_dir").into();
    let engine = Box::new(Engine::new(Path::new(&dir)));
    *ENGINE.lock().unwrap() = Some(engine);
}

/// `native_key_down(key_type: Int, char_code: Int) -> String`
///
/// key_type: 0=BackSpace, 1=Return, 2=Space, 3=Char(char_code)
/// Returns JSON: `{"code": 0=Commit|1=Compose|2=ClearCompose|3=None, "text": "..."}`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeKeyDown(
    env: JNIEnv,
    _class: JClass,
    key_type: jint,
    char_code: jint,
) -> jstring {
    let result = with_engine(|eng| match key_type {
        0 => eng.key_down(VirtualKey::BackSpace),
        1 => eng.key_down(VirtualKey::Return),
        2 => eng.key_down(VirtualKey::Space),
        3 => eng.key_down(VirtualKey::Char(
            char::from_u32(char_code as u32).unwrap_or('\0'),
        )),
        _ => KeyResult::None,
    })
    .unwrap_or(KeyResult::None);
    let json = key_result_json(&result);
    jstring_into_raw(env.new_string(json).expect("key result"))
}

/// `native_get_composing() -> String`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeGetComposing(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let text = with_engine(|eng| eng.state().composing.clone()).unwrap_or_default();
    let jstr = env.new_string(text).expect("composing");
    jstring_into_raw(jstr)
}

/// `native_get_candidates() -> String` (JSON array of candidate texts)
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeGetCandidates(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    let cands = with_engine(|eng| {
        eng.state()
            .candidates
            .iter()
            .map(|c| c.text.clone())
            .collect::<Vec<_>>()
    })
    .unwrap_or_default();
    let json = serde_json::to_string(&cands).unwrap_or_else(|_| "[]".to_string());
    let jstr = env.new_string(json).expect("candidates");
    jstring_into_raw(jstr)
}

/// `native_get_composing_length() -> Int`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeGetComposingLength(
    _env: JNIEnv,
    _class: JClass,
) -> jint {
    with_engine(|eng| eng.state().composing.len() as jint).unwrap_or(0)
}

/// `native_clear_composing()`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeClearComposing(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Some(eng) = ENGINE.lock().unwrap().as_mut() {
        eng.reset_composing();
    }
}

/// `native_switch_layout(layout_name: String) -> Boolean`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeSwitchLayout(
    mut env: JNIEnv,
    _class: JClass,
    layout_name: JString,
) -> jboolean {
    let name: String = env.get_string(&layout_name).expect("layout_name").into();
    let ok = with_engine(|eng| eng.switch_layout(&name).is_ok()).unwrap_or(false);
    ok as jboolean
}

/// `native_load_layout(layout_name: String, json: String) -> Boolean`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeLoadLayout(
    mut env: JNIEnv,
    _class: JClass,
    layout_name: JString,
    json: JString,
) -> jboolean {
    let name: String = env.get_string(&layout_name).expect("layout_name").into();
    let text: String = env.get_string(&json).expect("json").into();
    let ok = with_engine(|eng| eng.load_layout(&name, &text).is_ok()).unwrap_or(false);
    ok as jboolean
}

/// `native_layout_output(layout_name: String, key_name: String, alt_gr: Boolean) -> String`
///
/// Returns the mapped character for a fixed-layout key, or an empty string.
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeLayoutOutput(
    mut env: JNIEnv,
    _class: JClass,
    layout_name: JString,
    key_name: JString,
    alt_gr: jboolean,
) -> jstring {
    let layout: String = env.get_string(&layout_name).expect("layout_name").into();
    let key: String = env.get_string(&key_name).expect("key_name").into();
    let mode = if alt_gr != 0 {
        KeyMode::AltGr
    } else {
        KeyMode::Normal
    };
    let output = with_engine(|eng| eng.layout_output(&layout, &key, mode))
        .flatten()
        .unwrap_or_default();
    jstring_into_raw(env.new_string(output).expect("layout output"))
}

/// `native_set_dictionary(json_array: String) -> Void`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeSetDictionary(
    mut env: JNIEnv,
    _class: JClass,
    json_array: JString,
) {
    let json: String = env.get_string(&json_array).expect("json_array").into();
    let words: Vec<String> = serde_json::from_str(&json).unwrap_or_default();
    with_engine(|eng| eng.set_dictionary(words));
}

/// `native_get_setting(section, key, default) -> String`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeGetSetting(
    mut env: JNIEnv,
    _class: JClass,
    section: JString,
    key: JString,
    default: JString,
) -> jstring {
    let section: String = env.get_string(&section).expect("section").into();
    let key: String = env.get_string(&key).expect("key").into();
    let default: String = env.get_string(&default).expect("default").into();
    let value = with_engine(|eng| eng.get_setting(&section, &key, &default))
        .unwrap_or_else(|| default.clone());
    let jstr = env.new_string(value).expect("setting");
    jstring_into_raw(jstr)
}

/// `native_set_setting(section, key, value)`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeSetSetting(
    mut env: JNIEnv,
    _class: JClass,
    section: JString,
    key: JString,
    value: JString,
) {
    let section: String = env.get_string(&section).expect("section").into();
    let key: String = env.get_string(&key).expect("key").into();
    let value: String = env.get_string(&value).expect("value").into();
    with_engine(|eng| eng.set_setting(&section, &key, &value));
}

/// `native_save_settings()`
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeSaveSettings(
    _env: JNIEnv,
    _class: JClass,
) {
    with_engine(|eng| {
        if let Err(e) = eng.save_settings() {
            eprintln!("failed to save settings: {}", e);
        }
    });
}

/// `native_release()` — destroy the engine.
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeRelease(_env: JNIEnv, _class: JClass) {
    *ENGINE.lock().unwrap() = None;
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn key_result_json_carries_text() {
        let json = key_result_json(&KeyResult::Commit("আমি".into()));
        let value: serde_json::Value = serde_json::from_str(&json).unwrap();
        assert_eq!(value["code"], 0);
        assert_eq!(value["text"], "আমি");

        let json = key_result_json(&KeyResult::ClearCompose);
        let value: serde_json::Value = serde_json::from_str(&json).unwrap();
        assert_eq!(value["code"], 2);
        assert_eq!(value["text"], "");
    }
}
