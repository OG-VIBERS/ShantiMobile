package com.shanti.mobile

import android.content.SharedPreferences

/**
 * One-time SharedPreferences schema migrations on app upgrade.
 */
object PrefsMigration {

    const val PREF_SCHEMA_VERSION = "prefs_schema_version"
    const val CURRENT_SCHEMA_VERSION = 1

    fun migrateIfNeeded(prefs: SharedPreferences) {
        val version = prefs.getInt(PREF_SCHEMA_VERSION, 0)
        if (version >= CURRENT_SCHEMA_VERSION) return

        prefs.edit()
            .putBoolean("auto_vowel_form", true)
            .putBoolean("auto_chandra_position", true)
            .putInt(PREF_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .apply()
    }
}
