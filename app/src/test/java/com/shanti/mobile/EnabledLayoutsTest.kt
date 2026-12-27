package com.shanti.mobile

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnabledLayoutsTest {

    private class FakeSharedPreferences : SharedPreferences {
        val store = mutableMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = store.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = store[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            val v = store[key] as? Set<String>
            return v?.toMutableSet() ?: defValues
        }
        override fun getInt(key: String?, defValue: Int): Int = store[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = store[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = store[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = store[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = store.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = mutableMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }
            override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) store.clear()
                for ((k, v) in pending) {
                    if (v == null) store.remove(k) else store[k] = v
                }
            }
        }
    }

    @Test
    fun defaultsIncludeAvroProbhatEnglishOnly() {
        val prefs = FakeSharedPreferences()
        val enabled = EnabledLayouts.load(prefs)
        assertEquals(setOf("avrophonetic", "Probhat", "en_qwerty"), enabled)
        assertFalse("kyo" in enabled)
        assertFalse("Arabic_Standard" in enabled)
        assertFalse("khipro" in enabled)
    }

    @Test
    fun saveAndLoadRoundTripAndEnforceMinOneGuardrail() {
        val prefs = FakeSharedPreferences()
        EnabledLayouts.save(prefs, setOf("kyo"))
        assertEquals(setOf("kyo"), EnabledLayouts.load(prefs))

        // Attempting to save an empty set keeps the last enabled layout.
        val savedAfterEmpty = EnabledLayouts.save(prefs, emptySet())
        assertEquals(setOf("kyo"), savedAfterEmpty)
        assertEquals(setOf("kyo"), EnabledLayouts.load(prefs))
    }

    @Test
    fun toggleRespectsMinOneGuardrail() {
        val single = setOf("avrophonetic")
        assertFalse(EnabledLayouts.canDisable(single, "avrophonetic"))
        assertEquals(single, EnabledLayouts.withToggled(single, "avrophonetic", enable = false))

        val pair = EnabledLayouts.withToggled(single, "kyo", enable = true)
        assertEquals(setOf("avrophonetic", "kyo"), pair)
        assertTrue(EnabledLayouts.canDisable(pair, "avrophonetic"))
        assertEquals(setOf("kyo"), EnabledLayouts.withToggled(pair, "avrophonetic", enable = false))
    }

    @Test
    fun filterCycleListPreservesOrderAndExcludesDisabled() {
        val allIds = listOf(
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
            "en_qwerty",
        )
        val filtered = EnabledLayouts.filterCycleList(allIds, EnabledLayouts.DEFAULT_ENABLED)
        assertEquals(listOf("avrophonetic", "Probhat", "en_qwerty"), filtered)

        val withArabic = EnabledLayouts.filterCycleList(allIds, setOf("avrophonetic", "kyo", "Arabic_Standard"))
        assertEquals(listOf("avrophonetic", "kyo", "Arabic_Standard"), withArabic)

        // Empty enabled set falls back safely instead of returning empty list.
        val fallback = EnabledLayouts.filterCycleList(allIds, emptySet())
        assertEquals(listOf("avrophonetic", "Probhat", "en_qwerty"), fallback)
    }
}
