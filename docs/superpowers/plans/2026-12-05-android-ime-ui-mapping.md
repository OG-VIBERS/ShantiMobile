# ShantiMobile Android IME UI Mapping — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make the Android IME show inline composing plus a top suggestion row, make layout selection/preview real, and add a settings-based layout install flow.

**Architecture:** The Rust core stays platform-free and authoritative for transliteration and layout lookup. Kotlin owns the Android IME surface: it composes text inline, sends editing keys to `InputConnection`, renders candidates as the keyboard's first row, and manages layout files in internal storage. JNI carries the key result text and fixed-layout output.

**Tech Stack:** Kotlin + Android IME APIs (minSdk 24), Rust (`shanti-core`, `shanti-layout`, `shanti-jni`), JNI, SharedPreferences, Storage Access Framework.

**Spec:** `docs/superpowers/specs/2026-12-05-android-ime-ui-mapping-design.md`

## Global Constraints

- `minSdk = 24`, `compileSdk = 36`, Java/Kotlin target 1.8.
- `shanti-core` and `shanti-layout` must remain platform-free: no `android.*`, `jni`, or GUI dependencies.
- All Android APIs live in Kotlin.
- Never commit text twice: a `Commit(text)` result is sent exactly once; trailing space/newline is a separate commit owned by Kotlin.
- Only `fixed` layout files may be installed in this unit; reject `transliteration`/`phonetic`.
- Keep the existing Material You colors, 48dp touch targets, and accessibility labels.
- No new third-party dependencies.

## Review Focus

- **Space after a candidate commit** must insert exactly one space, and must still accept the top candidate when the candidate row is hidden.
- **Backspace after a commit** must delete a whole Bangla cluster, not half a conjunct.
- **Tapping a candidate mid-word** must clear the phonetic raw buffer so the next letter does not re-convert the previous word.
- **Switching layout/subtype mid-word** must accept the composing word and leave no stale preedit.
- **Fixed-layout lookups with empty/missing AltGr** must fall back correctly and never emit the wrong character or commit a label like `space`.

---

## File Structure

**Rust**

- `crates/shanti-layout/src/lib.rs` — add named key lookup.
- `crates/shanti-core/src/lib.rs` — add layout output + reset-composing.
- `crates/shanti-jni/src/lib.rs` — carry `KeyResult` text as JSON, expose layout output, reset raw buffer.

**Kotlin model/helpers**

- `app/src/main/java/com/shanti/mobile/KeyboardLayout.kt` — key outputs, Latin direct layout, pure output resolution.
- `app/src/main/java/com/shanti/mobile/AndroidKeyNames.kt` — Android keycode → desktop layout key name.
- `app/src/main/java/com/shanti/mobile/SubtypeMapping.kt` — subtype → layout / English.
- `app/src/main/java/com/shanti/mobile/LayoutIds.kt` — installed-layout id sanitization.
- `app/src/main/java/com/shanti/mobile/GraphemeDelete.kt` — last-grapheme length for backspace.

**Kotlin UI / host**

- `app/src/main/java/com/shanti/mobile/jni/JniBridge.kt` — new key-result and layout-output calls, idempotent init.
- `app/src/main/java/com/shanti/mobile/LayoutManager.kt` — bundled + installed layouts, select/build.
- `app/src/main/java/com/shanti/mobile/KeyboardView.kt` — output-aware keys, preview mode, base layout.
- `app/src/main/java/com/shanti/mobile/CandidatesView.kt` — horizontal/vertical row.
- `app/src/main/java/com/shanti/mobile/ShantiInputMethodService.kt` — inline composing, editing keys, input view.
- `app/src/main/java/com/shanti/mobile/ShantiSettingsActivity.kt` — layout category, selector, preview, install.
- `app/src/main/java/com/shanti/mobile/LayoutPreviewDialog.kt` — settings-only read-only preview.
- `app/src/main/res/xml/settings_prefs.xml` — layout preferences.
- `app/src/main/res/values/strings.xml` — new labels.

**Tests**

- `crates/shanti-layout/src/lib.rs`, `crates/shanti-core/src/lib.rs`, `crates/shanti-jni/src/lib.rs` unit tests.
- `app/src/test/java/com/shanti/mobile/KeyOutputTest.kt`
- `app/src/test/java/com/shanti/mobile/SubtypeMappingTest.kt`
- `app/src/test/java/com/shanti/mobile/LayoutIdsTest.kt`
- `app/src/test/java/com/shanti/mobile/GraphemeDeleteTest.kt`
- `app/src/test/java/com/shanti/mobile/AndroidKeyNamesTest.kt`

---

### Task 1: Rust named lookup, layout output, reset composing

**Files:**
- Modify: `crates/shanti-layout/src/lib.rs`
- Modify: `crates/shanti-core/src/lib.rs`
- Test: same files (`#[cfg(test)]` modules)

**Interfaces:**
- Produces: `LayoutMap::get_named(&self, key_name: &str, mode: KeyMode) -> Option<&str>`
- Produces: `Engine::layout_output(&self, layout_name: &str, key_name: &str, mode: KeyMode) -> Option<String>`
- Produces: `Engine::reset_composing(&mut self)`

- [ ] **Step 1: Write the failing shanti-layout test**

```rust
#[test]
fn get_named_prefixes_key() {
    let mut map = LayoutMap::default();
    map.entries.insert("Key_a_Normal".to_string(), "া".to_string());
    map.entries.insert("Key_A_Normal".to_string(), "অ".to_string());
    assert_eq!(map.get_named("a", KeyMode::Normal), Some("া"));
    assert_eq!(map.get_named("A", KeyMode::Normal), Some("অ"));
    assert_eq!(map.get_named("Z", KeyMode::Normal), None);
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `cargo test --locked -p shanti-layout get_named_prefixes_key`
Expected: FAIL with `no method named get_named`.

- [ ] **Step 3: Add `get_named`**

In `impl LayoutMap`, call `self.get(&format!("Key_{}", key_name), mode)`.

- [ ] **Step 4: Write the failing shanti-core tests**

```rust
#[test]
fn layout_output_reads_loaded_fixed_layout() {
    let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-output"));
    eng.load_layout(
        "Probhat",
        r#"{"info":{"layout":{"name":"Probhat"}},"type":"fixed","layout":{"Key_a_Normal":"া","Key_Z_Normal":"্য"}}"#,
    )
    .unwrap();
    assert_eq!(eng.layout_output("Probhat", "a", KeyMode::Normal), Some("া".into()));
    assert_eq!(eng.layout_output("Probhat", "Z", KeyMode::Normal), Some("্য".into()));
    assert_eq!(eng.layout_output("Probhat", "q", KeyMode::Normal), None);
    assert_eq!(eng.layout_output("Missing", "a", KeyMode::Normal), None);
}

#[test]
fn reset_composing_clears_phonetic_buffer() {
    let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-reset"));
    eng.key_down(VirtualKey::Char('k'));
    assert!(!eng.phonetic.is_empty(), "raw buffer should hold the letter");
    eng.reset_composing();
    assert!(eng.phonetic.is_empty());
    assert!(eng.state().composing.is_empty());
    assert!(eng.state().candidates.is_empty());
}

#[test]
fn space_commit_has_no_trailing_space() {
    let mut eng = Engine::new(std::path::Path::new("/tmp/shanti-space"));
    eng.key_down(VirtualKey::Char('a'));
    match eng.key_down(VirtualKey::Space) {
        KeyResult::Commit(text) => assert_eq!(text, "আ"),
        other => panic!("expected Commit, got {:?}", other),
    }
}
```

- [ ] **Step 5: Run them to verify they fail**

Run: `cargo test --locked -p shanti-core`
Expected: FAIL with missing methods.

- [ ] **Step 6: Add `layout_output` and `reset_composing`**

`layout_output` looks up `self.layouts.get(layout_name)?.layout.get_named(key_name, mode)`, filters out empty strings, and maps to `String`. `reset_composing` clears `state.composing`, `state.cursor_pos`, `state.candidates`, and `self.phonetic`.

- [ ] **Step 7: Make `native_clear_composing` use the new method**

In `crates/shanti-jni/src/lib.rs`, replace the manual state clearing with `eng.reset_composing()`.

- [ ] **Step 8: Run the Rust tests**

Run: `cargo test --locked -p shanti-layout -p shanti-core`
Expected: PASS.

- [ ] **Step 9: Commit**

```bash
git add crates/shanti-layout/src/lib.rs crates/shanti-core/src/lib.rs crates/shanti-jni/src/lib.rs
git commit -m "feat(core): add named layout output and reset-composing"
```

---

### Task 2: JNI key-result text and layout output

**Files:**
- Modify: `crates/shanti-jni/src/lib.rs`
- Modify: `app/src/main/java/com/shanti/mobile/jni/JniBridge.kt`
- Create: `app/src/main/java/com/shanti/mobile/KeyResult.kt`
- Test: `crates/shanti-jni/src/lib.rs`

**Interfaces:**
- Consumes: `Engine::layout_output`, `Engine::reset_composing`, `KeyMode` (Task 1).
- Produces: `key_result_json(&KeyResult) -> String` returning `{"code":0..3,"text":"..."}`.
- Produces: `JniBridge.keyDown(keyType: String, char: Char? = null): KeyResult`
- Produces: `JniBridge.layoutOutput(layoutName: String, keyName: String, altGr: Boolean): String`
- Produces: `JniBridge.setComposingText(text: String)`, `JniBridge.finishComposing()`
- Produces: `data class KeyResult(val code: Int, val text: String)` with codes `COMMIT=0`, `COMPOSE=1`, `CLEAR=2`, `NONE=3`.

- [ ] **Step 1: Write the failing Rust JSON test**

```rust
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
```

- [ ] **Step 2: Run it to verify it fails**

Run: `cargo test --locked -p shanti-jni key_result_json_carries_text`
Expected: FAIL with `cannot find function key_result_json`.

- [ ] **Step 3: Implement the JSON helper and change `nativeKeyDown`**

Add `key_result_json`, map `Commit→0`, `Compose→1`, `ClearCompose→2`, `None→3`, and return `jstring`. Keep the Kotlin-facing JNI name `nativeKeyDown`; change its return type to `String`.

- [ ] **Step 4: Add `nativeLayoutOutput`**

Signature: `Java_com_shanti_mobile_jni_JniBridge_nativeLayoutOutput(env, _class, layout_name: JString, key_name: JString, alt_gr: jboolean) -> jstring`. Use `KeyMode::AltGr` when `alt_gr != 0`, else `KeyMode::Normal`; return `""` when absent.

- [ ] **Step 5: Run the JNI test and build**

Run: `cargo test --locked -p shanti-jni`
Expected: PASS. Then `cargo check --locked -p shanti-jni`.

- [ ] **Step 6: Create `KeyResult.kt`**

```kotlin
package com.shanti.mobile

data class KeyResult(val code: Int, val text: String) {
    companion object {
        const val COMMIT = 0
        const val COMPOSE = 1
        const val CLEAR = 2
        const val NONE = 3
    }
}
```

- [ ] **Step 7: Update `JniBridge`**

- `keyDown` returns `KeyResult`, parses the JSON string with `org.json.JSONObject` (default `KeyResult(KeyResult.NONE, "")` on failure). Import `com.shanti.mobile.KeyResult`.
- Add `setComposingText` → `InputConnection.setComposingText(text, 1)` and `finishComposing` → `InputConnection.finishComposingText()`. Enter/newline behavior belongs to the service, which has `EditorInfo`.
- Add `layoutOutput`.
- Make `initEngine` idempotent with `private var engineInitialized = false`.
- Fix external declarations: `nativeInit(...): Unit`, `nativeSwitchLayout(...): Boolean` (return `Boolean` from `switchLayout`), `nativeKeyDown(...): String`, `nativeLayoutOutput(...): String`.

- [ ] **Step 8: Compile the app**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 9: Commit**

```bash
git add crates/shanti-jni/src/lib.rs app/src/main/java/com/shanti/mobile/KeyResult.kt app/src/main/java/com/shanti/mobile/jni/JniBridge.kt
git commit -m "feat(jni): carry key result text and layout output"
```

---

### Task 3: Keyboard model — outputs, Latin layout, grapheme helper

**Files:**
- Modify: `app/src/main/java/com/shanti/mobile/KeyboardLayout.kt`
- Create: `app/src/main/java/com/shanti/mobile/AndroidKeyNames.kt`
- Create: `app/src/main/java/com/shanti/mobile/GraphemeDelete.kt`
- Test: `app/src/test/java/com/shanti/mobile/KeyOutputTest.kt`
- Test: `app/src/test/java/com/shanti/mobile/AndroidKeyNamesTest.kt`
- Test: `app/src/test/java/com/shanti/mobile/GraphemeDeleteTest.kt`

**Interfaces:**
- Produces: `Key(primaryCode, label, secondaryCodes, width, contentDescription, outputNormal, outputShift, outputAltGr, outputShiftAltGr)`.
- Produces: `KeyboardLayout(name, rows, directOutput: Boolean = false)`.
- Produces: `DefaultLayouts.QWERTY_LATIN: KeyboardLayout` with `directOutput = true`.
- Produces: `KeyOutput.resolve(key: Key, shifted: Boolean, altGr: Boolean): String?`
- Produces: `AndroidKeyNames.nameFor(primaryCode: Int, shifted: Boolean = false): String?`
- Produces: `GraphemeDelete.lastClusterCodePoints(text: String): Int`

- [ ] **Step 1: Write the failing `KeyOutput` test**

```kotlin
package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyOutputTest {
    private val key = Key(
        primaryCode = 29,
        label = "a",
        outputNormal = "া",
        outputShift = "অ",
        outputAltGr = "ৠ",
        outputShiftAltGr = "ৡ",
    )

    @Test fun normal() = assertEquals("া", KeyOutput.resolve(key, false, false))
    @Test fun shift() = assertEquals("অ", KeyOutput.resolve(key, true, false))
    @Test fun altGr() = assertEquals("ৠ", KeyOutput.resolve(key, false, true))
    @Test fun shiftAltGr() = assertEquals("ৡ", KeyOutput.resolve(key, true, true))

    @Test fun shiftFallsBackToNormal() {
        val k = key.copy(outputShift = null)
        assertEquals("া", KeyOutput.resolve(k, true, false))
    }

    @Test fun altGrFallsBackThroughShift() {
        val k = key.copy(outputAltGr = null, outputShiftAltGr = null)
        assertEquals("অ", KeyOutput.resolve(k, true, true))
    }

    @Test fun missingEverythingIsNull() {
        val k = key.copy(outputNormal = null, outputShift = null, outputAltGr = null, outputShiftAltGr = null)
        assertNull(KeyOutput.resolve(k, true, true))
    }
}
```

- [ ] **Step 2: Run it to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.shanti.mobile.KeyOutputTest`
Expected: FAIL with unresolved `KeyOutput` / new `Key` fields.

- [ ] **Step 3: Add fields, resolve, and Latin layout**

Add the four output fields and `directOutput`; add `KeyOutput.resolve` with precedence `shiftAltGr → altGr → shift → normal`. Add `QWERTY_LATIN` reusing the QWERTY rows with `directOutput = true`.

- [ ] **Step 4: Write `AndroidKeyNames` test**

```kotlin
class AndroidKeyNamesTest {
    @Test fun letters() {
        assertEquals("a", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_A))
        assertEquals("Z", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_Z, shifted = true))
    }
    @Test fun digitsAndPunctuation() {
        assertEquals("0", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_0))
        assertEquals("Semicolon", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_SEMICOLON))
        assertEquals("Period", AndroidKeyNames.nameFor(KeyEvent.KEYCODE_PERIOD))
    }
    @Test fun specialKeysAreNull() {
        assertNull(AndroidKeyNames.nameFor(KeyEvent.KEYCODE_SPACE))
        assertNull(AndroidKeyNames.nameFor(KeyEvent.KEYCODE_DEL))
    }
}
```

- [ ] **Step 5: Run it to verify it fails**

Run: `./gradlew :app:testDebugUnitTest --tests com.shanti.mobile.AndroidKeyNamesTest`
Expected: FAIL with unresolved `AndroidKeyNames`.

- [ ] **Step 6: Implement `AndroidKeyNames`**

Map `KEYCODE_A..Z` to `a..z` (uppercase with `shifted = true`), `KEYCODE_0..9` to `0..9`, and punctuation: comma→`Comma`, period→`Period`, slash→`Slash`, semicolon→`Semicolon`, apostrophe→`Apostrophe`, left/right bracket→`BracketLeft`/`BracketRight`, backslash→`BackSlash`, minus→`Minus`, equals→`Equals`, grave→`Grave`, at→`At`, pound→`Hash`, plus→`Plus`, star→`Asterisk`, left/right paren→`ParenLeft`/`ParenRight`, ampersand→`Ampersand`, quote→`Quote`, colon→`Colon`, underscore→`Underscore`. Special keys return `null`.

- [ ] **Step 7: Write `GraphemeDelete` test**

```kotlin
class GraphemeDeleteTest {
    @Test fun ascii() = assertEquals(1, GraphemeDelete.lastClusterCodePoints("abc"))
    @Test fun bengaliKar() = assertEquals(2, GraphemeDelete.lastClusterCodePoints("কি"))
    @Test fun empty() = assertEquals(0, GraphemeDelete.lastClusterCodePoints(""))
    @Test fun surrogatePair() = assertEquals(1, GraphemeDelete.lastClusterCodePoints("a\uD83D\uDE00"))
}
```

- [ ] **Step 8: Run it to verify it fails, then implement**

Run: `./gradlew :app:testDebugUnitTest --tests com.shanti.mobile.GraphemeDeleteTest`
Expected: FAIL. Then implement with `java.text.BreakIterator.getCharacterInstance()`. Return
`text.codePointCount(startBoundary, text.length)` so the value matches
`InputConnection.deleteSurroundingTextInCodePoints`'s code-point count.

- [ ] **Step 9: Run the Kotlin unit tests**

Run: `./gradlew :app:testDebugUnitTest --tests 'com.shanti.mobile.*'`
Expected: PASS.

- [ ] **Step 10: Commit**

```bash
git add app/src/main/java/com/shanti/mobile/KeyboardLayout.kt app/src/main/java/com/shanti/mobile/AndroidKeyNames.kt app/src/main/java/com/shanti/mobile/GraphemeDelete.kt app/src/test/java/com/shanti/mobile/
git commit -m "feat(ui): add layout outputs and editing helpers"
```

---

### Task 4: LayoutManager — bundled + installed layouts, select, build

**Files:**
- Modify: `app/src/main/java/com/shanti/mobile/LayoutManager.kt`
- Create: `app/src/main/java/com/shanti/mobile/SubtypeMapping.kt`
- Create: `app/src/main/java/com/shanti/mobile/LayoutIds.kt`
- Test: `app/src/test/java/com/shanti/mobile/SubtypeMappingTest.kt`
- Test: `app/src/test/java/com/shanti/mobile/LayoutIdsTest.kt`

**Interfaces:**
- Consumes: `JniBridge.layoutOutput`, `JniBridge.loadLayout`, `JniBridge.switchLayout` (Task 2); `AndroidKeyNames`, `DefaultLayouts`, `Key` (Task 3).
- Produces: `LayoutManager.init(context): LayoutManager`
- Produces: `LayoutManager.layoutIds: List<String>`, `displayName(id): String`, `isPhonetic(id): Boolean`
- Produces: `LayoutManager.select(id: String, persist: Boolean): Boolean`
- Produces: `LayoutManager.buildKeyboardLayout(id: String): KeyboardLayout`
- Produces: `LayoutManager.refresh(): Unit`
- Produces: `SubtypeMapping.layoutFor(extraValue: String?): String?`, `SubtypeMapping.isEnglish(extraValue: String?): Boolean`
- Produces: `LayoutIds.fromDisplayName(name: String): String`, `LayoutIds.unique(base: String, taken: Set<String>): String`

- [ ] **Step 1: Write the failing subtype/id tests**

```kotlin
class SubtypeMappingTest {
    @Test fun bangla() = assertEquals("avrophonetic", SubtypeMapping.layoutFor("bn_avro"))
    @Test fun khipro() = assertEquals("khipro", SubtypeMapping.layoutFor("bn_khipro"))
    @Test fun english() {
        assertTrue(SubtypeMapping.isEnglish("en_qwerty"))
        assertFalse(SubtypeMapping.isEnglish("bn_avro"))
    }
    @Test fun unknown() = assertNull(SubtypeMapping.layoutFor("xx_unknown"))
}

class LayoutIdsTest {
    @Test fun sanitize() = assertEquals("munir_optima_2", LayoutIds.fromDisplayName("Munir Optima 2"))
    @Test fun nonAlnumCollapse() = assertEquals("avro_easy", LayoutIds.fromDisplayName("  Avro -- Easy  "))
    @Test fun collision() = assertEquals("probhat_2", LayoutIds.unique("probhat", setOf("probhat")))
    @Test fun noCollision() = assertEquals("probhat", LayoutIds.unique("probhat", emptySet()))
}
```

- [ ] **Step 2: Run them to verify they fail**

Run: `./gradlew :app:testDebugUnitTest --tests com.shanti.mobile.SubtypeMappingTest --tests com.shanti.mobile.LayoutIdsTest`
Expected: FAIL with unresolved classes.

- [ ] **Step 3: Implement `SubtypeMapping` and `LayoutIds`**

Mapping from spec §6.3.2. `LayoutIds.fromDisplayName` lowercases, replaces non-alphanumeric runs with `_`, trims `_`, and falls back to `layout` when empty. `unique` appends `_2`, `_3`, … until free.

- [ ] **Step 4: Rework `LayoutManager` storage**

Represent each layout as `data class Entry(val id: String, val displayName: String, val phonetic: Boolean, val json: String)` in a `LinkedHashMap`. Enumerate bundled ids plus `filesDir/shanti-keyboard/layouts/*.json`. Parse metadata with `JSONObject`: `info.layout.name`, and kind from `info.optString("type")` or top-level `optString("type")`; kind `transliteration`/`phonetic` means phonetic. Load every valid file into the engine once. Read the `layout` preference as the initial `currentLayout`, falling back to `avrophonetic`.

- [ ] **Step 5: Implement `select` and `buildKeyboardLayout`**

`select(id, persist)`: resolve `id` (fallback `avrophonetic`); `jniBridge.switchLayout(id)`; set `currentLayout`; write `layout` preference when `persist`; return success.

`buildKeyboardLayout(id)`:
- `en_qwerty` → `DefaultLayouts.QWERTY_LATIN`.
- phonetic → `DefaultLayouts.QWERTY_PHONETIC`.
- fixed → copy `DefaultLayouts.QWERTY_PHONETIC` rows. For each key, get `AndroidKeyNames.nameFor(code)` and `nameFor(code, shifted = true)`; fetch `normal = layoutOutput(id, name, false)`, `shift = layoutOutput(id, upper, false)`, `alt = layoutOutput(id, name, true)`, `altShift = layoutOutput(id, upper, true)`. Build `Key` with outputs falling back: `shift.ifEmpty { normal }`, `altShift.ifEmpty { alt }`, `alt.ifEmpty { normal }`. Label = `normal.ifEmpty { originalLabel }`. Leave special keys (`shift`, `altgr`, `del`, `space`, `enter`) unchanged.

- [ ] **Step 6: Implement `refresh`**

Re-enumerate installed files, load valid new ones, and drop entries whose files disappeared. Do not switch the active layout.

- [ ] **Step 7: Run the Kotlin unit tests**

Run: `./gradlew :app:testDebugUnitTest --tests 'com.shanti.mobile.*'`
Expected: PASS.

- [ ] **Step 8: Compile the app**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/shanti/mobile/LayoutManager.kt app/src/main/java/com/shanti/mobile/SubtypeMapping.kt app/src/main/java/com/shanti/mobile/LayoutIds.kt app/src/test/java/com/shanti/mobile/
git commit -m "feat(layout): load, select, and build bundled and installed layouts"
```

---

### Task 5: KeyboardView — output-aware keys and preview mode

**Files:**
- Modify: `app/src/main/java/com/shanti/mobile/KeyboardView.kt`

**Interfaces:**
- Consumes: `KeyOutput`, `KeyboardLayout.directOutput`, `Key` outputs (Task 3).
- Produces: `KeyboardView.setPreviewMode(enabled: Boolean)`
- Produces: `KeyboardView.setLayout` keeps the layout when `setInputType`/`setNumberPad` change.

- [ ] **Step 1: Preserve the base layout across input types**

Add `private var baseLayout: KeyboardLayout = DefaultLayouts.QWERTY_PHONETIC` and `private var previewMode = false`. `setLayout` stores `baseLayout` then calls `refreshLayout()`. `refreshLayout()` picks `QWERTY_SYMBOLS` when `numberPad` is true, else `baseLayout`. `setInputType` and `setNumberPad` only update `numberPad` and call `refreshLayout()`; they never overwrite `baseLayout`.

- [ ] **Step 2: Use outputs for labels and taps**

Add `fun activeOutput(key: Key): String? = KeyOutput.resolve(key, shifted, altGr)` and
`fun activeText(key: Key): String = activeOutput(key) ?: if (shifted && key.label.length == 1 && key.label[0].isLowerCase()) key.label.uppercase() else key.label`.
`drawKey` uses `activeText`; remove the old unconditional uppercase block. In `onKeyTap`, after the Shift/AltGr branches:

```kotlin
if (previewMode) return
val output = activeOutput(key)
when {
    output != null -> listener?.onText(output)
    layout.directOutput && key.primaryCode !in SPECIAL_CODES -> listener?.onText(activeText(key))
    else -> listener?.onKey(key.primaryCode, key.primaryCode)
}
```

`SPECIAL_CODES` = Shift, AltGr, Del, Space, Enter, NumpadEnter.

- [ ] **Step 3: Add `setPreviewMode`**

When true, Shift/AltGr still toggle for preview, taps otherwise do nothing.

- [ ] **Step 4: Compile and run unit tests**

Run: `./gradlew :app:testDebugUnitTest :app:compileDebugKotlin`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/shanti/mobile/KeyboardView.kt
git commit -m "feat(ui): render fixed-layout outputs and support preview mode"
```

---

### Task 6: CandidatesView — orientation and vertical scrolling

**Files:**
- Modify: `app/src/main/java/com/shanti/mobile/CandidatesView.kt`

**Interfaces:**
- Produces: `CandidatesView.setOrientation(CandidatesView.Orientation)`
- Enum: `CandidatesView.Orientation { HORIZONTAL, VERTICAL }`

- [ ] **Step 1: Add orientation state**

Default `HORIZONTAL`. `setOrientation` resets `verticalScrollPx` and calls `requestLayout()`/`invalidate()`.

- [ ] **Step 2: Measure and draw vertical mode**

Vertical: chip width = available width; chip height = 48dp; gap = 6dp. Measured height = `min(candidates.size, 3) * chipHeight + gaps`, at least one chip height. `maxScrollPx = max(0, totalHeight - measuredHeight)`. Draw at `y = paddingTop - verticalScrollPx + index * (chipHeight + gap)`. Horizontal behavior stays as today.

- [ ] **Step 3: Handle vertical drag vs tap**

Track `downY` and `isDragging`; on `ACTION_MOVE` in vertical mode, if `abs(y - downY) > ViewConfiguration.get(context).scaledTouchSlop`, set dragging and clamp `verticalScrollPx -= dy`. On `ACTION_UP`, only select a chip when `!isDragging` and the release is on the same chip. Reset drag state on `ACTION_CANCEL`.

- [ ] **Step 4: Update hit testing**

`findChipAt` accounts for `verticalScrollPx` and uses the vertical chip height in vertical mode.

- [ ] **Step 5: Compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/shanti/mobile/CandidatesView.kt
git commit -m "feat(ui): support horizontal and vertical candidate rows"
```

---

### Task 7: IME service — inline composing, top row, editing keys

**Files:**
- Modify: `app/src/main/java/com/shanti/mobile/ShantiInputMethodService.kt`

**Interfaces:**
- Consumes: `KeyResult`, `JniBridge.setComposingText/finishComposing/layoutOutput`, `LayoutManager`, `SubtypeMapping`, `GraphemeDelete`, `CandidatesView.Orientation`.
- Produces: working IME dispatch.

- [ ] **Step 1: Build the input view as a vertical container**

`onCreateInputView` returns a `LinearLayout(vertical)` with `CandidatesView` (`MATCH_PARENT`, `WRAP_CONTENT`) above `KeyboardView` (`MATCH_PARENT`, `0`, weight `1`). Keep the existing keyboard listener wiring. `onCreateCandidatesView` returns `null`; remove `setCandidatesViewShown` calls.

- [ ] **Step 2: Initialize layout manager and preferences**

In `onCreate`, after `initEngine`, call `LayoutManager.init(this)`. Add `private var showCandidateWindow = true`. In `onStartInputView`, read `show_candidate_window` and `candidate_orientation`, apply them to the row, then call `applySubtypeOrSavedLayout(...)`.

`applySubtypeOrSavedLayout`: read the current subtype extra value. If `SubtypeMapping.isEnglish`, set `keyboardView.setLayout(DefaultLayouts.QWERTY_LATIN)` and return. Else `id = SubtypeMapping.layoutFor(extra) ?: prefs.getString("layout", "avrophonetic")!!`; call `layoutManager.select(id, persist = SubtypeMapping.layoutFor(extra) != null)`; set `keyboardView.setLayout(layoutManager.buildKeyboardLayout(layoutManager.currentLayout))`.

- [ ] **Step 3: Handle Compose/Commit/Clear/None**

```kotlin
when (result.code) {
    KeyResult.COMPOSE -> { jniBridge.setComposingText(result.text); updateCandidates() }
    KeyResult.COMMIT -> { jniBridge.commitText(result.text); updateCandidates() }
    KeyResult.CLEAR -> { jniBridge.finishComposing(); candidatesView.clear(); updateCandidates() }
    KeyResult.NONE -> Unit
}
```

- [ ] **Step 4: Own Space, Enter, and Backspace**

- Backspace: if `getComposing().isNotEmpty()`, engine backspace; else `deleteBackward()` using `GraphemeDelete.lastClusterCodePoints(getTextBeforeCursor(64, 0).toString())` and `deleteSurroundingTextInCodePoints(count, 0)`.
- Space: `handleKeyResult(jniBridge.keyDown("space"))` then `jniBridge.commitText(" ")`; update candidates.
- Enter: `handleKeyResult(jniBridge.keyDown("return"))`; then, if `currentEditorInfo` advertises an action (`action != IME_ACTION_NONE`, no `IME_FLAG_NO_ENTER_ACTION`, not multiline), `currentInputConnection?.performEditorAction(action)`, else `jniBridge.commitText("\n")`.
- Character keys: engine `char` as today; fixed/direct keys arrive via `onText` and commit directly.

- [ ] **Step 5: Candidate tap resets the raw buffer**

Listener: `jniBridge.commitText(text)`, `jniBridge.clearComposing()` (now clears `PhoneticEngine.raw`), `candidatesView.clear()`, `updateCandidates()`.

- [ ] **Step 6: Refresh the row from preferences**

`updateCandidates()` shows `jniBridge.getCandidates()`; hide the row when the preference is false or the list is empty. Do not use a separate candidates window.

- [ ] **Step 7: Apply subtype changes live**

Override `onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype)`. If composing is non-empty, `jniBridge.finishComposing()` first; then apply the same subtype logic as `onStartInputView`. Override `onFinishInput` to `jniBridge.finishComposing()` and clear the candidate row so preedit never leaks across fields.

- [ ] **Step 8: Compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/shanti/mobile/ShantiInputMethodService.kt
git commit -m "feat(ime): inline composing, top candidate row, and editing keys"
```

---

### Task 8: Settings — layout selector, preview, install

**Files:**
- Modify: `app/src/main/res/xml/settings_prefs.xml`
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/java/com/shanti/mobile/ShantiSettingsActivity.kt`
- Create: `app/src/main/java/com/shanti/mobile/LayoutPreviewDialog.kt`

**Interfaces:**
- Consumes: `LayoutManager.layoutIds/displayName/select/buildKeyboardLayout/refresh`, `LayoutIds`, `KeyboardView.setPreviewMode`.
- Produces: settings entries `layout`, `preview_layout`, `install_layout`.

- [ ] **Step 1: Add strings**

Add: `pref_title_layout` ("Layout"), `pref_summary_layout` ("Choose the active keyboard layout"), `pref_title_preview_layout` ("Preview layout"), `pref_summary_preview_layout` ("Show the keycaps for the selected layout"), `pref_title_install_layout` ("Install a layout"), `pref_summary_install_layout` ("Add a fixed layout from a JSON file"), `layout_install_success`, `layout_install_invalid`, `layout_install_phonetic`.

- [ ] **Step 2: Add the preference category**

In `settings_prefs.xml`, before the theme category, add a `PreferenceCategory` with a `ListPreference` key `layout` (no static entries), a `Preference` key `preview_layout`, and a `Preference` key `install_layout`.

- [ ] **Step 3: Populate the layout list**

In `onCreatePreferences`, init `LayoutManager`, find the `ListPreference`, and set entries/entryValues from `layoutManager.layoutIds` (`displayName` for entries). Set the summary to the selected display name and update it on change.

- [ ] **Step 4: Persist and apply selection**

In `onSharedPreferenceChanged`, special-case `layout`: call `layoutManager.select(value, persist = false)` and update the summary. Keep the existing generic Rust settings sync.

- [ ] **Step 5: Add the preview**

Create `LayoutPreviewDialog : DialogFragment`. Build an `AlertDialog` containing a vertical `LinearLayout`: `KeyboardView` with `setPreviewMode(true)` and `setLayout(layoutManager.buildKeyboardLayout(id))`, plus two toggle buttons (Normal/AltGr) and one Shift toggle that call `setAltGr`/`setShifted`. Taps must not type. Wire `preview_layout` to `LayoutPreviewDialog().show(...)`.

- [ ] **Step 6: Add install via SAF**

In the fragment, register `ActivityResultContracts.OpenDocument()` with `arrayOf("application/json", "*/*")`. On a URI:

1. Read the text; parse `JSONObject`.
2. Reject `info.type` or top-level `type` equal to `transliteration`/`phonetic` with `layout_install_phonetic`.
3. `name = info.layout.name`; `id = LayoutIds.unique(LayoutIds.fromDisplayName(name), layoutManager.layoutIds.toSet())`.
4. `jniBridge.loadLayout(id, json)`; on false show `layout_install_invalid`.
5. Write atomically to `File(filesDir, "shanti-keyboard/layouts/$id.json")` (temp + rename).
6. `layoutManager.refresh()`, `layoutManager.select(id, persist = true)`, refresh the list/summary, show `layout_install_success`.
7. On any failure, show `layout_install_invalid` and keep the current layout.

Wire `install_layout` to `openDocument.launch(arrayOf("application/json", "*/*"))`.

- [ ] **Step 7: Compile**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 8: Commit**

```bash
git add app/src/main/res/xml/settings_prefs.xml app/src/main/res/values/strings.xml app/src/main/java/com/shanti/mobile/ShantiSettingsActivity.kt app/src/main/java/com/shanti/mobile/LayoutPreviewDialog.kt
git commit -m "feat(settings): layout selector, preview, and install flow"
```

---

### Task 9: Verification, changelog, and final commit

**Files:**
- Modify: `CHANGELOG.md`
- Modify: `SPEC.md` (status/parity notes only if needed)

**Interfaces:**
- Consumes: all previous tasks.

- [ ] **Step 1: Run Rust formatting and lint**

Run: `cargo fmt --check && cargo clippy --all-targets -- -D warnings`
Expected: no output from `fmt --check`; clippy exits 0.

- [ ] **Step 2: Run Rust tests**

Run: `cargo test --locked`
Expected: all tests pass.

- [ ] **Step 3: Run Android unit tests and build**

Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 4: Cross-compile the Rust engine for Android arm64**

Run:
```bash
export PATH="$HOME/.rustup/toolchains/stable-x86_64-unknown-linux-gnu/bin:$PATH"
export NDK_HOME="$HOME/Android/Sdk/ndk/28.2.13676358"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android24-clang"
cargo build --locked --release --target aarch64-linux-android -p shanti-jni
```
Expected: BUILD SUCCESSFUL.

- [ ] **Step 5: Run the manual device checklist from the spec §8**

Verify: inline composing, candidate row hide/show, Space/Enter/Backspace, candidate tap raw-buffer reset, fixed-layout outputs, Shift/AltGr, preview, valid/invalid/transliteration install, mid-word subtype switch, `en_qwerty`.

- [ ] **Step 6: Update CHANGELOG.md**

Add a concise entry for: inline composing and top candidate row, real layout selection/preview, fixed-layout output rendering, settings install flow, English subtype, editing-key contract.

- [ ] **Step 7: Commit**

```bash
git add CHANGELOG.md SPEC.md
git commit -m "docs: record Android IME UI mapping changes"
```

---

## Execution Notes

- Tasks 1–2 must land before Tasks 4 and 7 because they define the JNI contract.
- Task 3 must land before Tasks 4, 5, and 7 because they use `Key` outputs and grapheme deletion.
- Keep commits per task so a failed task can be reverted without losing earlier work.
- If `./gradlew` cannot run because the Android SDK is missing, record the exact failure and still run the Rust gates; do not claim the Android build passed.
