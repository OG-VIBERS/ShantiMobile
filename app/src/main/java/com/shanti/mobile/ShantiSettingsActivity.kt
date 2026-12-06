package com.shanti.mobile

import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.shanti.mobile.jni.JniBridge
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Settings activity for ShantiMobile.
 *
 * Provides Material You preference screens for all Shanti settings.
 * Values are persisted via SharedPreferences and synced to the Rust engine
 * through JniBridge on every change (no Apply button — matches T26).
 *
 * Layout selection, preview, and installation live here: the keyboard view
 * itself only renders the active layout.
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
        private lateinit var layoutManager: LayoutManager
        private var layoutPreference: ListPreference? = null

        private val openDocument =
            registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) installLayout(uri)
            }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.settings_prefs, rootKey)
            jniBridge = JniBridge.init(requireContext())
            jniBridge.initEngine(requireContext().filesDir.toString())
            layoutManager = LayoutManager.init(requireContext())

            layoutPreference = findPreference("layout")
            populateLayouts()

            findPreference<Preference>("preview_layout")?.setOnPreferenceClickListener {
                LayoutPreviewDialog.newInstance(layoutManager.currentLayout)
                    .show(parentFragmentManager, "layout_preview")
                true
            }

            findPreference<Preference>("install_layout")?.setOnPreferenceClickListener {
                openDocument.launch(arrayOf("application/json", "*/*"))
                true
            }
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
            if (key == "preview_layout" || key == "install_layout") return

            if (key == "layout") {
                val value = sharedPreferences?.getString(key, null) ?: return
                layoutManager.select(value, persist = false)
                layoutPreference?.summary = layoutManager.displayName(value)
            }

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

        /** Fill the layout list from bundled and installed layout files. */
        private fun populateLayouts() {
            val pref = layoutPreference ?: return
            val ids = layoutManager.layoutIds
            pref.entryValues = ids.toTypedArray()
            pref.entries = ids.map { layoutManager.displayName(it) }.toTypedArray()
            val current = layoutManager.currentLayout
            if (current in ids) pref.value = current
            pref.summary = layoutManager.displayName(pref.value ?: current)
        }

        /**
         * Validate a user-picked JSON file and copy it into internal storage.
         * Only fixed layouts are accepted; transliteration/phonetic layouts are
         * already bundled and would not survive the fixed-layout key lookup.
         */
        private fun installLayout(uri: Uri) {
            val context = requireContext()
            val json = try {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (_: Exception) {
                null
            }
            if (json.isNullOrBlank()) return fail(R.string.layout_install_invalid)

            val obj = try {
                JSONObject(json)
            } catch (_: Exception) {
                return fail(R.string.layout_install_invalid)
            }

            val info = obj.optJSONObject("info")
            val metadata = info?.optJSONObject("layout")
            val type = info?.optString("type").orEmpty()
                .ifEmpty { obj.optString("type") }
                .lowercase()
            if (type == "transliteration" || type == "phonetic") {
                return fail(R.string.layout_install_phonetic)
            }

            val layoutMap = obj.optJSONObject("layout")
            val name = metadata?.optString("name").orEmpty()
            if (layoutMap == null || layoutMap.length() == 0 || name.isBlank()) {
                return fail(R.string.layout_install_invalid)
            }

            val id = LayoutIds.unique(LayoutIds.fromDisplayName(name), layoutManager.layoutIds.toSet())
            if (!jniBridge.loadLayout(id, json)) {
                return fail(R.string.layout_install_invalid)
            }

            try {
                val dir = File(context.filesDir, "shanti-keyboard/layouts")
                if (!dir.exists() && !dir.mkdirs()) throw IOException("cannot create layout dir")
                val target = File(dir, "$id.json")
                val temp = File(dir, "$id.json.tmp")
                temp.writeText(json)
                if (!temp.renameTo(target)) {
                    temp.delete()
                    throw IOException("cannot replace layout file")
                }
            } catch (_: Exception) {
                return fail(R.string.layout_install_invalid)
            }

            layoutManager.refresh()
            layoutManager.select(id, persist = true)
            populateLayouts()
            Toast.makeText(context, R.string.layout_install_success, Toast.LENGTH_SHORT).show()
        }

        private fun fail(messageRes: Int) {
            Toast.makeText(requireContext(), messageRes, Toast.LENGTH_SHORT).show()
        }
    }
}
