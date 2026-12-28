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
| T11 | Suggestion bar — dictionary suggestions | Settings → Phonetic → Show suggestion bar | Suggestion bar inside the IME input view, above the keys | Yes |
| T12 | Suggestion bar — horizontal/vertical layout | Settings → Phonetic → Suggestion layout | Horizontal strip (default) or a scrollable vertical list | Yes |
| T13 | Suggestion bar — English suggestions | Settings → Phonetic → Include English | Toggle in settings, mixed Bangla/English strip | No (tracked follow-up) |
| T14 | Suggestion bar — clickable suggestions | Click candidate to commit | Tap suggestion chip → commit, resets the raw buffer | Yes |
| T15 | Autocorrect entries | Settings → Phonetic → Manage AutoCorrect | Settings screen: add/edit/clear entries, live preview | No (tracked follow-up) |
| T16 | Smart quotation marks | Settings → General → Smart quoting | Toggle, auto-convert straight → typographic quotes | Yes |
| T17 | Auto vowel form | Settings → Fixed → Auto vowel form | Toggle, applied by fixed-layout engine | Yes |
| T18 | Auto chandra position | Settings → Fixed → Auto chandra position | Toggle, applied by fixed-layout engine | Yes |
| T19 | Old reph | Settings → Fixed → Old reph | Toggle, applied by fixed-layout engine | Yes |
| T20 | Traditional kar joining | Settings → Fixed → Traditional kar joining | Toggle, applied by fixed-layout engine | Yes |
| T21 | Modern or old kar order | Settings → Fixed → Kar order | Toggle, applied by fixed-layout engine | Yes |
| T22 | Number pad support | Settings → Fixed → Number pad | Numeric row/panel toggle | Yes |
| T23 | Preview-window suggestions | Desktop preview-window toggles | Unified into the Suggestion bar (`Show suggestion bar` / `Suggestion layout`); redundant desktop toggles removed | Yes |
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
> follow-up. For physical/hardware keyboard mode, minimal docked bar UI, and full
> `T1`–`T28` desktop parity on external keyboards, see
> [Section 2.5](#25-physical--hardware-keyboard-mode-desktop-parity-on-android).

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
| M8 | Voice typing | On-device Whisper GGML speech-to-text (Bangla/English/Auto) with System Voice IME fallback | `AudioRecord` + `whisper.cpp` JNI / `whisper-rs` (Cargo feature), `SpeechRecognizer` fallback, `RECORD_AUDIO` |
| M9 | Text-editing / cursor navigation | Inverted-T arrow cluster on Row 5 (tap, swipe, variable-speed joystick; up/down move lines) plus `Ctrl+C`/`V`/`X`/`Z`/`A` shortcuts | `KeyboardView` Inverted-T cluster + `DPAD_*` / `performContextMenuAction` |
| M10 | Spacebar swipe layout switching | Horizontal swipe on Spacebar cycles enabled layouts; Row 5 slot holds Emoji button | `Space` swipe gesture → `switchToNextInputMethod()` / layout cycle |
| M11 | Input-type-aware views | Password hides text, number shows numeric pad | `EditorInfo.inputType` checks in `onStartInputView` |
| M12 | Fullscreen / landscape handling | Adapt to orientation, don't exceed 50% screen non-fullscreen | `onEvaluateFullscreenMode()`, `onEvaluateInputViewShown()` |
| M13 | App-level settings activity | Launcher icon + settings page | `ACTION_MAIN` activity, `android:settingsActivity` |

### 2.1 On-Device Whisper Voice Recognition (M8)

- **Inference & audio capture:** Run quantized GGML/Whisper models completely on-device (`whisper.cpp` via JNI or `whisper-rs` gated behind a Cargo feature flag) fed by `AudioRecord` capturing 16 kHz mono 32-bit float PCM, with Android's System Voice IME (`SpeechRecognizer`) available as an optional fallback in settings.
- **Model storage & variants:** Never bundle Whisper weights in the APK. ShantiMobile requests zero network (`INTERNET`) permission and zero storage permissions; optional `.bin` GGML models (`Tiny ~40MB`, `Base ~60MB`, `Small ~190MB`) are downloaded via external browser links and imported locally via Android's Storage Access Framework (`OpenDocument`) into `no_backup_dir/whisper/`. Quantized `Small` (Q5) is recommended for Bangla recognition accuracy.
- **Permission & Voice Sheet UI:** Request `RECORD_AUDIO` at runtime on first mic tap (redirecting cleanly if denied). The in-IME Voice Sheet provides a language pill cycling `Bangla (bn)` / `English (en)` / `Auto`, active model badge, animated waveform, explicit states (`Tap mic to speak`, `Listening...`, `Transcribing with Whisper...`), live transcript preview, `Record`/`Stop`, `Cancel`/`Insert` into the active `InputConnection`, and a `Models` shortcut to Settings.
- **Offline privacy guarantee:** Audio capture, inference, and model storage execute 100% locally on the device; no audio buffers or transcripts are sent to external servers when Whisper is active.

### 2.2 Arabic Language Support (Arabic Phonetic (Kyo), Arabic Standard & Dictionary)

- **Bundled layouts (shipped by default, disabled by default):** Ship `assets/layouts/kyo.json` (**Arabic Phonetic (Kyo)**, credited to **Abdullah Al Mahmud**, https://www.facebook.com/almahmud1234) and `assets/layouts/Arabic_Standard.json` (PC Arabic 101 fixed layout) inside the APK, disabled by default until explicitly enabled in **Settings -> Arabic**.
- **IME subtypes & Spacebar swipe cycling:** Register IME subtypes `ar_kyo` and `ar_standard`. Spacebar swipe layout cycling (`M10`) and hardware `Ctrl+Space` layout switching include `ar_kyo` and/or `ar_standard` only when their respective Settings toggles are enabled.
- **Arabic dictionary & RTL suggestions:** Bundle `assets/arabic_dictionary.json` to power right-to-left (RTL) suggestions in the suggestion bar for both `ar_kyo` and `ar_standard` (controlled by the **Arabic dictionary suggestions** toggle).
- **Keycap & sub-legend rules:** **Arabic Phonetic (Kyo)** renders QWERTY keys with Arabic phonetic sub-legends (`Normal` and `Shift` layers); Arabic Standard renders authentic Arabic 101 keycaps (`ض`–`ظ`, Arabic-Indic digits `١`–`٠`, and `Shift` diacritics/hamzas) with **no English sub-labels**.
- **Custom Kyo / Arabic layout install (`T25` extension):** Extend the `.json` layout installer in Settings to allow importing or updating custom **Arabic Phonetic (Kyo)** or Arabic fixed `.json` layouts into internal storage (`filesDir/shanti-keyboard/layouts/`).

---

## 2.5 Physical / Hardware Keyboard Mode (Desktop Parity on Android)

External USB, Bluetooth, and folio keyboards must deliver full ShantiDesktop (`T1`–`T28`) typing parity inside Android's `InputMethodService` while keeping the screen uncluttered.

### 2.5.1 Detection & Lifecycle

- **Hardware keyboard detection:** Inspect `Configuration.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO` and `Configuration.keyboard == Configuration.KEYBOARD_QWERTY` inside `onEvaluateInputViewShown()` and `onConfigurationChanged()`.
- **Hot-plug & detach mid-session:** When a physical keyboard is connected or disconnected during active typing, safely finish any live composing text (`finishComposingText()`, committing the active preedit without losing characters), re-evaluate `updateInputViewShown()`, and transition cleanly between the 5-row virtual `KeyboardView` and the minimal docked hardware bar.
- **On-screen keys override:** Provide a settings toggle — **Show on-screen keys when physical keyboard is connected** (default `false`) — honoring Android's `SHOW_IME_WITH_HARD_KEYBOARD` system preference when users explicitly want the touch key grid visible alongside hardware input.

### 2.5.2 What to Show on Screen (Minimal Docked Bar)

When a physical keyboard is active and the on-screen keys toggle is `false`, hide the 5-row virtual `KeyboardView` and render a compact `40dp` Material You docked bottom bar (`surfaceContainerHigh`):

| Slot | Component | Behavior |
|------|-----------|----------|
| Leading | Active layout badge pill | Displays active layout (`Avro`, `Khipro`, `Probhat`, `EN`, etc.); tap cycles or opens layout picker |
| Center | Numbered candidate chips (`1`–`9`) | Horizontal strip or expandable vertical list per `T12`; active selection highlighted with `primaryContainer` |
| Trailing | Inline action icons | Material Symbols for Layout Preview overlay (`T24`), Clipboard (`M7`), Mic (`M8`), and Settings (`M13`) |

- **Idle visibility mode:** User setting to either **auto-hide when idle** (hidden when not composing, appearing automatically on preedit) or **always show** the compact `40dp` layout status pill at the bottom of the screen.

### 2.5.3 Full Desktop Feature Parity on Physical Keys (`T1`–`T28`)

| Scope | Hardware key handling & parity behavior |
|-------|-----------------------------------------|
| Phonetic (`T1` Avro, `T2` Khipro) | Intercept hardware `onKeyDown`/`onKeyUp`, feed `Shift`/`CapsLock`-aware Latin characters into `shanti-core` `okkhor`, render inline preedit via `setComposingText` + numbered candidates (`1`–`9`), support Latin-level `Backspace`, `Space`/`Enter` commit, and `Esc` cancel |
| Fixed layouts (`T3`–`T8`, `T25` custom `.json`) | Map hardware `keyCode` + `Shift` + Right Alt (`AltGr`, `META_ALT_RIGHT_ON`) via `AndroidKeyNames` → `layoutOutput`; apply all fixed-layout transforms (`T17` auto vowel form, `T18` auto chandra position, `T19` old reph, `T20` traditional kar joining, `T21` modern/old kar order, `T23` suggestion bar) |
| Number pad (`T22`) | Hardware `KEYCODE_NUMPAD_0`–`KEYCODE_NUMPAD_9` output Bangla digits (`০`–`৯`) when enabled on Bangla layouts, and ASCII digits (`0`–`9`) on English |
| Text processing & encoding (`T9`, `T10`, `T13`, `T15`, `T16`) | Smart quoting (`T16`), AutoCorrect (`T15`), English suggestions (`T13`), and Unicode/ANSI encoding (`T9`/`T10`) apply identically to hardware keystrokes |
| On-demand Layout Viewer (`T24`) | Hotkey (`Ctrl+Alt+L`) or the docked bar Layout Preview icon toggles a read-only painted keycap overlay with `Normal`, `Shift`, and `AltGr` layers for reference while typing |

### 2.5.4 Hardware Shortcuts, Candidate Navigation & Pass-Through

| Category | Key / Shortcut | Behavior |
|----------|----------------|----------|
| Layout switching | `Ctrl+Space`, `Meta+Space`, `KEYCODE_LANGUAGE_SWITCH` | Finish/commit live preedit before switching layouts and flash a brief layout indicator (`Shift+Space` and `Shift+Enter` are reserved for newline insertion) |
| Newline insertion | `Shift+Space`, `Shift+Enter` | Commit any live composing text and insert a literal newline (`\n`) in chat/action fields instead of triggering the field's send/editor action |
| Candidate next / prev | `Tab` / `Down` / `Right` (next), `Shift+Tab` / `Up` / `Left` (previous) | Cycle candidate highlight (`primaryContainer`) while composing |
| Candidate commit / cancel | `1`–`9` (or `Alt+1`–`9`), `Enter`, `Space`, `Esc` | `1`–`9` / `Alt+1`–`9` directly commit indexed candidate; `Enter` commits without inserting a newline (`T23`); `Space` commits + inserts space; `Esc` clears composing |
| Host-app shortcut pass-through | `Ctrl+C`/`V`/`X`/`Z`/`Y`/`A`/`F`/`S`, `Alt+Tab`, `Meta+*`, `F1`–`F12`, media keys | Finish any live composing word and pass the key event unmodified to the host app |

- **Matched `onKeyDown` / `onKeyUp`:** Track every key code intercepted in `onKeyDown` and always consume its matching `onKeyUp` so host apps never receive orphaned key-up events.
- **Password & masked fields (`M11`):** Automatically bypass the Bangla engine and suppress candidate display when `EditorInfo.inputType` indicates a password field, passing raw hardware Latin key events directly to the host app.

---

## 3. Material You UI/UX guidelines (replacing Adwaita/GTK4)

ShantiMobile uses **Material 3 (Material You)** instead of the desktop's GTK4/libadwaita. The Android design system governs all visual and interaction decisions.

### 3.1 Color & theming

- **Dynamic color:** Enable `enableDynamicColor()` in the app theme so key colors derive from the user's wallpaper.
- **Light/dark:** Follow system theme (`isLightTheme` from `MaterialTheme`), with an explicit toggle (system / light / dark) in settings.
- **Primary/secondary/tertiary:** Derived from dynamic color or user-selected theme; keys use `surface`/`surfaceContainer` for background, `onSurface` for labels.
- **Suggestion bar:** `surfaceContainerHighest` container, suggestions on `onSurface` chips with `primary` tint for the selected suggestion.
- **No Adwaita-specific patterns:** no header bars, no stacked sidebars, no GTK symbolic icons; all icons are Material Symbols.

### 3.2 Touch targets & layout

- **Minimum touch target:** 48×48dp for every key and candidate chip (Material Design accessibility requirement).
- **Key gaps:** `horizontalGap`/`verticalGap` add dead zones between keys that still count toward touch area; visual key size can be smaller than touch area.
- **Keyboard height:** Occupies ≤ 50% of screen in non-fullscreen mode; fullscreen allowed in landscape per `onEvaluateFullscreenMode()`.
- **Suggestion bar:** Fixed-height surface at the top of the keyboard (no separate control topbar above it); horizontally scrolling suggestion chips, leading dismiss (X), trailing inline Clipboard/Mic icons (Phase 2) and expand chevron.
- **Physical keyboard mode:** Hides the 5-row virtual key grid (unless overridden) and docks a compact `40dp` Material You bar (`surfaceContainerHigh`) with layout pill, numbered candidates, and inline utility icons (see [Section 2.5](#25-physical--hardware-keyboard-mode-desktop-parity-on-android)).
- **Laptop QWERTY layout (15.50u PC-staggered 5-row grid):**
  - Row 1 (`15.50u`): `1 !`–`0 )`, `- _`, `= +` (`1.16u` each), and top-right `Backspace` (`1.58u`).
  - Row 2 (`15.50u`): `` ` ~ `` (`0.58u`, `Tab` dropped from the soft grid), `q`–`p` and `[ {`, `] }` (uniform `1.15u`), `\ |` (`1.12u`).
  - Row 3 (`15.50u`): `Caps Lock` (`1.00u`, with active indicator dot), `a`–`l`, `; :`, `' "` (`1.15u` each), and home-row `Enter` (`1.85u`).
  - Row 4 (`15.50u`): Left `Shift` (`1.35u`), `z`–`m`, `, <`, `. >`, `/ ?` (`1.15u` each), and Right `Shift` (`2.65u`).
  - Row 5: `Ctrl`, `Emoji`, `Space` (horizontal swipe switches layout), `AltGr`, and an Inverted-T arrow cluster (`Left` | stacked `Up`/`Down` | `Right`) supporting tap, hold-to-repeat, swipe, and variable-speed 8-way pressure joystick cursor navigation (`Up`/`Down` move between lines; `Left`/`Right` move characters).
  - **Newline in chat/action fields:** `Shift+Space` and `Shift+Enter` commit any live composing text and insert a literal newline (`\n`) instead of triggering the field's send/editor action, preventing accidental sends.
- **Key elevation & depth:** Soft blurred drop shadows (`ShadowLayer`) under resting keys and `1.5dp` downward press depression on active keys and Inverted-T arrows.
- **Key sound & hold-to-repeat:** Optional key press sound (`key_sound` preference via `AudioManager.playSoundEffect`) and configurable hold-to-repeat (`key_repeat_enabled`, `key_repeat_delay`, `key_repeat_interval`) for `Backspace`, `Enter` (`onEnterRepeat`), and Inverted-T arrows with smooth handoff to the 8-way pressure joystick on drag.
- **Sub-legends:** Phonetic layouts (Avro Phonetic, Khipro) show Bangla character hints as small top-right sub-legends on letter keys (updating for Shift/Caps Lock). Fixed Bangla layouts show only Bangla keycaps (no English sub-labels).
- **Orientation:** Portrait and landscape both supported; layout scales via `Configuration` changes handled by `configChanges`.

### 3.3 Components

| Component | Material You realization |
|-----------|-------------------------|
| Key | `Material` button/key shape, 48×48dp min touch, ripple on press, state layer for pressed/selected |
| Suggestion chip | Filled/tonal chip, `primary` container for selected, text `onPrimaryContainer` |
| Suggestion bar | `surfaceContainerHighest`, leading dismiss button, trailing expand chevron |
| Hardware docked bar | `40dp` `surfaceContainerHigh` strip with layout pill, numbered candidates (`1`–`9`, `primaryContainer`), and inline icons (see Section 2.5) |
| Settings | Material 3 `Preference` screens, `ListPreference`, `SwitchPreference`, `SliderPreference` |
| Layout preview | Grid of painted keycaps with Normal and Shift/AltGr tabs |
| Theme picker | Color seed picker + dynamic color toggle + light/dark/system |
| Emoji panel | Grid of emoji chips, search bar, category tabs |

### 3.4 Motion & interaction

- **Ripple:** Material touch ripple on every key and candidate.
- **Press feedback:** Haptic (`M2`), optional key press sound (`key_sound`), and `1.5dp` visual press depression without shadow, no delay.
- **Layout switch:** Cross-fade between key grids; globe key animates rotation.
- **Suggestion appearance:** Slide-up in the suggestion bar when composing; dismiss on commit/space.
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
│   │   │   ├── CandidatesView.kt             # suggestion bar above keyboard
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
| `kyo.json` | Abdullah Al Mahmud (https://www.facebook.com/almahmud1234) | GPL-3.0-or-later |
| `Arabic_Standard.json`, `arabic_dictionary.json` | PC Arabic 101 Standard / ShantiMobile | GPL-3.0-or-later |
| `dictionary.json`, `regex.json`, `suffix.json` | OpenBangla / riti | OpenBangla / riti contributors |
| `kalpurush.ttf` | Kalpurush Bengali font | SIL OFL / font license (verify) |
| `whisper.cpp` (on-device STT) | Georgi Gerganov and whisper.cpp contributors | MIT (GPL-3.0-or-later compatible) |

All retained engine/data attribution goes to OpenBangla Keyboard and `riti` contributors. ShantiMobile itself is licensed under **GPL-3.0-or-later** (matching ShantiKeyboard / OpenBangla-Keyboard-Shanti / `riti` / `okkhor`).

Upstream repositories:
- ShantiMobile: https://github.com/OG-VIBERS/ShantiMobile
- ShantiKeyboard (Linux): https://github.com/OG-VIBERS/ShantiKeyboard
- OpenBangla Keyboard: https://github.com/OpenBangla/OpenBangla-Keyboard
- riti: https://github.com/OpenBangla/riti
- okkhor: https://github.com/OpenBangla/okkhor
- Avro Keyboard: https://www.omicronlab.com/avro-keyboard.html
- whisper.cpp: https://github.com/ggml-org/whisper.cpp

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
