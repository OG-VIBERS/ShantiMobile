# ShantiMobile — Architecture

## Overview

ShantiMobile is an Android Input Method Editor (IME) port of ShantiKeyboard.
It uses a **pure Rust engine** (`shanti-core` and dependencies) for all
keyboard/transliteration logic, with a **Kotlin Android host** that provides
the IME service, UI views, and JNI bridge.

The boundary is strict: the Rust core has **zero** `android.*`/`jni`
dependencies and is unit-testable on the host. The Kotlin host layer owns all
Android APIs and talks to Rust through a single JNI seam.

## Crate boundaries

| Crate | Responsibility | Android deps? |
|-------|---------------|---------------|
| `shanti-keysyms` | keysym → virtual-key table (single source) | No |
| `shanti-layout` | Layout JSON model (Avro/fixed, flattened key map) | No |
| `shanti-paths` | Android data-dir discovery (internal files/no-backup/cache) | No |
| `shanti-config` | INI settings (hand-rolled parser, no external crate) | No |
| `shanti-core` | Engine state machine (pure Rust, cdylib for JNI) | No |
| `shanti-jni` | JNI exports (cdylib; depends on shanti-core + jni) | No (JNI only) |

## Kotlin host layer

| File | Responsibility |
|------|---------------|
| `ShantiInputMethodService.kt` | `InputMethodService` subclass; input view, candidates view, `InputConnection`, input-type handling |
| `KeyboardView.kt` | Custom key grid `View` (48dp touch targets, Material You colors) |
| `CandidatesView.kt` | Candidate chip bar above keyboard |
| `JniBridge.kt` | JNI bridge to Rust engine (`shanti_core` + `shanti_jni`) |
| `LayoutManager.kt` | Layout asset loading, switching, metadata |
| `ShantiSettingsActivity.kt` | Material You settings activity; syncs to Rust engine via JNI |

## Data flow

```
User taps key
    → KeyboardView.onKey()
    → ShantiInputMethodService.onKeyTap()
    → JniBridge.keyDown(type, char)
    → JNI → shanti-jni native_key_down()
    → shanti-core Engine.key_down(VirtualKey)
    → EngineState updated (composing, candidates)
    → JniBridge.getComposing() / getCandidates()
    → CandidatesView.showCandidates() / KeyboardView.invalidate()
```

## JNI seam

`shanti-jni` exports these `extern "C"` functions (matched to `JniBridge`
`external` declarations):

- `nativeInit(files_dir)` — create engine rooted at app internal files dir
- `nativeKeyDown(key_type, char_code)` — process a key press; returns result code
- `nativeGetComposing()` — current composing text
- `nativeGetCandidates()` — JSON array of candidate strings
- `nativeGetComposingLength()` — composing length
- `nativeClearComposing()` — reset composing state
- `nativeSwitchLayout(layout_name)` — switch active layout
- `nativeGetSetting(section, key, default)` — read a setting
- `nativeSetSetting(section, key, value)` — write a setting
- `nativeSaveSettings()` — persist settings to disk
- `nativeRelease()` — destroy engine

## UI/UX (Material You)

Replaces the desktop's Adwaita/GTK4 conventions:

- `Theme.Material3.Dynamic` — dynamic color from wallpaper; light/dark/system toggle
- 48×48dp minimum touch targets on every key and candidate chip
- Keyboard ≤ 50% of screen height (non-fullscreen); fullscreen in landscape
- Candidate bar: fixed-height surface, leading dismiss, trailing chevron, horizontally scrolling chips
- All icons: Material Symbols
- Accessibility: content descriptions, TalkBack traversal, ≥ 4.5:1 contrast

## Build

```
cargo fmt --check
cargo clippy --all-targets -- -D warnings
cargo test --locked
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o app/src/main/jniLibs build --release
./gradlew :app:assembleDebug   (or :app:assembleRelease)
adb install app/build/outputs/apk/debug/app-debug.apk
```

## Out of scope

- Linux/IBus/Flatpak/GTK contracts (desktop only)
- `~/.config/Shanti/Shanti.conf` path (Android uses app-internal files dir via `shanti-paths`)
- Desktop top-bar/panel integration (Android IME picker substitutes)
