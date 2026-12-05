package com.shanti.mobile

import android.content.Context
import android.content.res.AssetManager
import com.shanti.mobile.jni.JniBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * LayoutManager handles layout asset loading and switching for ShantiMobile.
 *
 * Reads bundled layout JSON files from `assets/layouts/`, switches the active
 * layout through the Rust engine via [JniBridge], and exposes layout metadata
 * to the UI (KeyboardView, CandidatesView).
 */
class LayoutManager private constructor(
    private val context: Context,
    private val jniBridge: JniBridge
) {

    private val assetManager: AssetManager = context.assets

    /** All bundled layout file names (without extension). */
    val availableLayouts: List<String> = listOf(
        "avrophonetic",
        "khipro",
        "Avro_Easy",
        "Borno",
        "Munir_Optima",
        "National_Jatiya",
        "Probhat",
        "UniBijoy",
    )

    /** Currently active layout name. */
    var currentLayout: String = "avrophonetic"
        private set

    companion object {
        @Volatile private var instance: LayoutManager? = null

        fun init(context: Context): LayoutManager {
            return instance ?: synchronized(this) {
                instance ?: LayoutManager(context, JniBridge.init(context)).also { instance = it }
            }
        }
    }

    init {
        jniBridge.initEngine(context.filesDir.toString())

        // Load all bundled layouts into the Rust engine.
        for (name in availableLayouts) {
            val json = loadLayoutJson(name)
            if (json.isNotEmpty()) {
                jniBridge.loadLayout(name, json)
            }
        }

        // Load dictionary for candidate suggestions.
        val dictJson = loadJsonArrayAsset("dictionary.json")
        if (dictJson != null) {
            val words = mutableListOf<String>()
            for (i in 0 until dictJson.length()) {
                words.add(dictJson.getString(i))
            }
            jniBridge.setDictionary(words)
        }
    }

    /**
     * Switch to the given layout name. The layout JSON must already be loaded
     * into the engine (done in `init`).
     */
    fun switchLayout(layoutName: String): Boolean {
        if (!availableLayouts.contains(layoutName)) return false
        jniBridge.switchLayout(layoutName)
        currentLayout = layoutName
        return true
    }

    /** Load a layout JSON file from assets as a raw string. */
    private fun loadLayoutJson(layoutName: String): String {
        return try {
            assetManager.open("layouts/$layoutName.json").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Get the display name for a layout (used in the IME subtype picker).
     */
    fun layoutDisplayName(layoutName: String): String {
        return when (layoutName) {
            "avrophonetic" -> "Avro Phonetic"
            "khipro" -> "Khipro"
            "Avro_Easy" -> "Avro Easy"
            "Borno" -> "Borno"
            "Munir_Optima" -> "Munir Optima"
            "National_Jatiya" -> "National (Jatiya)"
            "Probhat" -> "Probhat"
            "UniBijoy" -> "UniBijoy"
            else -> layoutName
        }
    }

    /** Check whether a layout is phonetic (vs fixed). */
    fun isPhonetic(layoutName: String): Boolean {
        return layoutName == "avrophonetic" || layoutName == "khipro"
    }

    /** Load a JSON asset file and return it as a JSONObject. */
    fun loadJsonAsset(fileName: String): JSONObject? {
        return try {
            assetManager.open(fileName).bufferedReader().use { it.readText() }.let { JSONObject(it) }
        } catch (_: Exception) {
            null
        }
    }

    /** Load a JSON array asset file. */
    fun loadJsonArrayAsset(fileName: String): JSONArray? {
        return try {
            assetManager.open(fileName).bufferedReader().use { it.readText() }.let { JSONArray(it) }
        } catch (_: Exception) {
            null
        }
    }
}
