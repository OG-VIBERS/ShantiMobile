# ShantiMobile Changelog

## [Unreleased]

### Added
- 15.50u PC-staggered 5-row keyboard layout (`1`–`=` + `⌫` on Row 1, `` ` ~ `` at `0.58f` + `q`–`]` + `\` on Row 2, `Caps` `1.00f` + `a`–`'` + `Enter` `1.85f` on Row 3, Left/Right `Shift` `1.35f`/`2.65f` on Row 4, and `1.15f` letter keys)
- Soft blurred key drop shadows (`ShadowLayer` under resting keys) with `1.5dp` physical press depression in `KeyboardView`
- Key press sound (`key_sound` preference via `AudioManager.playSoundEffect`) and hold-to-repeat (`key_repeat_enabled`, `key_repeat_delay`, `key_repeat_interval`) for Backspace, Enter (`onEnterRepeat`), and Inverted-T arrows with smooth handoff to the 8-way pressure joystick
- Pure-Rust `shanti-core` modules for `dictionary` (grouped/flat dictionary JSON parsing and deduplication), `grapheme` (UAX #29 extended grapheme cluster code-point counting via `unicode-segmentation`), `joystick` (8-way cursor joystick geometry, speed curves, and pressure scaling), and `clipboard` (deduped, pin-preserving, capped `ClipboardHistory`)
- UniFFI exports in `shanti-uniffi` for the ported modules (`parse_dictionary_json`, `last_cluster_code_points`, `evaluate_joystick_drag`, `joystick_tap_zone`, `clamped_puck_offset`, `ShantiClipboard`) plus `ShantiEngine.load_dictionary_json` and `ShantiEngine.load_arabic_dictionary_json`
- `EnabledLayouts` and Manage Layouts dialog in Settings (Bangla, English, Arabic; defaults to Avro Phonetic, Probhat, and English QWERTY with min-1-enabled guardrail); Spacebar swipe cycling filters to enabled layouts only
- Arabic Phonetic (`kyo`) 5-row keyboard layout (`DefaultLayouts.phoneticKyo()`) with normal/Shift Arabic sub-legends, `Arabic_Standard` fixed layout wiring, `arabic_dictionary.json` loading via `JniBridge.setArabicDictionary`, and custom Arabic/Kyo `.json` support in Settings layout installer (`T25`)
- `LayoutCredits` attribution registry for all 10 bundled layouts, dictionaries, and `kalpurush.ttf`; active layout credits footer in `LayoutPreviewDialog` (`T24`); scrollable About, Credits, Licenses, and Offline Privacy dialog in `ShantiSettingsActivity`
- `EnabledLayoutsTest` and `LayoutCreditsTest` unit tests, plus `phoneticKyo()` coverage in `KeyboardLayoutTest`
- 8-way pressure-sensitive cursor joystick (`JoystickNav` / `JoystickConfig` with diagonal toggle, pressure sensitivity, deadzone, and speed curve settings)
- `HardwareKeyboardController` for physical keyboards (`Ctrl+Space`/`Meta+Space` layout switching, `Shift+Space`/`Shift+Enter` newline, `Ctrl+Alt+L` soft keyboard toggle, candidate navigation, numpad Bangla digits, fixed/phonetic dispatch, and auto-hiding touch keys unless toggled or enabled in settings)
- `Shift+Space` and `Shift+Enter` newline insertion across touch and physical keyboards
- Inline Settings button in the suggestion bar launching `ShantiSettingsActivity`
- Gboard-style Unicode 16 `EmojiCatalog` and `EmojiPanelView` with category tabs and search
- On-device Whisper voice sheet (`WhisperVoiceSheetView`), audio capture (`WhisperAudioRecorder`), and model storage manager (`WhisperModelManager` / `WhisperConfig`), with `HardwareKeyboardControllerTest`, `EmojiCatalogTest`, and `WhisperModelManagerTest` unit tests
- Row 5 single-`AltGr` key and `Tab` width `0.95f` tweak in `KeyboardLayout`
- Inline Clipboard and Mic buttons in the single top suggestion bar (no separate control topbar above candidates)
- Built-in Material You `EmojiPanelView` (Smileys, Bangla, Gestures, Objects) toggled from the Row 5 Emoji key
- Built-in `ClipboardPanelView` + `ClipboardHistory` (deduped, pinned-preserving, capped at 20) synced with `ClipboardManager`
- Material 3 Dark theme (`values-night/colors.xml`), dynamic wallpaper color wrapping in `ShantiInputMethodService`, compact content-measured `CandidatesView`, and bottom gesture-bar clearance
- `ClipboardHistoryTest` unit tests
- 5-row laptop QWERTY layout across phonetic, fixed, and English layouts: number/punctuation row with top-right Backspace, Tab, Caps Lock (with active indicator dot), home-row Enter, Left/Right Shift, Ctrl, Emoji slot, Alt, Spacebar, AltGr, and Inverted-T arrow cluster
- Bangla phonetic sub-character hints on Avro Phonetic and Khipro letter keys (normal and Shift layers); fixed layouts omit English sub-labels
- Inverted-T arrow cluster with tap, swipe, and variable-speed joystick cursor navigation (`DPAD_LEFT/RIGHT/UP/DOWN`; up/down move lines, left/right move characters)
- Spacebar horizontal swipe cycles layouts (falling back to direct layout switching when only one Android subtype is enabled)
- Working laptop `Ctrl+C`, `Ctrl+V`, `Ctrl+X`, `Ctrl+A`, `Ctrl+Z`, and `Tab` actions in `ShantiInputMethodService`
- JVM unit tests in `JoystickNavTest` and `KeyboardLayoutTest`, plus expanded `AndroidKeyNamesTest` and `KeyDispatchTest`
- Top candidate row inside the IME input view (above the keys), with inline composing via `setComposingText`; Space/Enter/Backspace commit or delete in Kotlin after the engine result
- Globe key in the bottom row cycles the enabled subtypes (`supportsSwitchingToNextInputMethod`)
- Layout selector, read-only keycap preview (Normal/AltGr + Shift), and fixed-layout install through the system file picker in settings
- Fixed layouts render their real Normal/Shift/AltGr keycaps; the English subtype uses a built-in Latin QWERTY without overwriting the Bangla layout choice
- JVM unit tests for key outputs, Android key names, grapheme deletion, subtype mapping, and layout ids
- Material You theming (`Theme.Material3.Dynamic`) with dynamic color from wallpaper, light/dark/system toggle
- 8 bundled layouts: Avro Phonetic, Khipro, Avro Easy, Borno, Munir Optima, National (Jatiya), Probhat, UniBijoy
- Candidate bar with tap-to-commit, horizontal/vertical orientation, English suggestions toggle
- AutoCorrect entry management (add/edit/clear)
- Fixed-layout options: auto vowel form, auto chandra position, old reph, traditional kar joining, kar order, number pad
- Smart quotation marks toggle
- Unicode/ANSI (legacy Bijoy) encoding toggle
- Haptic feedback on keypress
- One-handed mode (left/right/none)
- Gesture typing (swipe detection)
- Resizable key height (40–56dp)
- English QWERTY subtype for mixed input
- Input-type-aware views (password hiding, numeric pad)
- Fullscreen mode in landscape; ≤50% screen in portrait
- App-level Settings activity (ACTION_MAIN launcher icon)
- About screen with version and data integrity check
- Material You settings preference screen with live sync to Rust engine
- LayoutManager for asset loading and layout switching
- JNI bridge (shanti-jni) with all engine exports: init, key_down, composing, candidates, switch_layout, get/set/save settings, release
- Rust workspace: shanti-keysyms, shanti-layout, shanti-paths, shanti-config, shanti-core, shanti-jni

### Changed
- Unified suggestion bar settings: renamed "Show candidate window" / "Candidate orientation" to "Show suggestion bar" / "Suggestion layout" (keeping `show_candidate_window` / `candidate_orientation` keys) and removed redundant `show_preview_window` / `enter_closes_preview_window` toggles from `settings_prefs.xml`
- Migrated the Android FFI bridge from manual `shanti-jni` (`native*` exports + JSON marshaling) to Mozilla UniFFI (`crates/shanti-uniffi` + JNA 5.14.0), generating typed Kotlin bindings (`com.shanti.mobile.uniffi.ShantiEngine`, including `setArabicDictionary`) and packaging a single `libshanti_uniffi.so` per ABI
- JNI key contract now returns `{"code":0..3,"text":"…"}` so commit text reaches Kotlin in the same call; `native_clear_composing` resets composing, candidates, and the phonetic raw buffer
- Candidate taps and field changes reset engine composing through `Engine::reset_composing`
- Subtype changes (globe key) finish any live preedit before switching layouts; field changes clear the candidate row
- themes.xml: migrated from `Theme.MaterialComponents` with hardcoded colors to `Theme.Material3.Dynamic` with Material You color tokens
- ShantiSettingsActivity.kt: migrated from `AppCompatActivity` to `ComponentActivity`; added SharedPreferences change listeners that sync all settings to the Rust engine via JniBridge on every change
- KeyboardView.kt: removed `obtainStyledAttributes` for theme colors (now uses Material You color tokens from themes.xml); replaced `sumOf { it.width }` with explicit loops for Float compatibility
- ShantiInputMethodService.kt: added `text: String` type to candidate listener lambda; removed invalid `onCurrentInputConnectionChanged` override; added `setInputConnection` call in `onStartInputView`
- CandidatesView.kt: marked `OnCandidateSelectedListener` as `fun interface` for SAM conversion

### Fixed
- Implemented fixed-layout Bangla transforms (`T17`–`T21`: hasanta+kar and standalone kar to independent vowel, `ে+া`/`ে+ৗ` composition, auto chandra position, old reph, traditional kar joining with ZWNJ, and old kar order across conjuncts) in `shanti-core` (`FixedEngine`), exported `push_fixed_text` via `shanti-uniffi`, wired fixed Bangla key input in `ShantiInputMethodService`, and defaulted `auto_vowel_form` and `auto_chandra_position` to `true`
- Remember the last active layout (`en_qwerty`, Bangla, and Arabic layouts) across new text fields and keyboard reopens via `ActiveLayoutResolver` and `active_layout` preference persistence
- Renamed the "previous window" / `prev_window` typo to "preview window" (`show_preview_window`, `enter_closes_preview_window`) across `settings_prefs.xml`, `shanti-config`, and `SPEC.md`
- Phonetic transliteration now uses the desktop `okkhor` Avro/Khipro rule engine over a raw Latin word buffer, fixing multi-character mappings (e.g. `ni` → `নি`, `kotha` → `কথা`) and backspace over kars/conjuncts
- Phonetic keys now send Latin characters (not Android keycodes) to the engine, so `a`/`q`/`z` type as expected
- Fixed layouts keep Space, Enter, and Delete working instead of treating all unmapped keys as dead
- `ClearCompose` clears the composing region instead of committing the last preedit character
- Khipro subtype switches correctly; phonetic rule files are no longer fed to the fixed-layout parser
- The Rust engine now lives for the process, matching the `LayoutManager` singleton, so layouts and the dictionary survive IME service re-creation
- Number and symbol pages now commit their keycaps instead of routing Android keycodes through the phonetic engine
- Input view now measures to the key grid instead of filling the screen, so the focused app resizes and the composer stays visible
- Bottom navigation-bar inset is reserved, keeping the last key row above the gesture bar
- Pressed-key colors no longer leak into the remaining keys
- Gradle APK build: resolved Kotlin compilation errors in KeyboardView.kt, ShantiInputMethodService.kt, CandidatesView.kt
- Release APK build now succeeds for all ABIs (arm64-v8a, armeabi-v7a, x86_64)

### Code audit (this release)
- Removed dead code: JniBridge swipe* no-ops, getComposingLength, deleteSurroundingText, setComposingText; KeyboardLayout row() no-op; ShantiSettingsActivity unused companion saveSetting/getSetting; shanti-core dead paths field
- Removed unused VIBRATE permission
- Fixed ShantiSettingsActivity to init JniBridge engine so settings changes propagate to Rust engine
- CandidatesView: added 48dp min touch target hit-area expansion, pressed-state visual feedback, ACTION_DOWN/MOVE/UP/CANCEL handling
- KeyboardView/CandidatesView: load colors from Material3 theme attributes instead of hardcoded values
- KeyboardLayout: added contentDescription field to Key for TalkBack accessibility
- themes.xml: Material3 DayNight.NoActionBar base theme with attribute-driven color loading
