package com.shanti.mobile.jni

import android.content.Context
import android.view.inputmethod.InputConnection
import com.shanti.mobile.KeyResult
import org.json.JSONArray
import org.json.JSONObject

/**
 * JNI bridge between the Kotlin IME service and the Rust Shanti engine.
 *
 * The Rust engine (shanti-core) is pure Rust with no Android/JNI dependencies.
 * All JNI glue lives in `shanti-jni`, which depends on `shanti-core` and
 * exports `extern "C"` functions matching these `external` declarations.
 *
 * Libraries loaded: `shanti_core` (engine) + `shanti_jni` (JNI exports).
 */
class JniBridge private constructor(private val context: Context) {

    private var inputConnection: InputConnection? = null
    private var isInitialized = false
    private var engineInitialized = false

    companion object {
        @Volatile private var instance: JniBridge? = null

        fun init(context: Context): JniBridge {
            return instance ?: synchronized(this) {
                instance ?: JniBridge(context.applicationContext).also { instance = it }
            }
        }
    }

    init {
        try {
            System.loadLibrary("shanti_core")
            System.loadLibrary("shanti_jni")
            isInitialized = true
        } catch (e: UnsatisfiedLinkError) {
            isInitialized = false
        }
    }

    fun initEngine(filesDir: String) {
        if (!isInitialized || engineInitialized) return
        nativeInit(filesDir)
        engineInitialized = true
    }

    fun loadLayout(layoutName: String, json: String): Boolean {
        if (!isInitialized) return false
        return nativeLoadLayout(layoutName, json)
    }

    fun setDictionary(words: List<String>) {
        if (!isInitialized) return
        val json = JSONArray(words).toString()
        nativeSetDictionary(json)
    }

    fun setInputConnection(ic: InputConnection?) {
        inputConnection = ic
    }

    fun keyDown(keyType: String, char: Char? = null): KeyResult {
        if (!isInitialized) return KeyResult(KeyResult.NONE, "")
        val typeCode = when (keyType) {
            "backspace" -> 0
            "return" -> 1
            "space" -> 2
            "char" -> 3
            else -> return KeyResult(KeyResult.NONE, "")
        }
        val charCode = if (typeCode == 3 && char != null) char.code else 0
        return try {
            val obj = JSONObject(nativeKeyDown(typeCode, charCode))
            KeyResult(
                obj.optInt("code", KeyResult.NONE),
                obj.optString("text", ""),
            )
        } catch (_: Exception) {
            KeyResult(KeyResult.NONE, "")
        }
    }

    fun setComposingText(text: String) {
        inputConnection?.setComposingText(text, 1)
    }

    fun finishComposing() {
        inputConnection?.finishComposingText()
    }

    fun layoutOutput(layoutName: String, keyName: String, altGr: Boolean): String {
        if (!isInitialized) return ""
        return nativeLayoutOutput(layoutName, keyName, altGr)
    }

    fun getComposing(): String {
        return if (isInitialized) nativeGetComposing() else ""
    }

    fun getCandidates(): List<String> {
        if (!isInitialized) return emptyList()
        val json = nativeGetCandidates()
        return try {
            val arr = JSONArray(json)
            val result = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                result.add(arr.getString(i))
            }
            result
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearComposing() {
        if (isInitialized) nativeClearComposing()
    }

    fun commitText(text: String) {
        val ic = inputConnection ?: return
        ic.commitText(text, 1)
    }

    fun switchLayout(layoutName: String): Boolean {
        if (!isInitialized) return false
        return nativeSwitchLayout(layoutName)
    }

    fun getSetting(section: String, key: String, defaultValue: String): String {
        return if (isInitialized) nativeGetSetting(section, key, defaultValue) else defaultValue
    }

    fun setSetting(section: String, key: String, value: String) {
        if (isInitialized) nativeSetSetting(section, key, value)
    }

    fun saveSettings() {
        if (isInitialized) nativeSaveSettings()
    }

    fun release() {
        if (isInitialized) {
            nativeRelease()
        }
        inputConnection = null
        engineInitialized = false
    }

    // Native method declarations — implemented in `shanti-jni` crate
    private external fun nativeInit(filesDir: String)
    private external fun nativeLoadLayout(layoutName: String, json: String): Boolean
    private external fun nativeSetDictionary(jsonArray: String)
    private external fun nativeKeyDown(keyType: Int, charCode: Int): String
    private external fun nativeGetComposing(): String
    private external fun nativeGetCandidates(): String
    private external fun nativeClearComposing()
    private external fun nativeSwitchLayout(layoutName: String): Boolean
    private external fun nativeLayoutOutput(layoutName: String, keyName: String, altGr: Boolean): String
    private external fun nativeGetSetting(section: String, key: String, defaultValue: String): String
    private external fun nativeSetSetting(section: String, key: String, value: String)
    private external fun nativeSaveSettings()
    private external fun nativeRelease()
}
