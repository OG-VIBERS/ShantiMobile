package com.shanti.mobile

import android.content.Context
import android.content.res.AssetManager
import android.view.KeyEvent
import androidx.preference.PreferenceManager
import com.shanti.mobile.jni.JniBridge
import org.json.JSONObject
import java.io.File

/**
 * LayoutManager handles bundled and installed layout files for ShantiMobile.
 *
 * Reads metadata from `assets/layouts/` and `filesDir/shanti-keyboard/layouts/`,
 * loads every valid layout into the Rust engine once, switches the active
 * layout, and builds the key grid the UI renders.
 */
class LayoutManager private constructor(
    private val context: Context,
    private val jniBridge: JniBridge,
) {

    private data class Entry(
        val id: String,
        val displayName: String,
        val phonetic: Boolean,
        val json: String,
        val language: String = "",
    )

    private val assetManager: AssetManager = context.assets
    private val installedDir = File(context.filesDir, "shanti-keyboard/layouts")
    private val layouts = LinkedHashMap<String, Entry>()

    private val bundledIds = listOf(
        "avrophonetic",
        "khipro",
        "Avro_Easy",
        "Borno",
        "Munir_Optima",
        "National_Jatiya",
        "Probhat",
        "UniBijoy",
        "kyo",
        "Arabic_Standard",
    )

    /** All known layout ids: bundled first, then installed. */
    val layoutIds: List<String>
        get() = layouts.keys.toList()

    /** Currently active layout id. */
    var currentLayout: String = "avrophonetic"
        private set

    companion object {
        @Volatile
        private var instance: LayoutManager? = null

        fun init(context: Context): LayoutManager {
            return instance ?: synchronized(this) {
                instance ?: LayoutManager(context, JniBridge.init(context)).also { instance = it }
            }
        }

        private val SHIFTED_KEY_NAMES = mapOf(
            KeyEvent.KEYCODE_1 to "Exclaim",
            KeyEvent.KEYCODE_2 to "At",
            KeyEvent.KEYCODE_3 to "Hash",
            KeyEvent.KEYCODE_4 to "Dollar",
            KeyEvent.KEYCODE_5 to "Percent",
            KeyEvent.KEYCODE_6 to "Circum",
            KeyEvent.KEYCODE_7 to "Ampersand",
            KeyEvent.KEYCODE_8 to "Asterisk",
            KeyEvent.KEYCODE_9 to "ParenLeft",
            KeyEvent.KEYCODE_0 to "ParenRight",
            KeyEvent.KEYCODE_GRAVE to "Tilde",
            KeyEvent.KEYCODE_MINUS to "UnderScore",
            KeyEvent.KEYCODE_EQUALS to "Plus",
            KeyEvent.KEYCODE_LEFT_BRACKET to "BraceLeft",
            KeyEvent.KEYCODE_RIGHT_BRACKET to "BraceRight",
            KeyEvent.KEYCODE_BACKSLASH to "Bar",
            KeyEvent.KEYCODE_SEMICOLON to "Colon",
            KeyEvent.KEYCODE_APOSTROPHE to "Quote",
            KeyEvent.KEYCODE_COMMA to "Less",
            KeyEvent.KEYCODE_PERIOD to "Greater",
            KeyEvent.KEYCODE_SLASH to "Question",
        )

        private val SPECIAL_CODES = setOf(
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_CAPS_LOCK,
            KeyEvent.KEYCODE_TAB,
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_ALT_LEFT,
            KeyEvent.KEYCODE_ALT_RIGHT,
            KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER,
            ShantiKeyCodes.EMOJI,
            ShantiKeyCodes.INVERTED_T,
        )
    }

    init {
        jniBridge.initEngine(context.filesDir.toString())
        refresh()

        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        currentLayout = prefs.getString("layout", "avrophonetic") ?: "avrophonetic"
        if (currentLayout !in layouts) currentLayout = "avrophonetic"

        // Load dictionary for candidate suggestions. The asset groups words
        // by phonetic key, so flatten the groups into one word list.
        val dictJson = runCatching {
            assetManager.open("dictionary.json").bufferedReader().use { it.readText() }
        }.getOrNull()
        if (dictJson != null) {
            jniBridge.setDictionary(DictionaryWords.parse(dictJson))
        }

        val arabicDictJson = runCatching {
            assetManager.open("arabic_dictionary.json").bufferedReader().use { it.readText() }
        }.getOrNull()
        if (arabicDictJson != null) {
            jniBridge.setArabicDictionary(DictionaryWords.parse(arabicDictJson))
        }
    }

    /** Re-scan bundled and installed layout files and load them into the engine. */
    fun refresh() {
        val next = LinkedHashMap<String, Entry>()

        for (id in bundledIds) {
            val json = loadLayoutJson(id)
            if (json.isEmpty()) continue
            entryFrom(id, json)?.let { next[it.id] = it }
        }

        val files = installedDir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
        if (files != null) {
            for (file in files.sortedBy { it.name }) {
                val id = file.nameWithoutExtension
                val json = runCatching { file.readText() }.getOrNull() ?: continue
                val entry = entryFrom(id, json) ?: continue
                next[entry.id] = entry
            }
        }

        layouts.clear()
        layouts.putAll(next)

        for (entry in layouts.values) {
            // Phonetic layouts are transliteration rule files, not fixed key
            // maps; `load_layout` cannot parse them and the engine recognizes
            // their names directly in `switch_layout`.
            if (entry.phonetic) continue
            jniBridge.loadLayout(entry.id, entry.json)
        }

        if (currentLayout !in layouts) currentLayout = "avrophonetic"
    }

    private fun entryFrom(id: String, json: String): Entry? {
        val obj = try {
            JSONObject(json)
        } catch (_: Exception) {
            return null
        }
        val info = obj.optJSONObject("info")
        val metadata = info?.optJSONObject("layout")
        val displayName = metadata?.optString("name")?.takeIf { it.isNotBlank() }
            ?: obj.optString("name").takeIf { it.isNotBlank() }
            ?: id
        val kind = info?.optString("type").orEmpty()
            .ifEmpty { obj.optString("type") }
            .lowercase()
        val language = obj.optString("language")
            .ifEmpty { info?.optString("language").orEmpty() }
            .lowercase()
        val phonetic = kind == "transliteration" || kind == "phonetic" ||
            id == "avrophonetic" || id == "khipro" || id == "kyo"
        return Entry(id, displayName, phonetic, json, language)
    }

    /**
     * Switch to the given layout. Falls back to `avrophonetic` when the id is
     * unknown. When [persist] is true, the selection is written to preferences.
     */
    fun select(id: String, persist: Boolean): Boolean {
        val resolved = if (id in layouts) id else "avrophonetic"
        // Never drop the live word: accept the preedit before switching. The
        // engine clears composing on every switch.
        if (jniBridge.getComposing().isNotEmpty()) {
            jniBridge.finishComposing()
            jniBridge.clearComposing()
        }
        val engineId = if (layouts[resolved]?.let { it.phonetic && it.language == "ar" } == true) {
            "kyo"
        } else {
            resolved
        }
        if (!jniBridge.switchLayout(engineId)) return false
        currentLayout = resolved
        if (persist) {
            PreferenceManager.getDefaultSharedPreferences(context)
                .edit()
                .putString("layout", resolved)
                .apply()
        }
        return true
    }

    /** Build the key grid for a layout id. */
    fun buildKeyboardLayout(id: String): KeyboardLayout {
        if (id == "en_qwerty") return DefaultLayouts.QWERTY_LATIN
        val entry = layouts[id] ?: return DefaultLayouts.phoneticAvro()
        if (entry.phonetic) {
            return when {
                id == "kyo" || entry.language == "ar" -> DefaultLayouts.phoneticKyo()
                id == "khipro" -> DefaultLayouts.phoneticKhipro()
                else -> DefaultLayouts.phoneticAvro()
            }
        }
        return buildFixedLayout(entry)
    }

    private fun buildFixedLayout(entry: Entry): KeyboardLayout {
        val rows = DefaultLayouts.QWERTY_LATIN.rows.map { row ->
            row.map { key ->
                if (key.primaryCode == KeyEvent.KEYCODE_SPACE) {
                    key.copy(label = entry.displayName)
                } else if (key.primaryCode in SPECIAL_CODES) {
                    key
                } else {
                    val name = AndroidKeyNames.nameFor(key.primaryCode)
                    if (name == null) {
                        key.copy(subLabel = null, shiftSubLabel = null)
                    } else {
                        val upper = SHIFTED_KEY_NAMES[key.primaryCode]
                            ?: AndroidKeyNames.nameFor(key.primaryCode, shifted = true)
                            ?: name
                        val normal = jniBridge.layoutOutput(entry.id, name, false)
                        val shift = jniBridge.layoutOutput(entry.id, upper, false).ifEmpty { normal }
                        val alt = jniBridge.layoutOutput(entry.id, name, true).ifEmpty { normal }
                        val altShift = jniBridge.layoutOutput(entry.id, upper, true).ifEmpty { alt }
                        key.copy(
                            label = normal.ifEmpty { key.label },
                            outputNormal = normal.ifEmpty { null },
                            outputShift = shift.ifEmpty { null },
                            outputAltGr = alt.ifEmpty { null },
                            outputShiftAltGr = altShift.ifEmpty { null },
                            subLabel = null,
                            shiftSubLabel = null,
                        )
                    }
                }
            }
        }
        return KeyboardLayout(entry.displayName, rows, fixedLayout = true)
    }

    /** Display name for a layout id. */
    fun displayName(id: String): String = layouts[id]?.displayName ?: id

    /** Language tag for a layout id (e.g. `"ar"` or `""`). */
    fun languageOf(id: String): String = layouts[id]?.language.orEmpty()

    /** Check whether a layout is phonetic/transliteration. */
    fun isPhonetic(id: String): Boolean = layouts[id]?.phonetic
        ?: (id == "avrophonetic" || id == "khipro" || id == "kyo")

    /** Raw JSON for a bundled layout, or an empty string when absent. */
    private fun loadLayoutJson(layoutName: String): String {
        return try {
            assetManager.open("layouts/$layoutName.json").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            ""
        }
    }

    /** Load a JSON asset file and return it as a JSONObject. */
    fun loadJsonAsset(fileName: String): JSONObject? {
        return try {
            assetManager.open(fileName).bufferedReader().use { it.readText() }.let { JSONObject(it) }
        } catch (_: Exception) {
            null
        }
    }
}
