package com.shanti.mobile.jni

import android.content.Context
import android.view.inputmethod.InputConnection
import com.shanti.mobile.KeyResult
import com.shanti.mobile.uniffi.FfiKeyMode
import com.shanti.mobile.uniffi.FfiKeyResult
import com.shanti.mobile.uniffi.FfiVirtualKey
import com.shanti.mobile.uniffi.ShantiEngine

/**
 * Bridge between the Kotlin IME service and the Rust Shanti engine.
 *
 * The Rust engine (`shanti-core`) is pure Rust with no Android/FFI dependencies.
 * All FFI bindings are generated via Mozilla UniFFI in `crates/shanti-uniffi`,
 * producing `com.shanti.mobile.uniffi.ShantiEngine` backed by `libshanti_uniffi.so`.
 */
class JniBridge private constructor(private val context: Context) {

    private var inputConnection: InputConnection? = null
    private var engine: ShantiEngine? = null

    companion object {
        @Volatile private var instance: JniBridge? = null

        fun init(context: Context): JniBridge {
            return instance ?: synchronized(this) {
                instance ?: JniBridge(context.applicationContext).also { instance = it }
            }
        }
    }

    @Synchronized
    fun initEngine(filesDir: String) {
        if (engine != null) return
        engine = try {
            ShantiEngine(filesDir)
        } catch (_: UnsatisfiedLinkError) {
            null
        }
    }

    fun loadLayout(layoutName: String, json: String): Boolean {
        val eng = engine ?: return false
        return try {
            eng.loadLayout(layoutName, json)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun setDictionary(words: List<String>) {
        val eng = engine ?: return
        try {
            eng.setDictionary(words)
        } catch (_: Exception) {
        }
    }

    fun setArabicDictionary(words: List<String>) {
        val eng = engine ?: return
        try {
            eng.setArabicDictionary(words)
        } catch (_: Exception) {
        }
    }

    fun setInputConnection(ic: InputConnection?) {
        inputConnection = ic
    }

    fun keyDown(keyType: String, char: Char? = null): KeyResult {
        val eng = engine ?: return KeyResult(KeyResult.NONE, "")
        val vk = when (keyType) {
            "backspace" -> FfiVirtualKey.BackSpace
            "return" -> FfiVirtualKey.Return
            "space" -> FfiVirtualKey.Space
            "char" -> {
                val ch = char ?: return KeyResult(KeyResult.NONE, "")
                FfiVirtualKey.Char(ch.code.toUInt())
            }
            else -> return KeyResult(KeyResult.NONE, "")
        }
        return try {
            eng.keyDown(vk).toKeyResult()
        } catch (_: Exception) {
            KeyResult(KeyResult.NONE, "")
        }
    }

    fun pushFixedText(text: String): KeyResult {
        val eng = engine ?: return KeyResult(KeyResult.NONE, "")
        return try {
            eng.pushFixedText(text).toKeyResult()
        } catch (_: Exception) {
            KeyResult(KeyResult.NONE, "")
        }
    }

    private fun FfiKeyResult.toKeyResult(): KeyResult = when (this) {
        is FfiKeyResult.Commit -> KeyResult(KeyResult.COMMIT, text)
        is FfiKeyResult.Compose -> KeyResult(KeyResult.COMPOSE, text)
        is FfiKeyResult.ClearCompose -> KeyResult(KeyResult.CLEAR, "")
        is FfiKeyResult.None -> KeyResult(KeyResult.NONE, "")
    }

    fun setComposingText(text: String) {
        inputConnection?.setComposingText(text, 1)
    }

    fun finishComposing() {
        inputConnection?.finishComposingText()
    }

    fun layoutOutput(layoutName: String, keyName: String, altGr: Boolean): String {
        val eng = engine ?: return ""
        val mode = if (altGr) FfiKeyMode.ALT_GR else FfiKeyMode.NORMAL
        return try {
            eng.layoutOutput(layoutName, keyName, mode) ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    fun getComposing(): String {
        val eng = engine ?: return ""
        return try {
            eng.state().composing
        } catch (_: Exception) {
            ""
        }
    }

    fun getCandidates(): List<String> {
        val eng = engine ?: return emptyList()
        return try {
            eng.state().candidates.map { it.text }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clearComposing() {
        val eng = engine ?: return
        try {
            eng.resetComposing()
        } catch (_: Exception) {
        }
    }

    fun commitText(text: String) {
        val ic = inputConnection ?: return
        ic.commitText(text, 1)
    }

    fun switchLayout(layoutName: String): Boolean {
        val eng = engine ?: return false
        return try {
            eng.switchLayout(layoutName)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getSetting(section: String, key: String, defaultValue: String): String {
        val eng = engine ?: return defaultValue
        return try {
            eng.getSetting(section, key, defaultValue)
        } catch (_: Exception) {
            defaultValue
        }
    }

    fun setSetting(section: String, key: String, value: String) {
        val eng = engine ?: return
        try {
            eng.setSetting(section, key, value)
        } catch (_: Exception) {
        }
    }

    fun saveSettings() {
        val eng = engine ?: return
        try {
            eng.saveSettings()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun release() {
        engine?.close()
        engine = null
        inputConnection = null
    }
}
