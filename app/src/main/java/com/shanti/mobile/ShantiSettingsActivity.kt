package com.shanti.mobile

import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.shanti.mobile.jni.JniBridge
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/**
 * Settings activity for ShantiMobile.
 *
 * Provides Material You preference screens for all Shanti settings.
 * Values are persisted via SharedPreferences and synced to the Rust engine
 * through JniBridge on every change (no Apply button — matches T26).
 *
 * Layout management, selection, preview, and installation live here: the
 * keyboard view itself only renders the active layout.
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
        private var manageLayoutsPreference: Preference? = null

        private val openDocument =
            registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) installLayout(uri)
            }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.settings_prefs, rootKey)
            jniBridge = JniBridge.init(requireContext())
            jniBridge.initEngine(requireContext().filesDir.toString())
            layoutManager = LayoutManager.init(requireContext())

            manageLayoutsPreference = findPreference("manage_layouts")
            layoutPreference = findPreference("layout")
            populateLayouts()
            updateManageLayoutsSummary()

            manageLayoutsPreference?.setOnPreferenceClickListener {
                showManageLayoutsDialog()
                true
            }

            findPreference<Preference>("preview_layout")?.setOnPreferenceClickListener {
                LayoutPreviewDialog.newInstance(layoutManager.currentLayout)
                    .show(parentFragmentManager, "layout_preview")
                true
            }

            findPreference<Preference>("install_layout")?.setOnPreferenceClickListener {
                openDocument.launch(arrayOf("application/json", "*/*"))
                true
            }

            findPreference<Preference>("about")?.setOnPreferenceClickListener {
                showAboutDialog()
                true
            }
        }

        override fun onResume() {
            super.onResume()
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .registerOnSharedPreferenceChangeListener(this)
            updateManageLayoutsSummary()
            syncAllSettings()
        }

        override fun onPause() {
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .unregisterOnSharedPreferenceChangeListener(this)
            super.onPause()
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            if (key.isNullOrEmpty() || key in NON_ENGINE_KEYS) return

            if (key == EnabledLayouts.PREF_KEY) {
                updateManageLayoutsSummary()
                return
            }
            if (key == ActiveLayoutResolver.PREF_ACTIVE_LAYOUT) return

            val value = sharedPreferences?.all?.get(key)?.toString().orEmpty()
            if (key == "layout" && value.isNotEmpty()) {
                layoutManager.select(value, persist = false)
                layoutPreference?.summary = layoutManager.displayName(value)
                sharedPreferences?.edit()
                    ?.putString(ActiveLayoutResolver.PREF_ACTIVE_LAYOUT, value)
                    ?.apply()
            }

            jniBridge.setSetting("general", key, value)
            jniBridge.saveSettings()
        }

        /** Push every persisted setting to the Rust engine at startup. */
        private fun syncAllSettings() {
            val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
            prefs.all.forEach { (key, value) ->
                if (key != EnabledLayouts.PREF_KEY && key != ActiveLayoutResolver.PREF_ACTIVE_LAYOUT) {
                    jniBridge.setSetting("general", key, value.toString())
                }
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

        private fun updateManageLayoutsSummary() {
            val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
            val enabled = EnabledLayouts.load(prefs)
            val allManaged = buildManagedLayoutList()
            val names = allManaged.filter { it.id in enabled }.map { it.displayName }
            val countText = "${enabled.size} enabled"
            manageLayoutsPreference?.summary = if (names.isEmpty()) {
                countText
            } else {
                "$countText: ${names.joinToString(", ")}"
            }
        }

        private fun buildManagedLayoutList(): List<ManagedLayoutInfo> {
            val catalogById = EnabledLayouts.BUNDLED_CATALOG.associateBy { it.id }
            val items = EnabledLayouts.BUNDLED_CATALOG.toMutableList()
            for (id in layoutManager.layoutIds) {
                if (id in catalogById) continue
                val lang = if (layoutManager.languageOf(id) == "ar") {
                    LayoutLanguage.ARABIC
                } else {
                    LayoutLanguage.BANGLA
                }
                val badge = if (layoutManager.isPhonetic(id)) "Phonetic" else "Fixed"
                items.add(ManagedLayoutInfo(id, layoutManager.displayName(id), lang, badge))
            }
            return items
        }

        private fun showManageLayoutsDialog() {
            val context = requireContext()
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val density = resources.displayMetrics.density
            var enabled = EnabledLayouts.load(prefs)

            val primaryColor = resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
            val primaryContainer = resolveThemeColor(com.google.android.material.R.attr.colorPrimaryContainer, 0xFFEADDFF.toInt())
            val onPrimaryContainer = resolveThemeColor(com.google.android.material.R.attr.colorOnPrimaryContainer, 0xFF21005D.toInt())
            val surfaceVariant = resolveThemeColor(com.google.android.material.R.attr.colorSurfaceContainerHigh, 0xFFECE6F0.toInt())
            val onSurfaceVariant = resolveThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val padH = (20 * density).roundToInt()
                val padV = (8 * density).roundToInt()
                setPadding(padH, padV, padH, padV)
            }

            val allItems = buildManagedLayoutList()
            for (group in LayoutLanguage.entries) {
                val groupItems = allItems.filter { it.language == group }
                if (groupItems.isEmpty()) continue

                val header = TextView(context).apply {
                    text = group.label
                    setTextColor(primaryColor)
                    setTypeface(typeface, Typeface.BOLD)
                    textSize = 13f
                    setPadding(0, (12 * density).roundToInt(), 0, (4 * density).roundToInt())
                }
                container.addView(header)

                for (item in groupItems) {
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, (6 * density).roundToInt(), 0, (6 * density).roundToInt())
                    }

                    val titleRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f,
                        )
                    }

                    val label = TextView(context).apply {
                        text = item.displayName
                        textSize = 15f
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply { marginEnd = (8 * density).roundToInt() }
                    }

                    val isPhoneticBadge = item.typeBadge == "Phonetic"
                    val badge = TextView(context).apply {
                        text = item.typeBadge
                        textSize = 11f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(if (isPhoneticBadge) onPrimaryContainer else onSurfaceVariant)
                        background = GradientDrawable().apply {
                            cornerRadius = 12f * density
                            setColor(if (isPhoneticBadge) primaryContainer else surfaceVariant)
                        }
                        val bPadH = (8 * density).roundToInt()
                        val bPadV = (2 * density).roundToInt()
                        setPadding(bPadH, bPadV, bPadH, bPadV)
                    }

                    titleRow.addView(label)
                    titleRow.addView(badge)

                    val toggle = MaterialSwitch(context).apply {
                        isChecked = item.id in enabled
                        contentDescription = "${item.displayName} (${item.typeBadge})"
                        setOnCheckedChangeListener { buttonView, isChecked ->
                            if (!isChecked && !EnabledLayouts.canDisable(enabled, item.id)) {
                                buttonView.isChecked = true
                                Toast.makeText(
                                    context,
                                    R.string.manage_layouts_min_one,
                                    Toast.LENGTH_SHORT,
                                ).show()
                                return@setOnCheckedChangeListener
                            }
                            enabled = EnabledLayouts.withToggled(enabled, item.id, isChecked)
                            enabled = EnabledLayouts.save(prefs, enabled)
                            updateManageLayoutsSummary()
                        }
                    }

                    row.addView(titleRow)
                    row.addView(toggle)
                    container.addView(row)
                }
            }

            val scroll = ScrollView(context).apply {
                addView(container)
            }

            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.pref_title_manage_layouts)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }

        private fun showAboutDialog() {
            val context = requireContext()
            val density = resources.displayMetrics.density
            val versionName = runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName
            }.getOrNull() ?: "0.1.0"

            val primaryColor = resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
            val bodyColor = resolveThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt())

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val padH = (20 * density).roundToInt()
                val padV = (12 * density).roundToInt()
                setPadding(padH, padV, padH, padV)
            }

            fun addSectionHeader(title: String) {
                val tv = TextView(context).apply {
                    text = title
                    setTextColor(primaryColor)
                    setTypeface(typeface, Typeface.BOLD)
                    textSize = 14f
                    setPadding(0, (12 * density).roundToInt(), 0, (4 * density).roundToInt())
                }
                container.addView(tv)
            }

            fun addBodyText(content: String) {
                val tv = TextView(context).apply {
                    text = content
                    setTextColor(bodyColor)
                    textSize = 13f
                    setLineSpacing(2f * density, 1.0f)
                    Linkify.addLinks(this, Linkify.WEB_URLS)
                    movementMethod = LinkMovementMethod.getInstance()
                }
                container.addView(tv)
            }

            addBodyText("ShantiMobile v$versionName\nOffline Bangla, English, and Arabic keyboard powered by Rust.")

            addSectionHeader("Repositories")
            addBodyText(
                LayoutCredits.UPSTREAM_REPOS.joinToString("\n") { "${it.name}: ${it.url}" },
            )

            addSectionHeader("Bundled Layout Credits (10 Layouts)")
            addBodyText(
                LayoutCredits.BUNDLED_LAYOUTS.joinToString("\n\n") {
                    "${it.name}\nSource: ${it.source}\nLicense: ${it.license}\n${it.url}"
                },
            )

            addSectionHeader("Dictionaries & Font")
            addBodyText(
                LayoutCredits.DICTIONARIES_AND_FONTS.joinToString("\n\n") {
                    "${it.name}\nSource: ${it.source}\nLicense: ${it.license}\n${it.url}"
                },
            )

            addSectionHeader("Licenses")
            addBodyText(LayoutCredits.LICENSE_SUMMARY)

            addSectionHeader("Privacy Policy (Offline)")
            addBodyText(LayoutCredits.PRIVACY_POLICY)

            val scroll = ScrollView(context).apply {
                addView(container)
            }

            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.about_title)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .show()
        }

        private fun resolveThemeColor(attr: Int, fallback: Int): Int {
            val typed = TypedValue()
            return if (requireContext().theme.resolveAttribute(attr, typed, true)) {
                typed.data
            } else {
                fallback
            }
        }

        /**
         * Validate a user-picked JSON file and copy it into internal storage.
         * Accepts fixed layouts as well as custom Arabic/Kyo (`kyo` /
         * `language: "ar"`) `.json` layouts; non-Arabic phonetic layouts are
         * rejected because Bangla transliteration rules are bundled.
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
            val language = obj.optString("language")
                .ifEmpty { info?.optString("language").orEmpty() }
                .lowercase()
            val name = metadata?.optString("name").orEmpty()
                .ifBlank { obj.optString("name") }
            val layoutMap = obj.optJSONObject("layout")

            val isPhonetic = type == "transliteration" || type == "phonetic"
            val isArabicKyo = language == "ar" || name.contains("kyo", ignoreCase = true)

            if (isPhonetic && !isArabicKyo) {
                return fail(R.string.layout_install_phonetic)
            }

            if (layoutMap == null || layoutMap.length() == 0 || name.isBlank()) {
                return fail(R.string.layout_install_invalid)
            }

            if (isPhonetic) {
                val patterns = layoutMap.optJSONArray("patterns")
                if (patterns == null || patterns.length() == 0) {
                    return fail(R.string.layout_install_invalid)
                }
            }

            val id = LayoutIds.unique(LayoutIds.fromDisplayName(name), layoutManager.layoutIds.toSet())
            if (!isPhonetic && !jniBridge.loadLayout(id, json)) {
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
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val updatedEnabled = EnabledLayouts.load(prefs) + id
            EnabledLayouts.save(prefs, updatedEnabled)
            layoutManager.select(id, persist = true)
            populateLayouts()
            updateManageLayoutsSummary()
            Toast.makeText(context, R.string.layout_install_success, Toast.LENGTH_SHORT).show()
        }

        private fun fail(messageRes: Int) {
            Toast.makeText(requireContext(), messageRes, Toast.LENGTH_SHORT).show()
        }

        companion object {
            private val NON_ENGINE_KEYS = setOf(
                "manage_layouts",
                "preview_layout",
                "install_layout",
                "about",
                "check_data",
            )
        }
    }
}
