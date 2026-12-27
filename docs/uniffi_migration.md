# ShantiMobile UniFFI Migration Plan

## Scope and Goals

Replace the hand-written `shanti-jni` bridge (`crates/shanti-jni` + `JniBridge.kt`) with generated Mozilla UniFFI Kotlin bindings backed by a new `crates/shanti-uniffi` crate.

Goals:
- Eliminate manual `extern "C" fn Java_...` boilerplate, raw `ManuallyDrop<JString>` handling, and `serde_json` marshaling for `KeyResult`, `Candidate` lists, and dictionary arrays.
- Expose `shanti_core::Engine` as a thread-safe UniFFI `Object` (`Arc<Mutex<Engine>>`) with typed records, enums, and errors.
- Keep `shanti-core` completely free of `uniffi`, `jni`, and `android.*` dependencies.
- Enable incremental porting of pure-logic Kotlin modules into Rust with zero-guesswork FFI data types.

---

## 1. Crate Version, Gradle Dependency, and ProGuard Rules

### Toolchain Compatibility Baseline

Verified repository versions (`Cargo.toml`, `build.gradle.kts`, `gradle-wrapper.properties`, `AGENTS.md`):
- Rust toolchain: `1.100.1`
- `cargo-ndk`: `4.1.2`
- Android NDK: `28.2.13676358`
- Android Gradle Plugin (AGP): `8.2.0`
- Kotlin Gradle Plugin: `1.9.22`
- Gradle: `8.7`
- Android SDK config: `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`, `jvmTarget = "1.8"`

### Exact UniFFI and Error Crate Versions

Pin `uniffi` to `0.29` (latest `0.29.x`, e.g. `0.29.5`):
- MSRV is Rust `1.82.0`, fully compatible with toolchain `1.100.1`.
- Mature proc-macro support (`#[uniffi::export]`, `uniffi::setup_scaffolding!()`) without requiring `.udl` files or `build.rs`.
- Generates Kotlin code targeting Java 8 / Android `minSdk 24` cleanly with JNA 5.x and Kotlin `1.9.22` under AGP `8.2.0`.

In `crates/shanti-uniffi/Cargo.toml`:
```toml
[dependencies]
shanti-core = { path = "../shanti-core" }
thiserror = "2"
uniffi = { version = "0.29.5", features = ["cli"] }
```

Note on `features = ["cli"]`: enables `uniffi::uniffi_bindgen_main()` for a local `uniffi-bindgen` binary target in the workspace, guaranteeing exact version parity between the proc-macros compiled into `libshanti_uniffi.so` and the Kotlin bindings generator.

### UniFFI Kotlin Configuration (`crates/shanti-uniffi/uniffi.toml`)

```toml
[bindings.kotlin]
package_name = "com.shanti.mobile.uniffi"
cdylib_name = "shanti_uniffi"
android = true
```

- `package_name`: isolates generated code in `com.shanti.mobile.uniffi` (matching the existing `com.shanti.mobile.jni` separation).
- `cdylib_name`: instructs JNA to load `libshanti_uniffi.so` (`System.loadLibrary("shanti_uniffi")` via JNA `Native.load`).
- `android = true`: selects Android-compatible cleanup behavior instead of Java 9+ `java.lang.ref.Cleaner` (which requires Android API 33+, above `minSdk = 24` and `jvmTarget = "1.8"`).

### Gradle Dependency (`app/build.gradle.kts`)

Add JNA using the `@aar` artifact classifier so AGP packages `libjnidispatch.so` native binaries per ABI into the APK:

```kotlin
dependencies {
    implementation("net.java.dev.jna:jna:5.14.0@aar")
    // ... existing androidx / material dependencies ...
}
```

### ProGuard / R8 Keep Rules (`app/proguard-rules.pro`)

Because `buildTypes.release` enables `isMinifyEnabled = true` and `isShrinkResources = true`, R8 will strip JNA reflection targets and UniFFI data classes unless explicitly kept.

Add to `app/proguard-rules.pro`:

```proguard
# Keep attributes needed by JNA and UniFFI reflection
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod

# JNA core runtime and native dispatch
-keep class com.sun.jna.** { *; }
-keepclassmembers class com.sun.jna.** {
    native <methods>;
    public *;
}
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# Generated UniFFI Kotlin bindings and JNA FFI structs
-keep class com.shanti.mobile.uniffi.** { *; }
-keepclassmembers class com.shanti.mobile.uniffi.** { *; }
```

Once `JniBridge.kt` is retired at the end of migration, remove the obsolete `-keep class com.shanti.mobile.jni.JniBridge { *; }` rule.

---

## 2. Crate Design: `crates/shanti-uniffi`

### Workspace Changes (when implementing)

1. `Cargo.toml`: replace `"crates/shanti-jni"` with `"crates/shanti-uniffi"` in `[workspace] members`.
2. `crates/shanti-core/Cargo.toml`: change `crate-type = ["cdylib", "lib"]` to `crate-type = ["lib"]`. Previously `shanti_core` and `shanti_jni` were loaded as two separate `.so` files; with UniFFI, `shanti-core` links statically into `libshanti_uniffi.so`, cutting APK native library count in half.
3. Delete `crates/shanti-jni/` once cutover is verified.

### `crates/shanti-uniffi` File Layout

```
crates/shanti-uniffi/
  Cargo.toml
  uniffi.toml
  src/
    lib.rs              # uniffi::setup_scaffolding!() + FFI types + ShantiEngine
    bin/
      uniffi-bindgen.rs # fn main() { uniffi::uniffi_bindgen_main(); }
```

`crates/shanti-uniffi/Cargo.toml`:
```toml
[package]
name = "shanti-uniffi"
version = "0.1.0"
edition = "2021"

[lib]
name = "shanti_uniffi"
path = "src/lib.rs"
crate-type = ["cdylib", "lib"]

[[bin]]
name = "uniffi-bindgen"
path = "src/bin/uniffi-bindgen.rs"

[dependencies]
shanti-core = { path = "../shanti-core" }
thiserror = "2"
uniffi = { version = "0.29.5", features = ["cli"] }

[lints]
workspace = true
```

Notes on `crate-type = ["cdylib", "lib"]`:
- `cdylib` produces `libshanti_uniffi.so` for Android ABIs via `cargo-ndk` and for host binding extraction.
- `lib` allows `cargo test --locked` in `shanti-uniffi` and allows `bin/uniffi-bindgen.rs` to compile in the same crate.

### Typed FFI Surface (`src/lib.rs`)

No `.udl` file or `build.rs` is needed. Call `uniffi::setup_scaffolding!();` at crate root and annotate types with proc-macros.

`shanti-core` remains untouched (pure Rust, no `uniffi` dependency). `shanti-uniffi` defines FFI-safe mirror types with `From` conversions. Notice two UniFFI type rules respected below:
- UniFFI has no primitive `char` type: use `u32` (Unicode scalar value) in `FfiVirtualKey::Char { code_point: u32 }`.
- UniFFI has no `usize` type: map `Candidate.index` and `EngineState.cursor_pos` to `u32`.

#### Typed Enums, Records, and Errors

```rust
use shanti_core::{Candidate, Engine, EngineState, KeyMode, KeyResult, VirtualKey};
use std::path::Path;
use std::sync::{Arc, Mutex};

uniffi::setup_scaffolding!();

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Enum)]
pub enum FfiKeyResult {
    Commit { text: String },
    Compose { text: String },
    ClearCompose,
    None,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiVirtualKey {
    BackSpace,
    Return,
    Space,
    Char { code_point: u32 },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, uniffi::Enum)]
pub enum FfiKeyMode {
    Normal,
    AltGr,
}

#[derive(Debug, Clone, PartialEq, Eq, uniffi::Record)]
pub struct FfiCandidate {
    pub index: u32,
    pub text: String,
}

#[derive(Debug, Clone, uniffi::Record)]
pub struct FfiEngineState {
    pub active_layout: String,
    pub composing: String,
    pub candidates: Vec<FfiCandidate>,
    pub cursor_pos: u32,
}

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum ShantiError {
    #[error("{message}")]
    Engine { message: String },
    #[error("engine mutex poisoned")]
    LockPoisoned,
}
```

#### `ShantiEngine` UniFFI Object (`Arc<Mutex<Engine>>`)

```rust
#[derive(uniffi::Object)]
pub struct ShantiEngine {
    inner: Arc<Mutex<Engine>>,
}

#[uniffi::export]
impl ShantiEngine {
    #[uniffi::constructor]
    pub fn new(files_dir: String) -> Self {
        Self {
            inner: Arc::new(Mutex::new(Engine::new(Path::new(&files_dir)))),
        }
    }

    pub fn load_layout(&self, name: String, json: String) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.load_layout(&name, &json)
            .map_err(|message| ShantiError::Engine { message })
    }

    pub fn switch_layout(&self, name: String) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.switch_layout(&name)
            .map_err(|message| ShantiError::Engine { message })
    }

    pub fn key_down(&self, key: FfiVirtualKey) -> Result<FfiKeyResult, ShantiError> {
        let mut eng = self.lock()?;
        let vk = match key {
            FfiVirtualKey::BackSpace => VirtualKey::BackSpace,
            FfiVirtualKey::Return => VirtualKey::Return,
            FfiVirtualKey::Space => VirtualKey::Space,
            FfiVirtualKey::Char { code_point } => {
                VirtualKey::Char(char::from_u32(code_point).unwrap_or('\0'))
            }
        };
        Ok(FfiKeyResult::from(eng.key_down(vk)))
    }

    pub fn state(&self) -> Result<FfiEngineState, ShantiError> {
        let eng = self.lock()?;
        Ok(FfiEngineState::from(eng.state()))
    }

    pub fn reset_composing(&self) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.reset_composing();
        Ok(())
    }

    pub fn layout_output(
        &self,
        layout_name: String,
        key_name: String,
        mode: FfiKeyMode,
    ) -> Result<Option<String>, ShantiError> {
        let eng = self.lock()?;
        let key_mode = match mode {
            FfiKeyMode::Normal => KeyMode::Normal,
            FfiKeyMode::AltGr => KeyMode::AltGr,
        };
        Ok(eng.layout_output(&layout_name, &key_name, key_mode))
    }

    pub fn set_dictionary(&self, words: Vec<String>) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.set_dictionary(words);
        Ok(())
    }

    pub fn get_setting(
        &self,
        section: String,
        key: String,
        default_value: String,
    ) -> Result<String, ShantiError> {
        let eng = self.lock()?;
        Ok(eng.get_setting(&section, &key, &default_value))
    }

    pub fn set_setting(
        &self,
        section: String,
        key: String,
        value: String,
    ) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.set_setting(&section, &key, &value);
        Ok(())
    }

    pub fn save_settings(&self) -> Result<(), ShantiError> {
        let mut eng = self.lock()?;
        eng.save_settings()
            .map_err(|e| ShantiError::Engine { message: e.to_string() })
    }
}
```

### What This Eliminates Compared to `shanti-jni`

| `shanti-jni` + `JniBridge.kt` | `shanti-uniffi` |
|---|---|
| Global `static ENGINE: Mutex<Option<Box<Engine>>>` + manual `nativeInit` / `nativeRelease` | Instance-scoped `ShantiEngine` (`Arc<Mutex<Engine>>`) with automatic `Disposable` lifecycle (`engine.close()`) |
| `key_result_json()` + Kotlin `JSONObject(nativeKeyDown(...))` | Typed sealed class `FfiKeyResult` (`Commit`, `Compose`, `ClearCompose`, `None`) |
| `nativeGetCandidates()` returning JSON array string + Kotlin `JSONArray` loop | `state().candidates` returning `List<FfiCandidate>` directly |
| `nativeSetDictionary(JSONArray(words).toString())` + `serde_json::from_str` | `setDictionary(words: List<String>)` directly |
| Separate `nativeGetComposing()`, `nativeGetComposingLength()`, `nativeGetCandidates()` calls | Single `state(): FfiEngineState` snapshot call |
| Silent `false` return on `switchLayout`/`loadLayout` failure | Typed `ShantiException.Engine(message)` thrown on errors |
| Manual `System.loadLibrary("shanti_core")` + `System.loadLibrary("shanti_jni")` | Single `libshanti_uniffi.so` loaded automatically by generated JNA bindings |

### Kotlin Cutover Strategy

1. Generate `app/src/main/java/com/shanti/mobile/uniffi/shanti_uniffi.kt`.
2. Update `JniBridge.kt` first as an internal adapter holding `private var engine: ShantiEngine?` (calling `ShantiEngine(filesDir)`, `engine.keyDown(...)`, `engine.state()`, `engine.close()`). All callers (`ShantiInputMethodService.kt`, `ShantiSettingsActivity.kt`, `LayoutManager.kt`) continue working with minimal diff while JSON serialization disappears.
3. Once verified on device, optionally rename `JniBridge.kt` to `EngineSession.kt` (owning `InputConnection` + `ShantiEngine`) and delete `KeyResult.kt` in favor of `FfiKeyResult`.

---

## 3. Exact Build and Binding Generation Command Sequence

### Important Interaction with `[profile.release] strip = true`

`Cargo.toml` sets `strip = true` under `[profile.release]`. `uniffi-bindgen generate --library` extracts FFI metadata from symbols inside the compiled shared library, so running it against a stripped release `.so` fails.

Solution:
1. Build a host **debug** (unstripped) `cdylib` of `shanti-uniffi` for binding generation.
2. Build stripped Android `.so` libraries with `cargo ndk ... build --release` for packaging into `app/src/main/jniLibs/`.

### Command Sequence

```bash
# 1. Standard Rust host checks
cargo fmt --check
cargo clippy --all-targets -- -D warnings
cargo test --locked

# 2. Build unstripped host cdylib for UniFFI metadata extraction
cargo build -p shanti-uniffi

# 3. Generate Kotlin bindings directly into app/src/main/java
cargo run -p shanti-uniffi --bin uniffi-bindgen -- \
  generate \
  --library target/debug/libshanti_uniffi.so \
  --language kotlin \
  --config crates/shanti-uniffi/uniffi.toml \
  --out-dir app/src/main/java

# 4. Cross-compile stripped Android native libraries into jniLibs
ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/28.2.13676358 \
  cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \
  -o app/src/main/jniLibs build -p shanti-uniffi --release

# 5. Clean stale libshanti_core.so / libshanti_jni.so from app/src/main/jniLibs
#    (required once during migration so old .so files are not packaged in the APK)
rm -f app/src/main/jniLibs/*/libshanti_core.so app/src/main/jniLibs/*/libshanti_jni.so

# 6. Assemble and install APK
ANDROID_HOME=$HOME/Android/Sdk ./gradlew :app:assembleDebug
# or for release R8 verification:
ANDROID_HOME=$HOME/Android/Sdk ./gradlew :app:assembleRelease
```

Notes:
- Passing `-p shanti-uniffi` to `cargo ndk` ensures only `libshanti_uniffi.so` is emitted per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
- `cargo run -p shanti-uniffi --bin uniffi-bindgen` builds `uniffi-bindgen` against the exact workspace `Cargo.lock`, preventing version mismatch errors at runtime (`ContractVersion` / checksum checks).

---

## 4. Ordered Gradual Kotlin-to-Rust Porting Plan

Port modules one by one after the core `shanti-uniffi` cutover is live and verified. Each step moves pure logic/state into Rust (`shanti-core` or a sibling pure-Rust workspace crate), exports typed UniFFI structs/functions via `shanti-uniffi`, swaps the Kotlin caller to the generated binding, and keeps Android UI/framework side effects (`View`, `InputConnection`, `ClipboardManager`, SAF `ContentResolver`) in Kotlin.

| Order | Kotlin Module | Current Responsibilities | Rust Target & Crate | UniFFI Surface & Migration Notes |
|---|---|---|---|---|
| 1 | `DictionaryWords.kt` | Parses grouped `dictionary.json` via `JSONObject`/`JSONArray`, trims, deduplicates, flattens to `List<String>` | `shanti-core` (`Engine::load_dictionary_json(&mut self, json: &str)`) | Add `load_dictionary_json(json: String)` on `ShantiEngine`. Eliminates Kotlin JSON parsing and large `Vec<String>` FFI copies on startup. Keep `set_dictionary` only if needed for tests, or deprecate it. |
| 2 | `GraphemeDelete.kt` | Counts code points in the last user-perceived grapheme cluster via `java.text.BreakIterator` for `deleteSurroundingTextInCodePoints` | `shanti-core` (with `unicode-segmentation` crate) | Export `last_grapheme_code_points(text: String) -> u32`. Guarantees identical UAX #29 Bangla conjunct/ZWJ grapheme boundaries across all Android API levels and OEM ICU builds. |
| 3 | `JoystickNav.kt` | Pure drag geometry (`evaluateDrag`, `resolveDirection`, deadzone, `SpeedCurve`, `PressureSensitivity`, `NavDirection`, `JoystickSample`) | `shanti-core::joystick` | Export `FfiNavDirection`, `FfiPressureSensitivity`, `FfiSpeedCurve`, `FfiJoystickConfig`, `FfiJoystickSample`, and top-level `evaluate_joystick_drag(...) -> Option<FfiJoystickSample>`. Zero Android dependencies; unit-testable with `cargo test`. |
| 4 | `HardwareKeyboardController.kt` | Stateful `onKeyDown`/`onKeyUp` interception tracking, shortcuts (`Ctrl/Meta+Space`, `Shift+Space/Enter`, `Ctrl+Alt+L`), candidate nav, numpad, fixed/phonetic dispatch | `shanti-core::hardware` | Export `HardwareKeyRouter` (`#[derive(uniffi::Object)]`), `FfiHardwareContext`, and `FfiHardwareKeyDecision` enum. Pass raw Android `keyCode` and `metaState` ints; keep `InputConnection` and `View` actions in `ShantiInputMethodService.kt`. |
| 5 | `ClipboardHistory.kt` | In-memory deduped clipboard queue (`maxItems`, `ClipItem`, `togglePin`, pinned-first ordering, `remove`, `clearUnpinned`) | `shanti-core::clipboard` (or `shanti-clipboard` + `shanti-paths`) | Export `ClipboardStore` (`#[derive(uniffi::Object)]`) and `FfiClipItem` record. Unlocks optional atomic disk persistence under `files_dir` and sharing history rules with desktop Shanti. `ClipboardPanelView.kt` remains pure UI. |
| 6 | `EmojiCatalog.kt` | Static Unicode 15.0/15.1/16.0 catalog across 8 categories, keyword search, and `RecentEmojis` MRU (`maxItems = 28`) | `shanti-emoji` (new workspace crate) or `shanti-core::emoji` | Export `emoji_categories() -> Vec<FfiEmojiCategory>`, `search_emojis(query: String) -> Vec<FfiEmojiEntry>`, and `RecentEmojiStore` object (with optional persistence via `shanti-paths`). Keep `EmojiPanelView.kt` purely for rendering. |
| 7 | `WhisperModelManager.kt` | Manages `.bin` models under `no_backup_dir/whisper/`, resolution order (`SMALL -> BASE -> TINY -> custom`), atomic `.tmp` import, deletion, RMS audio helpers | `shanti-whisper` (future crate) or `shanti-core::whisper` | Port last. Export `WhisperModelStore` accepting `no_backup_dir: String` (from `Paths::new`), returning typed `FfiInstalledWhisperModel` records and path resolution. Kotlin retains SAF `InputStream` copy to a staging path, preparing directly for future Rust `whisper.cpp` / `whisper-rs` inference without extra FFI audio copies. |
