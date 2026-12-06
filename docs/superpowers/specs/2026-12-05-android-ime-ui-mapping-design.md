# ShantiMobile — Android IME UI Mapping Design

**Date:** 2026-12-05
**Status:** Proposed (awaiting approval)
**Scope:** Unit A of the Android UI mapping work. Desktop suggestion-engine
parity (Unit B) and advanced fixed-layout transforms are tracked follow-ups.

## 1. Intent and why

ShantiMobile is a straight port of the desktop Shanti engine, but several
desktop UI affordances do not map one-to-one onto Android IME conventions.
This design fixes the mapping so the app feels like a normal Android keyboard
while keeping the desktop engine as the source of truth.

Three user decisions drive the design:

1. Desktop suggestion candidates become the **top row of the Android keyboard**
   (the standard IME suggestion strip), not a floating desktop window.
2. The desktop **layout viewer** is only needed inside the app's settings as the
   layout selector/preview. There is no layout viewer in the typing view.
3. Desktop **"Install a layout"** moves into the keyboard's settings on Android.

## 2. Goals

- Show live phonetic composing text inline in the editor and suggestions in a
  top suggestion row that is part of the keyboard.
- Make layout selection real: the selected layout is loaded, rendered, and used
  for typing; a settings screen lists and previews layouts.
- Install a layout from a file on the device, persist it, and make it selectable.
- Respect the existing candidate settings: show/hide and orientation.
- Keep the Rust core platform-free; keep all Android APIs in Kotlin.

## 3. Non-goals (for this unit)

- Full desktop suggestion parity (dictionary phonetic matching, `suffix.json`
  inflection, English suggestions, autocorrect, smart quotes, emoji). This is
  Unit B. The `include_english` toggle stays in settings and takes effect when
  Unit B lands.
- Advanced fixed-layout transforms (auto vowel form, auto chandra position, old
  reph, traditional kar joining, kar order, number-pad remapping). Fixed layouts
  in this unit emit the layout's mapped character directly.
- Theme light/dark switching, ANSI output, emoji/clipboard/voice panels.
- Changing Android IME subtype metadata.

## 4. Anti-goals

- A second floating window for candidates.
- A layout viewer reachable from the typing view.
- Committing text twice (inline composing + commit both applied).
- Duplicating the Avro rule table in Kotlin.

## 5. Approaches considered

### Candidate row placement

- **A. Keep a separate candidates window** (`onCreateCandidatesView`). Least
  code, but it is not the keyboard's top row, has sizing/positioning quirks, and
  does not match the user decision.
- **B. Integrate the strip as the first row of the input view** (chosen).
  `onCreateInputView` returns a vertical `LinearLayout` containing
  `CandidatesView` then `KeyboardView`. Literally the keyboard's top row, full
  control over height, standard for modern IMEs.

### Suggestions content

- **A. Current engine candidates only** (chosen for this unit): Bangla
  dictionary prefix matches plus inline composing. Small, visible, correct.
- **B. Port the desktop suggestion pipeline now**: large, touches Rust data and
  candidate ranking; deferred to Unit B.

### Layout selection model

- **A. Settings-selected layout only.** Simple, but ignores Android's globe/subtype
  switching.
- **B. Settings default + subtype-aware override** (chosen). Settings selects the
  layout; when the IME starts it also honors the current subtype when it maps to
  a known layout, then updates the stored selection. Both paths work.

### Install flow

- **A. Custom file browser.** More code, worse security and UX.
- **B. Storage Access Framework** (`ACTION_OPEN_DOCUMENT`) (chosen). No storage
  permission, system picker, returns a URI we read once.

## 6. Design

### 6.1 Input view composition

`ShantiInputMethodService.onCreateInputView()` returns:

```
LinearLayout (vertical)
├── CandidatesView   (wrap_content; the top suggestion row)
└── KeyboardView     (0dp height, weight 1)
```

`onCreateCandidatesView()` returns `null`; the service no longer calls
`setCandidatesViewShown()`.

`CandidatesView` gains:

- `setOrientation(horizontal|vertical)`.
  - horizontal (default): one horizontally scrollable strip.
  - vertical: stacked chips, capped at 3 visible rows, vertically scrollable.
- `setVisibleFromPrefs(show: Boolean)`; when hidden, the view is `GONE` but
  inline composing still works.
- It keeps its current 48dp touch targets, theme colors, and accessibility.

The suggestion row shows `engine.candidates`. Inline composing is shown by the
editor, not the strip.

### 6.2 Inline composing and the key-result contract

The current JNI seam loses the committed text: `native_key_down` returns only a
result code, `Commit(String)`'s payload is discarded, and the engine clears
composing before Kotlin could read it. The seam must carry the text.

`native_key_down(key_type, char_code)` becomes **`-> String`**, returning JSON
`{"code": 0..3, "text": "<payload>"}`. Kotlin parses it into:

```kotlin
data class KeyResult(val code: Int, val text: String)
```

`JniBridge` gains:

- `setComposingText(text)` → `InputConnection.setComposingText(text, 1)`.
- `finishComposing()` → `InputConnection.finishComposingText()`.
- `deleteBackward()` — grapheme-aware (§6.2.1).
- `performEditorActionOrNewline()` (§6.2.1).

`ShantiInputMethodService.handleKeyResult(result)` becomes:

| Result | Action |
|--------|--------|
| `Compose(text)` | `setComposingText(text)`; refresh candidates |
| `Commit(text)` | `commitText(text)` once; refresh/hide candidates. The engine has already cleared its composing state. |
| `ClearCompose` | `setComposingText("")` then `finishComposing()`; hide candidates. Finishing alone would commit the last preedit character. |
| `None` | no-op |

Key results already carry the converted Bangla text from the Rust engine, so no
conversion happens in Kotlin.

#### 6.2.1 Editing keys owned by Kotlin

The engine handles keys only while a word is composing. Once a word is
committed (or the layout emits fixed output directly), Kotlin must still produce
normal editing behavior. `onKeyTap` dispatch:

- **Backspace while composing** → engine `backspace`, result applied as above.
- **Backspace with no composing** → delete one grapheme cluster: read
  `getTextBeforeCursor(64, 0)`, use `BreakIterator.getCharacterInstance()` to
  find the last cluster boundary, then
  `deleteSurroundingTextInCodePoints(count, 0)`. This removes a whole Bangla
  conjunct/kar instead of half of one. The same policy applies after phonetic
  commits and fixed-layout commits.
- **Space** → engine `space` (accepts the top candidate if one exists, else
  commits composing), apply the result, then `commitText(" ")`. With nothing
  composing, just `commitText(" ")`. Accepting the top candidate does **not**
  depend on the row being visible.
- **Enter** → if composing, engine `return` commits it; then, if the editor
  advertises an action (`imeOptions.action != IME_ACTION_NONE` and the field is
  not multiline), `performEditorAction(actionId)`, else `commitText("\n")`.
- **Shift / AltGr** → toggle UI state only.
- **Character key on a phonetic layout** → engine `char`.
- **Fixed-layout key with an output** → `commitText(output)` directly (via
  `onText`); the engine is not involved.

A commit never happens twice: the engine returns the exact `text`, Kotlin sends
it once, and the trailing space/newline is a separate commit only for those
keys.

#### 6.2.2 Candidate tap and buffer reset

Candidate tap: `commitText(candidate)` then `jniBridge.clearComposing()`.
`native_clear_composing` is changed to call a new `Engine::reset_composing()`
that clears `composing`, `cursor_pos`, `candidates`, **and**
`PhoneticEngine.raw`. Today it leaves the raw Latin buffer, so the next letter
would re-convert the previous word. Space/Enter already go through
`commit_composing()`/`handle_space`, which clear the raw buffer.

### 6.3 Layout model and selection

Persistence: `SharedPreferences` key `layout` (layout id), default
`avrophonetic`. Settings mirrors it into the Rust config; the IME reads it on
`onStartInputView`.

Engine ownership: `JniBridge.initEngine()` becomes idempotent (guard with an
`isEngineInitialized` flag). The IME service calls it once; `LayoutManager`
must not re-create the engine or re-load layouts on every access.

`LayoutManager` is actually instantiated (currently it is dead code) and owns:

- Enumerating bundled layouts from `assets/layouts/*.json` and installed
  layouts from `filesDir/shanti-keyboard/layouts/*.json`.
- Parsing each with `org.json` for metadata: id (file base name), display name
  (`info.layout.name`), kind (`info.type` or top-level `type`, default `fixed`),
  and the `layout` map.
- Loading every layout into the Rust engine via `native_load_layout` once.
- `select(id)`: if the engine has composing text, `finishComposing()` first
  (accept the word; never lose it), then `native_switch_layout(id)` and persist
  `layout`. Switching clears the raw phonetic buffer.
- `buildKeyboardLayout(id, showShift, showAltGr)`:
  - transliteration/phonetic → the existing QWERTY phonetic grid (Latin labels;
    the Rust engine transliterates).
  - fixed → a QWERTY grid whose keys carry `outputNormal`, `outputShift`,
    `outputAltGr`.
  - English → built-in Latin QWERTY (§6.3.2).

`Key` (in `KeyboardLayout.kt`) gains:

```kotlin
val outputNormal: String? = null,
val outputShift: String? = null,
val outputAltGr: String? = null,
```

`KeyboardView.setLayout(layout)` swaps the rendered grid. On tap it reports
`onText(activeOutput)` when the active output is non-empty; otherwise
`onKey(primaryCode, primaryCode)` as today. Phonetic layouts keep the keycode
path; fixed layouts commit their output directly.

#### 6.3.1 Fixed-layout key lookup, Shift and AltGr

Desktop layout files key entries as `Key_<name>_<Normal|AltGr>`, where Shift is
expressed by letter case (`Key_a_Normal` vs `Key_A_Normal`), not a third
column. Lookup for a key:

1. If AltGr is on, try `Key_<name>_AltGr`, with `name` uppercased for letters
   when Shift is on.
2. Fall back to `Key_<name>_Normal` with the same casing.
3. If still missing and Shift is on, fall back to the lowercase `Normal`
   entry.
4. Missing or empty output means the key does nothing.

So AltGr wins over Shift, and Shift only changes the letter case of the key
name. For non-letters, Shift does not change the lookup.

#### 6.3.2 Subtype awareness and English

`onStartInputView` reads `getCurrentInputMethodSubtype()`; if
`imeSubtypeExtraValue` maps to a known layout id, select it. Mapping:
`bn_avro → avrophonetic`, `bn_khipro → khipro`, `bn_avro_easy → Avro_Easy`,
`bn_borno → Borno`, `bn_munir_optima → Munir_Optima`,
`bn_jatiya → National_Jatiya`, `bn_probhat → Probhat`,
`bn_unibijoy → UniBijoy`. Fallback is the stored `layout` preference.

`en_qwerty` selects a built-in Latin QWERTY layout that commits Latin
characters directly (Shift gives uppercase). It does **not** change the stored
Bangla `layout` preference, so returning to a Bangla subtype restores the
previous selection. This makes the English subtype usable now; a fuller English
mode is deferred.

Subtype changes can happen without a new `onStartInputView` (globe key). Add
`onCurrentInputMethodSubtypeChanged`: if composing text exists,
`finishComposing()` first; then apply the mapped layout/English mode and, for a
mapped Bangla layout, persist `layout`. A subtype change never leaves stale
preedit behind.

### 6.4 Settings: layout selector and preview

Add a `Layout` preference category in `settings_prefs.xml`:

- `ListPreference` key `layout` — entries/values populated at runtime from
  `LayoutManager` (bundled + installed); persisted like other preferences.
- `Preference` key `preview_layout` — opens a preview dialog/activity showing
  the selected layout's keycaps.
- `Preference` key `install_layout` — launches the SAF picker.

The preview reuses `KeyboardView` in read-only mode with a **Normal/AltGr**
layer toggle and a Shift toggle. Shift affects the letter case shown in the
current layer (§6.3.1). Taps do not type. This replaces the desktop layout
viewer and exists only in settings.

### 6.5 Install a layout

`install_layout` preference uses `ActivityResultContracts.OpenDocument` with
MIME types `application/json` and `*/*` (some providers report a generic type).

On result:

1. Read the URI once into a string.
2. Reject layouts whose kind (`info.type` or top-level `type`) is
   `transliteration` or `phonetic`: in this unit the engine only runs phonetic
   rules for the bundled ids `avrophonetic`/`khipro`, so an installed
   transliteration file would render a phonetic grid but type Latin. Show a
   Toast explaining that only fixed layouts can be installed.
3. Validate by calling `native_load_layout(candidateId, json)`; the Rust core
   deserializes `LayoutFile` and returns false on error.
4. On success, copy the JSON into
   `filesDir/shanti-keyboard/layouts/<candidateId>.json` (atomic write:
   temp file then rename).
5. Refresh `LayoutManager`, persist `layout = candidateId`, and select it.
6. On failure, show a Toast and keep the current layout.

`candidateId` is derived from `info.layout.name`, lowercased, non-alphanumerics
collapsed to `_`; collisions get a numeric suffix.

### 6.6 Rust / JNI changes

- `shanti-layout`: add `LayoutMap::get_named(key_name, mode)` that prefixes
  `Key_`.
- `shanti-core`: add `Engine::layout_output(layout_name, key_name, mode) ->
  Option<String>` returning the mapped character; add
  `Engine::reset_composing()` (§6.2.2).
- `shanti-core` `handle_space`/`handle_commit`/`handle_char` already produce
  `KeyResult` with text; no shape change is needed in the core.
- `shanti-jni`: change `native_key_down` to return a JSON `jstring`
  `{"code": <i32>, "text": <String>}` built from the `KeyResult`; add
  `native_layout_output(layout_name, key_name, alt_gr) -> String` (empty string
  when absent).
- Fix existing JNI signature mismatches in `JniBridge.kt`: `nativeInit` declares
  `Long` but the Rust export returns `void`; `nativeSwitchLayout` declares
  `Unit` but returns `jboolean`. Align both sides. `nativeClearComposing` now
  calls `Engine::reset_composing`.
- `shanti-core` stays platform-free.

### 6.7 Settings the IME reads on start

`onStartInputView` reads and applies:

- `layout` (selection, §6.3)
- `show_candidate_window` (hide/show the row)
- `candidate_orientation` (horizontal/vertical)

`include_english` is read but has no effect until Unit B.

## 7. Data and persistence

| Data | Location | Owner |
|------|----------|-------|
| Selected layout id | `SharedPreferences["layout"]` | Kotlin |
| Bundled layouts | `assets/layouts/*.json` (read-only) | Kotlin asset loader |
| Installed layouts | `filesDir/shanti-keyboard/layouts/*.json` | Kotlin file I/O |
| Loaded layout maps | Rust `Engine.layouts` | Rust |
| Engine settings mirror | `filesDir/shanti-keyboard/settings.ini` | Rust |

## 8. Testing

Host (Rust):

- `LayoutMap::get_named` returns the mapped value and `None` for empty/missing
  keys, including the Shift/AltGr precedence order in §6.3.1.
- `Engine::layout_output` resolves a loaded fixed layout and returns `None` for
  unknown layouts/keys.
- `Engine::reset_composing` clears composing, candidates, and the phonetic raw
  buffer; a letter typed after it converts only that letter.
- Existing phonetic and suggestion tests still pass.

Android (unit, where feasible):

- `LayoutManager` id derivation/sanitization, bundled/installed enumeration,
  and fixed-only install validation.
- Subtype extra-value → layout id mapping (including `en_qwerty`).
- Grapheme-boundary deletion picks a whole cluster for a multi-codepoint key
  output.

Manual device:

- Phonetic typing shows inline composing and a top suggestion row.
- Toggling `show_candidate_window` hides/shows the row; Space still accepts the
  top candidate when the row is hidden.
- Switching `candidate_orientation` changes the strip layout.
- Space inserts a space after committing; Enter inserts a newline or triggers
  the editor action; Backspace deletes a whole Bangla cluster after a commit.
- Selecting each bundled layout changes the rendered keys; fixed layouts emit
  their mapped characters (including multi-codepoint conjunct keys).
- Shift and AltGr produce the expected fixed-layout characters and precedence.
- Preview screen renders Normal/AltGr keycaps and Shift changes letter case.
- Installing a valid fixed `.json` layout makes it appear and selectable;
  invalid JSON or a transliteration file shows an error and keeps the current
  layout.
- Tapping a candidate does not corrupt the next phonetic word.
- Switching subtype mid-word accepts the composing word and applies the new
  layout without stale preedit.
- `en_qwerty` types Latin and does not overwrite the stored Bangla layout.

## 9. Follow-ups (tracked, not in this unit)

- **Unit B: desktop suggestion parity** — dictionary phonetic matching
  (`regex.json`), suffix inflection (`suffix.json`), English suggestions,
  autocorrect, smart quotes, emoji.
- Advanced fixed-layout transforms (T17–T21) and number-pad remapping.
- Full English mode beyond the built-in Latin QWERTY (dictionary, autocorrect,
  emoji).
- Theme light/dark/system application from the `theme` preference.
- ANSI output.

## 10. Open items left to the builder

- Exact fixed-layout key geometry (which physical keys/rows to map) — reuse the
  existing QWERTY rows and symbol page.
- Whether the preview is a dialog or a separate activity — a dialog with a
  `KeyboardView` is sufficient.
- Exact vertical-candidate visual (cap at 3 rows, scroll) — builder may adjust.
- Sanitization collision suffix format.
