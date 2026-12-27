# AGENTS.md — ShantiMobile

## What this repo is

ShantiMobile is an Android keyboard app built on the same engine used by ShantiKeyboard for Linux (`/home/hasan/Projects/Shanti/OpenBangla-Keyboard-Shanti`), so all features and settings match the desktop version, with additional mobile-specific settings and customizations. Under the hood it uses Android's keyboard specifications and software layers to function on Android.

The app is purely Rust plus the Android layers required for support (input method service, UniFFI bridge, resources, manifest). Feature parity with the desktop Shanti engine is the default; Android-only settings are additive.

## Verified developer commands

| Step | Command | Purpose |
|------|---------|---------|
| Host check | `cargo check --all-targets` | Verify Rust crates compile (host) |
| Host test | `cargo test --locked` | Run unit tests (host) |
| Host clippy | `cargo clippy --all-targets -- -D warnings` | Lint (host, warnings denied) |
| Host fmt | `cargo fmt --check` | Format check (host) |
| Build native libs | `ANDROID_NDK_HOME=$HOME/Android/Sdk/ndk/28.2.13676358 cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o app/src/main/jniLibs build -p shanti-uniffi --release` | Cross-compile `libshanti_uniffi.so` into `jniLibs` |
| Assemble Debug APK | `ANDROID_HOME=$HOME/Android/Sdk ./gradlew :app:assembleDebug` | Debug APK |
| Assemble Release APK | `ANDROID_HOME=$HOME/Android/Sdk ./gradlew :app:assembleRelease` | Release APK (shrunk, stripped) |
| Install on device | `adb install app/build/outputs/apk/debug/app-debug.apk` | Install for testing |
| Enable IME | System Settings → Languages & input → On-screen keyboard → ShantiMobile | Activate IME |

**Command order:** `cargo fmt --check` → `cargo clippy --all-targets -- -D warnings` → `cargo test --locked` → `cargo ndk build --release` → `./gradlew assembleDebug|Release` → `adb install` → device test.

## Toolchain (verified installed)

- Rust targets: `aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android` (rustup stable 1.100.1)
- NDK: `28.2.13676358` at `$HOME/Android/Sdk/ndk/28.2.13676358` (`ANDROID_NDK_HOME`)
- cargo-ndk: `4.1.2` (`cargo install cargo-ndk`)
- Gradle wrapper: `./gradlew` (Gradle 8.7)
- Android SDK: `$HOME/Android/Sdk` (platforms 34, 35; build-tools 34.0.0, 35.0.0; adb in platform-tools)

## Repo layout

```
Cargo.toml                  # Rust workspace root (6 crates)
.cargo/config.toml          # cargo-ndk runners + ANDROID_NDK_HOME/env
crates/shanti-keysyms/      # keysym → virtual-key table (single source, no android deps)
crates/shanti-layout/       # layout JSON model (serde, flattened key map)
crates/shanti-paths/        # Android data-dir discovery (internal files/no-backup/cache)
crates/shanti-config/       # INI settings (hand-rolled parser, no external crate)
crates/shanti-core/         # engine state machine (pure Rust, no android/ffi)
crates/shanti-uniffi/       # UniFFI FFI bindings + uniffi-bindgen (cdylib; depends on shanti-core)
app/                        # Android Gradle module (Kotlin IME service + UniFFI)
app/build.gradle.kts        # App module build config
app/src/main/AndroidManifest.xml  # IME service + BIND_INPUT_METHOD + subtypes
app/src/main/res/xml/method.xml   # IME metadata + layout subtypes
app/src/main/res/xml/settings_prefs.xml  # Settings preference screen
app/src/main/java/com/shanti/mobile/ShantiInputMethodService.kt  # InputMethodService
app/src/main/java/com/shanti/mobile/ShantiSettingsActivity.kt    # Settings activity
app/src/main/java/com/shanti/mobile/KeyboardView.kt              # Material You key grid view (48dp touch targets)
app/src/main/java/com/shanti/mobile/KeyboardLayout.kt            # QWERTY layout model with Bangla phonetic keycaps
app/src/main/java/com/shanti/mobile/CandidatesView.kt            # Material You candidate chip bar
app/src/main/java/com/shanti/mobile/uniffi/shanti_uniffi.kt  # generated UniFFI Kotlin bindings
app/src/main/java/com/shanti/mobile/jni/JniBridge.kt              # adapter delegating to UniFFI ShantiEngine
app/src/main/assets/layouts/*.json    # Bundled layout files (8 layouts)
app/src/main/assets/dictionary.json   # Dictionary suggestions
app/src/main/assets/regex.json        # Phonetic regex patterns
app/src/main/assets/suffix.json       # Suffix inflection
app/src/main/assets/kalpurush.ttf     # Bengali font
app/src/main/jniLibs/<abi>/libshanti_uniffi.so  # cargo-ndk output (engine + UniFFI exports)
settings.gradle.kts         # Gradle settings (includes :app)
gradle.properties           # AndroidX + Jetifier enabled
SPEC.md                     # Feature + Material You UI/UX spec (feature parity matrix)
AGENTS.md                   # this file
```

## Crate boundaries (real entrypoints)

- `shanti-keysyms` — `virtual_key_for_keysym(u32) -> Option<VirtualKey>`; `keysym_for_virtual_key(VirtualKey) -> Option<u32>`
- `shanti-layout` — `LayoutFile` (serde from JSON), `LayoutMap` (flattened `Key_<code>_<mode>` → output), `LayoutType` (Fixed/Phonetic)
- `shanti-paths` — `Paths::new(files_dir: &Path)` → `data_dir`, `no_backup_dir`, `cache_dir`; `layouts_dir()`, `autocorrect_file()`, `settings_file()`
- `shanti-config` — `Config::load(path)`, `get_str/get_bool/get_int`, `set_str/set_bool/set_int`, `save()`
- `shanti-core` — `Engine::new(files_dir)`, `load_layout(name, json)`, `switch_layout(name)`, `key_down(VirtualKey) -> KeyResult`, `state() -> &EngineState`, `set_dictionary`, `set_arabic_dictionary`, `get_setting/set_setting/save_settings`
- `shanti-uniffi` — `ShantiEngine` (`Arc<Mutex<Engine>>`), `FfiKeyResult`, `FfiVirtualKey`, `FfiKeyMode`, `FfiCandidate`, `FfiEngineState`, `ShantiError`, and `uniffi-bindgen` CLI binary
- Android host: `ShantiInputMethodService.kt` (extends `InputMethodService`), `KeyboardView.kt` (48dp touch targets), `CandidatesView.kt` (candidate chips)

## Upstream engine conventions (reference only)

The Shanti engine lives at `/home/hasan/Projects/Shanti/OpenBangla-Keyboard-Shanti`. Conventions carried over:

- Single-sourced keysym → riti virtual-key table (`shanti-keysyms`).
- Engine state machine + settings application in `shanti-core`; layout model in `shanti-layout`.
- Concise imperative commit subjects; update `CHANGELOG.md` and docs in the same commit.
- No emojis in code or docs unless asked.

Do not copy Linux-specific contracts (IBus bus name, Flatpak app id, `~/.config/Shanti/Shanti.conf`, GTK4/libadwaita) into this repo — they are out of scope for Android.

## UI/UX (Material You, replaces Adwaita/GTK4)

- Material 3 (`Theme.Material3.Dynamic`); dynamic color from wallpaper; light/dark/system toggle.
- 48×48dp minimum touch targets on every key and candidate chip; key gaps count toward touch area.
- Keyboard ≤ 50% of screen in non-fullscreen mode; fullscreen allowed in landscape.
- Candidate bar: fixed-height surface above keyboard, leading dismiss, trailing chevron, horizontally scrolling chips.
- All icons: Material Symbols (no GTK symbolic icons).
- Accessibility: content descriptions on keys/candidates, TalkBack traversal, ≥ 4.5:1 contrast.
- No desktop windowing: single IME window (input view + candidates view); no floating top bar.

## Feature parity

See `SPEC.md` for the full feature parity matrix (T1–T28 desktop features, M1–M13 mobile additions) and data attribution.

## Do-not list

- Do not commit build output, credentials, or machine-specific configuration.
- Do not write to system paths; keep installs under the user's home.
- Do not reintroduce Linux/IBus/Flatpak/GTK contracts into this Android repo.
- Do not add emojis in code or docs unless asked.
- Do not hardcode NDK paths in source; use `ANDROID_NDK_HOME` env or cargo-ndk detection.
