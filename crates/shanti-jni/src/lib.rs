//! JNI bindings for the Shanti engine.
//!
//! This crate depends on `shanti-core` and `jni`, providing the `extern "C"`
//! exports that the Kotlin `JniBridge` calls into. `shanti-core` itself remains
//! platform-free; all JNI glue lives here.

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jint, jobject, jstring};
use jni::JNIEnv;
use shanti_core::{Engine, KeyResult, VirtualKey};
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

/// Result code returned by `native_key_down`.
#[repr(i32)]
enum KeyResultCode {
    Commit = 0,
    Compose = 1,
    ClearCompose = 2,
    None = 3,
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

/// `native_key_down(key_type: Int, char_code: Int) -> Int`
///
/// key_type: 0=BackSpace, 1=Return, 2=Space, 3=Char(char_code)
/// Returns: 0=Commit, 1=Compose, 2=ClearCompose, 3=None
#[no_mangle]
pub extern "C" fn Java_com_shanti_mobile_jni_JniBridge_nativeKeyDown(
    _env: JNIEnv,
    _class: JClass,
    key_type: jint,
    char_code: jint,
) -> jint {
    let code = with_engine(|eng| match key_type {
        0 => eng.key_down(VirtualKey::BackSpace),
        1 => eng.key_down(VirtualKey::Return),
        2 => eng.key_down(VirtualKey::Space),
        3 => eng.key_down(VirtualKey::Char(
            char::from_u32(char_code as u32).unwrap_or('\0'),
        )),
        _ => KeyResult::None,
    });
    match code {
        Some(KeyResult::Commit(_)) => KeyResultCode::Commit as jint,
        Some(KeyResult::Compose(_)) => KeyResultCode::Compose as jint,
        Some(KeyResult::ClearCompose) => KeyResultCode::ClearCompose as jint,
        Some(KeyResult::None) | None => KeyResultCode::None as jint,
    }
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
        let st = eng.state_mut();
        st.composing.clear();
        st.cursor_pos = 0;
        st.candidates.clear();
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
