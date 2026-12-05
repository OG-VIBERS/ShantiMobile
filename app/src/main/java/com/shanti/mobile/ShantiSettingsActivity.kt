package com.shanti.mobile

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.shanti.mobile.jni.JniBridge

/**
 * Settings activity for ShantiMobile.
 *
 * Provides Material You preference screens for all Shanti settings.
 * Values are persisted via SharedPreferences and synced to the Rust engine
 * through JniBridge on every change (no Apply button — matches T26).
 */
class ShantiSettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        supportFragmentManager
            .beginTransaction()
            .replace(android.R.id.content, ShantiSettingsFragment())
            .commit()
    }

    class ShantiSettingsFragment : PreferenceFragmentCompat(),
        SharedPreferences.OnSharedPreferenceChangeListener {

        private lateinit var jniBridge: JniBridge

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.settings_prefs, rootKey)
            jniBridge = JniBridge.init(requireContext())
        }

        override fun onResume() {
            super.onResume()
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .registerOnSharedPreferenceChangeListener(this)
            syncAllSettings()
        }

        override fun onPause() {
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .unregisterOnSharedPreferenceChangeListener(this)
            super.onPause()
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            val value = sharedPreferences?.getString(key ?: "", "").orEmpty()
            jniBridge.setSetting("general", key ?: "", value)
            jniBridge.saveSettings()
        }

        /** Push every persisted setting to the Rust engine at startup. */
        private fun syncAllSettings() {
            val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
            prefs.all.forEach { (key, value) ->
                jniBridge.setSetting("general", key, value.toString())
            }
            jniBridge.saveSettings()
        }

        companion object {
            @JvmStatic
            fun saveSetting(context: Context, key: String, value: String) {
                PreferenceManager.getDefaultSharedPreferences(context)
                    .edit()
                    .putString(key, value)
                    .apply()
            }

            @JvmStatic
            fun getSetting(context: Context, key: String, defaultValue: String): String {
                return PreferenceManager.getDefaultSharedPreferences(context)
                    .getString(key, defaultValue)
                    ?: defaultValue
            }
        }
    }
}
