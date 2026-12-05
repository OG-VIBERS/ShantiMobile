package com.shanti.mobile.jni

import android.content.Context
import android.view.inputmethod.InputConnection
import org.json.JSONArray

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
        if (!isInitialized) return
        nativeInit(filesDir)
    }

    fun swipeLeft() {
        /* handled at Kotlin level */
    }
    fun swipeRight() {
        /* handled at Kotlin level */
    }
    fun swipeUp() {
        /* handled at Kotlin level */
    }
    fun swipeDown() {
        /* handled at Kotlin level */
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

    fun keyDown(keyType: String, char: Char? = null): Int {
        if (!isInitialized) return 3 // None
        val typeCode = when (keyType) {
            "backspace" -> 0
            "return" -> 1
            "space" -> 2
            "char" -> 3
            else -> return 3
        }
        val charCode = if (typeCode == 3 && char != null) char.code.toInt() else 0
        return nativeKeyDown(typeCode, charCode)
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

    fun getComposingLength(): Int {
        return if (isInitialized) nativeGetComposingLength() else 0
    }

    fun clearComposing() {
        if (isInitialized) nativeClearComposing()
    }

    fun commitText(text: String) {
        val ic = inputConnection ?: return
        ic.commitText(text, 1)
    }

    fun deleteSurroundingText(beforeLength: Int, afterLength: Int) {
        val ic = inputConnection ?: return
        ic.deleteSurroundingText(beforeLength, afterLength)
    }

    fun setComposingText(text: String, newCursorPosition: Int) {
        val ic = inputConnection ?: return
        ic.setComposingText(text, newCursorPosition)
    }

    fun switchLayout(layoutName: String) {
        if (isInitialized) nativeSwitchLayout(layoutName)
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
    }

    // Native method declarations — implemented in `shanti-jni` crate
    private external fun nativeInit(filesDir: String): Long
    private external fun nativeLoadLayout(layoutName: String, json: String): Boolean
    private external fun nativeSetDictionary(jsonArray: String)
    private external fun nativeKeyDown(keyType: Int, charCode: Int): Int
    private external fun nativeGetComposing(): String
    private external fun nativeGetCandidates(): String
    private external fun nativeGetComposingLength(): Int
    private external fun nativeClearComposing()
    private external fun nativeSwitchLayout(layoutName: String)
    private external fun nativeGetSetting(section: String, key: String, defaultValue: String): String
    private external fun nativeSetSetting(section: String, key: String, value: String)
    private external fun nativeSaveSettings()
    private external fun nativeRelease()
}
