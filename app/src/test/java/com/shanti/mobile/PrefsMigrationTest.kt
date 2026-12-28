package com.shanti.mobile

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsMigrationTest {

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
    fun migratesLegacyFalseFlagsAndSetsSchemaVersion() {
        val prefs = FakeSharedPreferences()
        prefs.edit()
            .putBoolean("auto_vowel_form", false)
            .putBoolean("auto_chandra_position", false)
            .apply()

        PrefsMigration.migrateIfNeeded(prefs)

        assertTrue(prefs.getBoolean("auto_vowel_form", false))
        assertTrue(prefs.getBoolean("auto_chandra_position", false))
        assertEquals(
            PrefsMigration.CURRENT_SCHEMA_VERSION,
            prefs.getInt(PrefsMigration.PREF_SCHEMA_VERSION, 0),
        )
    }

    @Test
    fun migrationIsIdempotentAfterCurrentSchemaVersion() {
        val prefs = FakeSharedPreferences()
        PrefsMigration.migrateIfNeeded(prefs)

        // User explicitly turns flags off after migration has already run.
        prefs.edit()
            .putBoolean("auto_vowel_form", false)
            .putBoolean("auto_chandra_position", false)
            .apply()

        PrefsMigration.migrateIfNeeded(prefs)

        assertFalse(prefs.getBoolean("auto_vowel_form", true))
        assertFalse(prefs.getBoolean("auto_chandra_position", true))
        assertEquals(
            PrefsMigration.CURRENT_SCHEMA_VERSION,
            prefs.getInt(PrefsMigration.PREF_SCHEMA_VERSION, 0),
        )
    }
}
