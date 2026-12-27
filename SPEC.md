# ShantiMobile — Feature & UI/UX Spec

**Source of truth for the Android port of ShantiKeyboard.** This spec enumerates every ShantiDesktop keyboard feature that must be present on Android, plus mobile-specific additions, and defines the Material You UI/UX treatment (replacing the desktop Adwaita/GTK4 conventions).

**Status:** Plan — to be implemented per the ordered task list in the implementation plan.

---

## 1. Feature parity matrix — ShantiDesktop → ShantiMobile

Every feature below exists in ShantiKeyboard (desktop) per `README.adoc` (Features + Settings reference). The "Android equivalent" column states how it maps to Android IME conventions.

| # | ShantiDesktop feature | Desktop control | Android equivalent / mapping | Required? |
|---|---------------------|-----------------|------------------------------|-----------|
| T1 | Phonetic input — Avro Phonetic | Layout menu → Avro Phonetic | IME subtype `bn_avro`, QWERTY visual grid + phonetic engine | Yes |
| T2 | Phonetic input — Khipro | Layout menu → Khipro | IME subtype `bn_khipro`, QWERTY visual grid + phonetic engine | Yes |
| T3 | Fixed layout — Avro Easy | Layout menu → Avro Easy | IME subtype `bn_avro_easy`, fixed key grid | Yes |
| T4 | Fixed layout — Borno | Layout menu → Borno | IME subtype `bn_borno`, fixed key grid | Yes |
| T5 | Fixed layout — Munir Optima | Layout menu → Munir Optima | IME subtype `bn_munir_optima`, fixed key grid | Yes |
| T6 | Fixed layout — National (Jatiya) | Layout menu → National | IME subtype `bn_jatiya`, fixed key grid | Yes |
| T7 | Fixed layout — Probhat | Layout menu → Probhat | IME subtype `bn_probhat`, fixed key grid | Yes |
| T8 | Fixed layout — UniBijoy | Layout menu → UniBijoy | IME subtype `bn_unibijoy`, fixed key grid | Yes |
| T9 | Unicode output (default) | Settings → Encoding → Unicode | Always UTF-8 output via `commitText` | Yes |
| T10 | ANSI (legacy Bijoy) output | Settings → Encoding → ANSI | Optional subtype/setting for legacy apps | No (v2) |
| T11 | Candidate window — dictionary suggestions | Settings → Phonetic → Show candidate window | Suggestion row inside the IME input view, above the keys | Yes |
| T12 | Candidate window — horizontal/vertical orientation | Settings → Phonetic → Candidate orientation | Horizontal strip (default) or a scrollable vertical list | Yes |
| T13 | Candidate window — English suggestions | Settings → Phonetic → Include English | Toggle in settings, mixed Bangla/English strip | No (tracked follow-up) |
| T14 | Candidate window — clickable candidates | Click candidate to commit | Tap candidate chip → commit, resets the raw buffer | Yes |
| T15 | Autocorrect entries | Settings → Phonetic → Manage AutoCorrect | Settings screen: add/edit/clear entries, live preview | No (tracked follow-up) |
| T16 | Smart quotation marks | Settings → General → Smart quoting | Toggle, auto-convert straight → typographic quotes | Yes |
| T17 | Auto vowel form | Settings → Fixed → Auto vowel form | Toggle, applied by fixed-layout engine | Yes |
| T18 | Auto chandra position | Settings → Fixed → Auto chandra position | Toggle, applied by fixed-layout engine | Yes |
| T19 | Old reph | Settings → Fixed → Old reph | Toggle, applied by fixed-layout engine | Yes |
| T20 | Traditional kar joining | Settings → Fixed → Traditional kar joining | Toggle, applied by fixed-layout engine | Yes |
| T21 | Modern or old kar order | Settings → Fixed → Kar order | Toggle, applied by fixed-layout engine | Yes |
| T22 | Number pad support | Settings → Fixed → Number pad | Numeric row/panel toggle | Yes |
| T23 | Previous-window suggestions | Settings → General → Enter key closes previous window + Fixed → Show previous window | Toggle, context-aware suggestions | Yes |
| T24 | Layout viewer (painted keycaps) | Top bar → View layout → Normal/AltGr | Settings → Layout preview screen (Normal + Shift/AltGr) | Yes |
| T25 | Install layout — import .avrolayout / .json | Settings → Install a layout | Asset picker → import to internal files dir | Yes |
| T26 | Settings save as you change (no Apply button) | All settings | DataStore/SharedPreferences, write-on-change | Yes |
| T27 | CLI checks (`--version`, `--check-data`) | `shanti-gui --version` | Settings → About → version + data integrity check | Yes |
| T28 | Legacy-safe upgrade (migration) | One-time migration from openbangla* paths | First-launch migration from legacy Avro/Ridmik user data if present | Yes (if detected) |

> **Parity note (Android IME UI mapping):** the suggestion row is now part of the
> IME input view, inline composing uses `setComposingText`, and layout
> selection/preview/install live in app settings with fixed-only installs.
> Engine-side option application (smart quotes, autocorrect, English
> suggestions, advanced fixed-layout transforms) remains the tracked Unit B
> follow-up.

### Desktop features explicitly NOT ported (out of scope for Android)

| # | Desktop feature | Reason |
|---|----------------|--------|
| D1 | GNOME top bar / panel integration | Android has no top-bar extension; IME picker substitutes |
| D2 | GNOME IBus component registration | Android uses `InputMethodService` + `BIND_INPUT_METHOD` |
| D3 | Flatpak packaging / systemd drop-in | Android uses APK + Gradle |
| D4 | GTK4/libadwaita GUI | Android uses Kotlin Views/Compose + Material You |
| D5 | `~/.config/Shanti/Shanti.conf` path | Android uses app-internal files dir (see `shanti-paths`) |

---

## 2. Mobile-only features (additive, not in desktop)

| # | Feature | Description | Android implementation |
|---|---------|-------------|------------------------|
| M1 | Material You theming | Dynamic color from wallpaper, light/dark, monochrome | `Theme.Material3.Dynamic`, `MaterialTheme.colorScheme` |
| M2 | Haptic feedback | Vibration on keypress | `HapticFeedbackConstants` / `Vibrator` |
| M3 | One-handed mode | Shift keyboard left/right for reachability | Offset key grid, settings toggle |
| M4 | Gesture / swipe typing | Slide across keys to input words | Touch trail detection, path-to-word matching |
| M5 | Resizable keyboard height | Adjustable key size | Settings slider, scale key grid |
| M6 | Emoji panel | Built-in emoji picker | Popup grid above candidates |
| M7 | Clipboard manager | History of copied text with pin/unpin | `ClipboardManager` + Room/DataStore history |
| M8 | Voice typing | Speech-to-text via system recognizer | `SpeechRecognizer` intent, microphone permission |
| M9 | Text-editing / cursor navigation | Inverted-T arrow cluster on Row 5 (tap, swipe, variable-speed joystick; up/down move lines) plus `Ctrl+C`/`V`/`X`/`Z`/`A` shortcuts | `KeyboardView` Inverted-T cluster + `DPAD_*` / `performContextMenuAction` |
| M10 | Spacebar swipe layout switching | Horizontal swipe on Spacebar cycles enabled layouts; Row 5 slot holds Emoji button | `Space` swipe gesture → `switchToNextInputMethod()` / layout cycle |
| M11 | Input-type-aware views | Password hides text, number shows numeric pad | `EditorInfo.inputType` checks in `onStartInputView` |
| M12 | Fullscreen / landscape handling | Adapt to orientation, don't exceed 50% screen non-fullscreen | `onEvaluateFullscreenMode()`, `onEvaluateInputViewShown()` |
| M13 | App-level settings activity | Launcher icon + settings page | `ACTION_MAIN` activity, `android:settingsActivity` |

---

## 3. Material You UI/UX guidelines (replacing Adwaita/GTK4)

ShantiMobile uses **Material 3 (Material You)** instead of the desktop's GTK4/libadwaita. The Android design system governs all visual and interaction decisions.

### 3.1 Color & theming

- **Dynamic color:** Enable `enableDynamicColor()` in the app theme so key colors derive from the user's wallpaper.
- **Light/dark:** Follow system theme (`isLightTheme` from `MaterialTheme`), with an explicit toggle (system / light / dark) in settings.
- **Primary/secondary/tertiary:** Derived from dynamic color or user-selected theme; keys use `surface`/`surfaceContainer` for background, `onSurface` for labels.
- **Candidate bar:** `surfaceContainerHighest` container, candidates on `onSurface` chips with `primary` tint for the selected suggestion.
- **No Adwaita-specific patterns:** no header bars, no stacked sidebars, no GTK symbolic icons; all icons are Material Symbols.

### 3.2 Touch targets & layout

- **Minimum touch target:** 48×48dp for every key and candidate chip (Material Design accessibility requirement).
- **Key gaps:** `horizontalGap`/`verticalGap` add dead zones between keys that still count toward touch area; visual key size can be smaller than touch area.
- **Keyboard height:** Occupies ≤ 50% of screen in non-fullscreen mode; fullscreen allowed in landscape per `onEvaluateFullscreenMode()`.
- **Candidate bar:** Fixed-height surface at the top of the keyboard (no separate control topbar above it); horizontally scrolling candidate chips, leading dismiss (X), trailing inline Clipboard/Mic icons (Phase 2) and expand chevron.
- **Laptop QWERTY layout (5 rows):**
  - Row 1: `` ` ~ ``, `1 !`–`0 )`, `- _`, `= +`, and top-right Backspace.
  - Row 2: `Tab`, `q`–`p`, `[ {`, `] }`, `\ |`.
  - Row 3: `Caps Lock` (with active indicator dot), `a`–`l`, `; :`, `' "`, and home-row `Enter`.
  - Row 4: Left `Shift`, `z`–`m`, `, <`, `. >`, `/ ?`, and Right `Shift`.
  - Row 5: `Ctrl`, `Emoji`, `Alt`, `Space` (horizontal swipe switches layout), `AltGr`, and an Inverted-T arrow cluster (`Left` | stacked `Up`/`Down` | `Right`) supporting tap, swipe, and variable-speed joystick cursor navigation (`Up`/`Down` move between lines; `Left`/`Right` move characters).
- **Sub-legends:** Phonetic layouts (Avro Phonetic, Khipro) show Bangla character hints as small top-right sub-legends on letter keys (updating for Shift/Caps Lock). Fixed Bangla layouts show only Bangla keycaps (no English sub-labels).
- **Orientation:** Portrait and landscape both supported; layout scales via `Configuration` changes handled by `configChanges`.

### 3.3 Components

| Component | Material You realization |
|-----------|-------------------------|
| Key | `Material` button/key shape, 48×48dp min touch, ripple on press, state layer for pressed/selected |
| Candidate chip | Filled/tonal chip, `primary` container for selected, text `onPrimaryContainer` |
| Candidate bar | `surfaceContainerHighest`, leading dismiss button, trailing expand chevron |
| Settings | Material 3 `Preference` screens, `ListPreference`, `SwitchPreference`, `SliderPreference` |
| Layout preview | Grid of painted keycaps with Normal and Shift/AltGr tabs |
| Theme picker | Color seed picker + dynamic color toggle + light/dark/system |
| Emoji panel | Grid of emoji chips, search bar, category tabs |

### 3.4 Motion & interaction

- **Ripple:** Material touch ripple on every key and candidate.
- **Press feedback:** Haptic (M1) + visual press state, no delay.
- **Layout switch:** Cross-fade between key grids; globe key animates rotation.
- **Candidate appearance:** Slide-up from candidates bar when composing; dismiss on commit/space.
- **No desktop windowing:** Android IME is a single window (input view + candidates view); no floating top bar, no separate settings window inside the IME.

### 3.5 Accessibility

- **Content descriptions:** Every key and candidate has a content description (Bangla character + label).
- **TalkBack:** Keyboard traversable via D-pad/talkback; `AccessibilityNodeInfo` set for keys.
- **Contrast:** Text/background contrast ≥ 4.5:1 for normal text, 3:1 for large text (Material You guarantees via dynamic color, but verify in dark mode).
- **Font scale:** Respect system font scale; candidate text scales with user settings.

---

## 4. Architecture (Rust core + Android host)

```
ShantiMobile/
├── Cargo.toml                      # Rust workspace root
├── rust-toolchain.toml             # 1.78.0
├── .cargo/config.toml              # cargo-ndk runners + env
├── crates/
│   ├── shanti-keysyms/             # keysym → virtual-key table (single source)
│   ├── shanti-layout/              # layout JSON model (Avro/fixed)
│   ├── shanti-paths/               # Android data-dir discovery (internal files/no-backup/cache)
│   ├── shanti-config/              # INI settings (minimal parser, no external crate)
│   └── shanti-core/                # engine state machine (pure Rust, no android deps)
├── app/                            # Android Gradle module (Kotlin)
│   ├── src/main/
│   │   ├── AndroidManifest.xml     # IME service + BIND_INPUT_METHOD + subtypes + settings activity
│   │   ├── res/xml/method.xml      # IME metadata + subtypes per layout
│   │   ├── res/values/themes.xml   # Material You theme (dynamic color, light/dark)
│   │   ├── res/layout/             # input view, candidates view, settings screens
│   │   ├── assets/layouts/*.json   # bundled layout files (Avro Phonetic, Khipro, fixed 6)
│   │   ├── assets/dictionary.json  # dictionary suggestions
│   │   ├── assets/regex.json       # phonetic regex patterns
│   │   ├── assets/suffix.json      # suffix inflection
│   │   └── assets/kalpurush.ttf    # bundled Bengali font
│   │   ├── java/com/shanti/mobile/
│   │   │   ├── ShantiInputMethodService.kt   # InputMethodService subclass
│   │   │   ├── ShantiSettingsActivity.kt     # settings (ACTION_MAIN)
│   │   │   ├── KeyboardView.kt               # custom key grid View (48dp targets)
│   │   │   ├── CandidatesView.kt             # candidate bar above keyboard
│   │   │   ├── JniBridge.kt                  # JNI calls to Rust engine
│   │   │   └── LayoutManager.kt              # layout switching, asset loading
│   │   └── jniLibs/<abi>/              # cargo-ndk output: libshanti_core.so etc.
│   └── build.gradle.kts
└── docs/                           # architecture, data attribution, porting notes
```

**Boundary rule:** The Rust core (`shanti-core` and dependencies) has **zero** `android.*`/`jni` dependencies. It is unit-testable on the host. The Kotlin host layer owns all Android APIs and talks to Rust through a single JNI seam.

---

## 5. Data attribution

ShantiMobile bundles layout/dictionary data derived from OpenBangla Keyboard and OmicronLab Avro Keyboard:

| File | Source | License |
|------|--------|---------|
| `avrophonetic.json` | OmicronLab Avro Phonetic (~1700+ pattern mappings) | OmicronLab (see `data/Readme.txt`) |
| `khipro.json` | OpenBangla Khipro | OpenBangla / GPL-compatible |
| `Avro_Easy.json`, `Borno.json`, `Munir_Optima.json`, `National_Jatiya.json`, `Probhat.json`, `UniBijoy.json` | OpenBangla / Avro Keyboard | OpenBangla / OmicronLab |
| `dictionary.json`, `regex.json`, `suffix.json` | OpenBangla / riti | OpenBangla / riti contributors |
| `kalpurush.ttf` | Kalpurush Bengali font | SIL OFL / font license (verify) |

All retained engine/data attribution goes to OpenBangla Keyboard and `riti` contributors. ShantiMobile itself is GPL v3+ (matching ShantiKeyboard).

---

## 6. Build & verification commands

| Step | Command | Purpose |
|------|---------|---------|
| Install NDK | `sdkmanager --install "ndk;28.2.13676358"` | One-time toolchain install |
| Add Rust targets | `rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android` | Cross-compilation targets |
| Install cargo-ndk | `cargo install cargo-ndk` | NDK-aware cargo wrapper |
| Host check | `cargo check --all-targets` | Verify Rust crates compile (host) |
| Host test | `cargo test --locked` | Run unit tests (host) |
| Host clippy | `cargo clippy --all-targets -- -D warnings` | Lint (host) |
| Host fmt | `cargo fmt --check` | Format check (host) |
| Build native libs | `cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -o app/src/main/jniLibs build --release` | Cross-compile `.so` into jniLibs |
| Assemble Debug APK | `./gradlew :app:assembleDebug` | Debug APK |
| Assemble Release APK | `./gradlew :app:assembleRelease` | Release APK (shrunk, stripped) |
| Install on device | `adb install app/build/outputs/apk/debug/app-debug.apk` | Install for testing |
| Enable IME | System Settings → Languages & input → On-screen keyboard → ShantiMobile | Activate IME |
| Device test | Open any text field, select ShantiMobile, type Bangla | End-to-end verification |

**Command order:** `lint → typecheck → test` → then `cargo ndk build` → `./gradlew assemble` → `adb install` → device test.

**Definition of done:**
- `cargo fmt --check`, `cargo test --locked`, `cargo clippy --all-targets -- -D warnings` pass for every touched crate.
- Release APK builds for `arm64-v8a`, `armeabi-v7a`, `x86_64`; `.so` files stripped.
- Real-device typing test: Avro phonetic + one fixed layout through a real input method connection; candidates/commit/backspace/layout-switch work.
- APK size measured; release `.so` stripped; unstripped copy retained for `ndk-stack` symbolication.
- User-visible changes update `CHANGELOG.md` and relevant docs in the same commit; gaps recorded in a single status register.
- No Linux/IBus/Flatpak/GTK contracts reintroduced; no emojis in code/docs unless asked; no build output/credentials committed.

---

## 7. Open questions (resolve before full implementation)

1. UI toolkit: **Resolved** — keep custom Android `View` (`KeyboardView` / `CandidatesView`) for the keyboard surface to match the existing working APK and avoid Compose migration overhead.
2. Whether to vendor `riti` as a git submodule, path dependency, or copy source (desktop uses submodule `src/engine/riti`).
3. Exact `minSdk`/`targetSdk` and NDK version to pin (recommend minSdk 24, targetSdk 36, NDK r28 LTS).
4. CI location and whether instrumented (device/emulator) tests are required vs host unit tests only.
5. Release/signing keystore and distribution channel (GitHub Releases APKs, F-Droid, Play Store).
