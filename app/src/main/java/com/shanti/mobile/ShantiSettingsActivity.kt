package com.shanti.mobile

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.DynamicColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.shanti.mobile.jni.JniBridge
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.SequenceInputStream
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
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

    private var containerId: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DynamicColors.applyToActivityIfAvailable(this)
        containerId = savedInstanceState?.getInt(KEY_CONTAINER_ID) ?: View.generateViewId()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val toolbar = MaterialToolbar(this).apply {
            title = getString(R.string.settings_name)
            setNavigationIcon(R.drawable.ic_arrow_back)
            navigationContentDescription = getString(R.string.settings_navigate_back)
            setNavigationOnClickListener { finish() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        val fragmentContainer = FrameLayout(this).apply {
            id = containerId
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }
        root.addView(toolbar)
        root.addView(fragmentContainer)

        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val sysBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(sysBars.left, sysBars.top, sysBars.right, sysBars.bottom)
            insets
        }

        setContentView(root)
        ViewCompat.requestApplyInsets(root)

        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !isNight
        controller.isAppearanceLightNavigationBars = !isNight

        if (savedInstanceState == null) {
            val fragment = ShantiSettingsFragment().apply {
                val section = intent?.getStringExtra(EXTRA_OPEN_SECTION)
                if (!section.isNullOrEmpty()) {
                    arguments = Bundle().apply { putString(EXTRA_OPEN_SECTION, section) }
                }
            }
            supportFragmentManager
                .beginTransaction()
                .replace(containerId, fragment)
                .commit()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_CONTAINER_ID, containerId)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getStringExtra(EXTRA_OPEN_SECTION) == SECTION_WHISPER_MODELS) {
            val fragment = supportFragmentManager.findFragmentById(containerId) as? ShantiSettingsFragment
            fragment?.openWhisperModelsSection()
        }
    }

    companion object {
        const val EXTRA_OPEN_SECTION = "open_section"
        const val SECTION_WHISPER_MODELS = "whisper_models"
        private const val KEY_CONTAINER_ID = "settings_container_id"
    }

    class ShantiSettingsFragment : PreferenceFragmentCompat(),
        SharedPreferences.OnSharedPreferenceChangeListener {

        private lateinit var jniBridge: JniBridge
        private lateinit var layoutManager: LayoutManager
        private lateinit var whisperModelManager: WhisperModelManager
        private var layoutPreference: ListPreference? = null
        private var manageLayoutsPreference: Preference? = null
        private var whisperModelPreference: ListPreference? = null
        private var manageWhisperModelsPreference: Preference? = null

        private var customLayoutsDialogRefresh: (() -> Unit)? = null
        private var customLayoutsStatusView: TextView? = null
        private var whisperModelsDialogRefresh: (() -> Unit)? = null
        private var whisperModelsStatusView: TextView? = null
        private val importExecutor: ExecutorService = Executors.newSingleThreadExecutor()

        private val openDocument =
            registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) installLayout(uri)
            }

        private val openWhisperModelDocument =
            registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) importWhisperModel(uri)
            }

        private val requestAudioPermission =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                whisperModelsDialogRefresh?.invoke()
                if (!granted && isAdded) {
                    Toast.makeText(
                        requireContext(),
                        R.string.whisper_mic_denied_toast,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }

        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
            PrefsMigration.migrateIfNeeded(prefs)

            setPreferencesFromResource(R.xml.settings_prefs, rootKey)
            jniBridge = JniBridge.init(requireContext())
            jniBridge.initEngine(requireContext().filesDir.toString())
            layoutManager = LayoutManager.init(requireContext())
            whisperModelManager = WhisperModelManager(requireContext().noBackupFilesDir)

            manageLayoutsPreference = findPreference("manage_layouts")
            layoutPreference = findPreference("layout")
            whisperModelPreference = findPreference("whisper_model")
            manageWhisperModelsPreference = findPreference("manage_whisper_models")

            populateLayouts()
            updateManageLayoutsSummary()
            updateWhisperModelsSummary()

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
                showCustomLayoutsDialog()
                true
            }

            manageWhisperModelsPreference?.setOnPreferenceClickListener {
                showWhisperModelsDialog()
                true
            }

            findPreference<Preference>("about")?.setOnPreferenceClickListener {
                showAboutDialog()
                true
            }

            if (arguments?.getString(EXTRA_OPEN_SECTION) == SECTION_WHISPER_MODELS) {
                arguments?.remove(EXTRA_OPEN_SECTION)
                openWhisperModelsSection()
            }
        }

        fun openWhisperModelsSection() {
            if (!isAdded) return
            view?.post {
                if (isAdded) showWhisperModelsDialog()
            } ?: showWhisperModelsDialog()
        }

        override fun onResume() {
            super.onResume()
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .registerOnSharedPreferenceChangeListener(this)
            updateManageLayoutsSummary()
            updateWhisperModelsSummary()
            syncAllSettings()
        }

        override fun onPause() {
            PreferenceManager.getDefaultSharedPreferences(requireContext())
                .unregisterOnSharedPreferenceChangeListener(this)
            super.onPause()
        }

        override fun onDestroy() {
            importExecutor.shutdownNow()
            super.onDestroy()
        }

        override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
            if (key.isNullOrEmpty() || key in NON_ENGINE_KEYS) return

            if (key == EnabledLayouts.PREF_KEY) {
                updateManageLayoutsSummary()
                return
            }
            if (key == ActiveLayoutResolver.PREF_ACTIVE_LAYOUT ||
                key == PrefsMigration.PREF_SCHEMA_VERSION
            ) {
                return
            }
            if (key == "whisper_model") {
                updateWhisperModelsSummary()
            }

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
                if (key !in NON_ENGINE_KEYS &&
                    key != EnabledLayouts.PREF_KEY &&
                    key != ActiveLayoutResolver.PREF_ACTIVE_LAYOUT &&
                    key != PrefsMigration.PREF_SCHEMA_VERSION
                ) {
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

        private fun updateWhisperModelsSummary() {
            if (!::whisperModelManager.isInitialized) return
            val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
            val preferred = WhisperModel.fromId(
                prefs.getString("whisper_model", WhisperModel.SMALL.id),
            ) ?: WhisperModel.SMALL
            val installedEntries = whisperModelManager.listInstalledEntries()
            val activeFile = whisperModelManager.resolveActiveModelFile(preferred)
            val activeLabel = activeFile?.let { file ->
                WhisperModel.fromFileName(file.name)?.displayName ?: file.name
            }

            manageWhisperModelsPreference?.summary = if (installedEntries.isEmpty()) {
                "No offline model installed - tap to download or import"
            } else {
                "${installedEntries.size} installed - active: $activeLabel"
            }
            whisperModelPreference?.summary = preferred.displayLabel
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
                    val badgeBg = if (isPhoneticBadge) primaryContainer else surfaceVariant
                    val badgeFg = ContrastColors.ensureContrast(
                        if (isPhoneticBadge) onPrimaryContainer else onSurfaceVariant,
                        badgeBg,
                    )
                    val badge = TextView(context).apply {
                        text = item.typeBadge
                        textSize = 11f
                        setTypeface(typeface, Typeface.BOLD)
                        setTextColor(badgeFg)
                        background = GradientDrawable().apply {
                            cornerRadius = 12f * density
                            setColor(badgeBg)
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

        private fun showCustomLayoutsDialog() {
            val context = requireContext()
            val density = resources.displayMetrics.density
            val dialogBg = dialogBackgroundColor()
            val primaryColor = ContrastColors.ensureContrast(
                resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt()),
                dialogBg,
            )
            val buttonBg = resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
            val buttonFg = ContrastColors.ensureContrast(
                resolveThemeColor(com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF.toInt()),
                buttonBg,
            )
            val bodyColor = ContrastColors.ensureContrast(
                resolveThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt()),
                dialogBg,
            )

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val padH = (20 * density).roundToInt()
                val padV = (12 * density).roundToInt()
                setPadding(padH, padV, padH, padV)
            }

            val description = TextView(context).apply {
                text = getString(R.string.layout_import_description)
                setTextColor(bodyColor)
                textSize = 13f
                setPadding(0, 0, 0, (12 * density).roundToInt())
            }
            container.addView(description)

            val importButton = MaterialButton(context).apply {
                text = getString(R.string.layout_import_button)
                backgroundTintList = ColorStateList.valueOf(buttonBg)
                setTextColor(buttonFg)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setOnClickListener {
                    openDocument.launch(
                        arrayOf(
                            "application/json",
                            "text/plain",
                            "application/octet-stream",
                            "*/*",
                        ),
                    )
                }
            }
            container.addView(importButton)

            val statusView = TextView(context).apply {
                textSize = 13f
                visibility = View.GONE
                setPadding(0, (8 * density).roundToInt(), 0, (4 * density).roundToInt())
            }
            customLayoutsStatusView = statusView
            container.addView(statusView)

            val installedHeader = TextView(context).apply {
                text = getString(R.string.layout_import_installed_header)
                setTextColor(primaryColor)
                setTypeface(typeface, Typeface.BOLD)
                textSize = 13f
                setPadding(0, (16 * density).roundToInt(), 0, (6 * density).roundToInt())
            }
            container.addView(installedHeader)

            val listContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            container.addView(listContainer)

            fun renderInstalledList() {
                listContainer.removeAllViews()
                val dir = File(context.filesDir, "shanti-keyboard/layouts")
                val files = dir.listFiles { file -> file.isFile && file.name.endsWith(".json") }
                    ?.sortedBy { it.name.lowercase(Locale.ROOT) }
                    .orEmpty()

                if (files.isEmpty()) {
                    val emptyView = TextView(context).apply {
                        text = getString(R.string.layout_import_none_installed)
                        setTextColor(bodyColor)
                        textSize = 13f
                        setPadding(0, (4 * density).roundToInt(), 0, (4 * density).roundToInt())
                    }
                    listContainer.addView(emptyView)
                    return
                }

                for (file in files) {
                    val id = file.nameWithoutExtension
                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, (6 * density).roundToInt(), 0, (6 * density).roundToInt())
                    }

                    val textColumn = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f,
                        ).apply { marginEnd = (8 * density).roundToInt() }
                    }

                    val titleView = TextView(context).apply {
                        text = layoutManager.displayName(id)
                        textSize = 15f
                    }
                    val subtitleView = TextView(context).apply {
                        text = file.name
                        textSize = 12f
                        setTextColor(bodyColor)
                    }
                    textColumn.addView(titleView)
                    textColumn.addView(subtitleView)

                    val removeButton = MaterialButton(
                        context,
                        null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle,
                    ).apply {
                        text = getString(R.string.layout_remove_button)
                        setTextColor(primaryColor)
                        setOnClickListener {
                            removeCustomLayout(id, file)
                            renderInstalledList()
                        }
                    }

                    row.addView(textColumn)
                    row.addView(removeButton)
                    listContainer.addView(row)
                }
            }

            customLayoutsDialogRefresh = ::renderInstalledList
            renderInstalledList()

            val scroll = ScrollView(context).apply {
                addView(container)
            }

            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.layout_import_title)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .setOnDismissListener {
                    customLayoutsDialogRefresh = null
                    customLayoutsStatusView = null
                }
                .show()
        }

        private fun showWhisperModelsDialog() {
            val context = requireContext()
            val density = resources.displayMetrics.density
            val dialogBg = dialogBackgroundColor()
            val buttonBg = resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt())
            val buttonFg = ContrastColors.ensureContrast(
                resolveThemeColor(com.google.android.material.R.attr.colorOnPrimary, 0xFFFFFFFF.toInt()),
                buttonBg,
            )
            val primaryColor = ContrastColors.ensureContrast(buttonBg, dialogBg)
            val titleColor = ContrastColors.ensureContrast(
                resolveThemeColor(com.google.android.material.R.attr.colorOnSurface, 0xFF1D1B20.toInt()),
                dialogBg,
            )
            val bodyColor = ContrastColors.ensureContrast(
                resolveThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFF49454F.toInt()),
                dialogBg,
            )
            val errorColor = ContrastColors.ensureContrast(
                resolveThemeColor(com.google.android.material.R.attr.colorError, 0xFFB3261E.toInt()),
                dialogBg,
            )

            val container = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                val padH = (20 * density).roundToInt()
                val padV = (12 * density).roundToInt()
                setPadding(padH, padV, padH, padV)
            }

            val dynamicArea = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            container.addView(dynamicArea)

            val statusView = TextView(context).apply {
                textSize = 13f
                setTextColor(primaryColor)
                visibility = View.GONE
                setPadding(0, (8 * density).roundToInt(), 0, (4 * density).roundToInt())
            }
            whisperModelsStatusView = statusView
            container.addView(statusView)

            fun renderModelsContent() {
                dynamicArea.removeAllViews()
                val prefs = PreferenceManager.getDefaultSharedPreferences(context)
                val preferredModel = WhisperModel.fromId(
                    prefs.getString("whisper_model", WhisperModel.SMALL.id),
                ) ?: WhisperModel.SMALL
                val activeFile = whisperModelManager.resolveActiveModelFile(preferredModel)

                // 1. Microphone permission status + Grant button
                val micGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO,
                ) == PackageManager.PERMISSION_GRANTED

                val micStatus = TextView(context).apply {
                    text = getString(
                        if (micGranted) R.string.whisper_mic_granted else R.string.whisper_mic_not_granted,
                    )
                    textSize = 13f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(if (micGranted) primaryColor else errorColor)
                    setPadding(0, 0, 0, (6 * density).roundToInt())
                }
                dynamicArea.addView(micStatus)

                if (!micGranted) {
                    val grantBtn = MaterialButton(context).apply {
                        text = getString(R.string.whisper_mic_grant_button)
                        backgroundTintList = ColorStateList.valueOf(buttonBg)
                        setTextColor(buttonFg)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply { bottomMargin = (10 * density).roundToInt() }
                        setOnClickListener {
                            requestAudioPermission.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    dynamicArea.addView(grantBtn)
                }

                // 2. Offline note + prominent Import .bin model button
                val offlineNote = TextView(context).apply {
                    text = getString(R.string.whisper_models_offline_note)
                    setTextColor(bodyColor)
                    textSize = 13f
                    setPadding(0, (4 * density).roundToInt(), 0, (10 * density).roundToInt())
                }
                dynamicArea.addView(offlineNote)

                val importBtn = MaterialButton(context).apply {
                    text = getString(R.string.whisper_import_bin_button)
                    backgroundTintList = ColorStateList.valueOf(buttonBg)
                    setTextColor(buttonFg)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { bottomMargin = (12 * density).roundToInt() }
                    setOnClickListener {
                        openWhisperModelDocument.launch(arrayOf("*/*"))
                    }
                }
                dynamicArea.addView(importBtn)

                // 3. Catalog models (Tiny, Base, Small)
                for (model in WhisperModel.entries) {
                    val modelFile = whisperModelManager.modelFile(model)
                    val installed = modelFile.isFile
                    val isActive = installed && activeFile?.name == model.fileName

                    val row = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(0, (8 * density).roundToInt(), 0, (8 * density).roundToInt())
                    }

                    val titleView = TextView(context).apply {
                        text = model.displayLabel
                        textSize = 15f
                        setTextColor(titleColor)
                        setTypeface(typeface, Typeface.BOLD)
                    }
                    row.addView(titleView)

                    val subLine = TextView(context).apply {
                        text = if (installed) {
                            val sizeLabel = formatFileSize(modelFile.length())
                            if (isActive) {
                                "${model.fileName} ($sizeLabel) - ${getString(R.string.whisper_model_active)}"
                            } else {
                                "${model.fileName} ($sizeLabel)"
                            }
                        } else {
                            model.fileName
                        }
                        setTextColor(if (isActive) primaryColor else bodyColor)
                        textSize = 12f
                        setPadding(0, (2 * density).roundToInt(), 0, (6 * density).roundToInt())
                    }
                    row.addView(subLine)

                    val actionsRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.START
                    }

                    if (installed) {
                        val selectBtn = MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle,
                        ).apply {
                            text = getString(
                                if (isActive) R.string.whisper_model_active else R.string.whisper_model_select,
                            )
                            isEnabled = !isActive
                            setTextColor(if (isActive) bodyColor else primaryColor)
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                            ).apply { marginEnd = (8 * density).roundToInt() }
                            setOnClickListener {
                                prefs.edit().putString("whisper_model", model.id).apply()
                                whisperModelPreference?.value = model.id
                                updateWhisperModelsSummary()
                                renderModelsContent()
                            }
                        }
                        val deleteBtn = MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle,
                        ).apply {
                            text = getString(R.string.whisper_model_delete)
                            setTextColor(errorColor)
                            setOnClickListener {
                                whisperModelManager.deleteModel(model)
                                updateWhisperModelsSummary()
                                renderModelsContent()
                                Toast.makeText(
                                    context,
                                    R.string.whisper_model_deleted,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                        actionsRow.addView(selectBtn)
                        actionsRow.addView(deleteBtn)
                    } else {
                        val downloadLinkBtn = MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle,
                        ).apply {
                            text = getString(R.string.whisper_download_link)
                            setTextColor(primaryColor)
                            setOnClickListener {
                                openBrowserUrl(model.downloadUrl)
                            }
                        }
                        actionsRow.addView(downloadLinkBtn)
                    }

                    row.addView(actionsRow)
                    dynamicArea.addView(row)
                }

                // 4. Browse all models link
                val browseBtn = MaterialButton(
                    context,
                    null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle,
                ).apply {
                    text = getString(R.string.whisper_browse_all_models)
                    setTextColor(primaryColor)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = (8 * density).roundToInt() }
                    setOnClickListener {
                        openBrowserUrl(WhisperModel.BROWSE_MODELS_URL)
                    }
                }
                dynamicArea.addView(browseBtn)

                // 5. Custom imported .bin files
                val customEntries = whisperModelManager.listInstalledEntries().filter { it.variant == null }
                if (customEntries.isNotEmpty()) {
                    val customHeader = TextView(context).apply {
                        text = getString(R.string.whisper_custom_models_header)
                        setTextColor(primaryColor)
                        setTypeface(typeface, Typeface.BOLD)
                        textSize = 13f
                        setPadding(0, (16 * density).roundToInt(), 0, (4 * density).roundToInt())
                    }
                    dynamicArea.addView(customHeader)

                    for (entry in customEntries) {
                        val customRow = LinearLayout(context).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(0, (6 * density).roundToInt(), 0, (6 * density).roundToInt())
                        }
                        val infoCol = LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(
                                0,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                1f,
                            ).apply { marginEnd = (8 * density).roundToInt() }
                        }
                        infoCol.addView(
                            TextView(context).apply {
                                text = entry.file.name
                                textSize = 14f
                                setTextColor(titleColor)
                            },
                        )
                        infoCol.addView(
                            TextView(context).apply {
                                text = formatFileSize(entry.sizeBytes)
                                textSize = 12f
                                setTextColor(bodyColor)
                            },
                        )
                        val deleteBtn = MaterialButton(
                            context,
                            null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle,
                        ).apply {
                            text = getString(R.string.whisper_model_delete)
                            setTextColor(errorColor)
                            setOnClickListener {
                                whisperModelManager.deleteModelFile(entry.file.name)
                                updateWhisperModelsSummary()
                                renderModelsContent()
                                Toast.makeText(
                                    context,
                                    R.string.whisper_model_deleted,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                        customRow.addView(infoCol)
                        customRow.addView(deleteBtn)
                        dynamicArea.addView(customRow)
                    }
                }
            }

            whisperModelsDialogRefresh = ::renderModelsContent
            renderModelsContent()

            val scroll = ScrollView(context).apply {
                addView(container)
            }

            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.whisper_models_title)
                .setView(scroll)
                .setPositiveButton(android.R.string.ok, null)
                .setOnDismissListener {
                    whisperModelsDialogRefresh = null
                    whisperModelsStatusView = null
                }
                .show()
        }

        private fun openBrowserUrl(url: String) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            runCatching { startActivity(intent) }.onFailure {
                Toast.makeText(
                    requireContext(),
                    R.string.whisper_no_browser_toast,
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }

        private fun importWhisperModel(uri: Uri) {
            val context = requireContext()
            val appContext = context.applicationContext
            val rawName = resolveOpenableDisplayName(uri)
            val fileName = if (rawName.isNullOrBlank()) {
                "custom-whisper.bin"
            } else {
                val sanitized = rawName
                    .substringAfterLast('/')
                    .substringAfterLast('\\')
                    .replace("..", "")
                    .trim()
                if (!sanitized.endsWith(".bin", ignoreCase = true)) {
                    val msg = getString(R.string.whisper_import_not_bin)
                    showWhisperImportError(msg)
                    return
                }
                sanitized
            }

            val dialogBg = dialogBackgroundColor()
            whisperModelsStatusView?.apply {
                text = getString(R.string.whisper_import_in_progress)
                setTextColor(
                    ContrastColors.ensureContrast(
                        resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt()),
                        dialogBg,
                    ),
                )
                visibility = View.VISIBLE
            }

            importExecutor.execute {
                val result = runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        val header = ByteArray(4)
                        var offset = 0
                        while (offset < header.size) {
                            val n = stream.read(header, offset, header.size - offset)
                            if (n < 0) break
                            offset += n
                        }
                        val readHeader = header.copyOf(offset)
                        if (!WhisperModelManager.isValidGgmlHeader(readHeader)) {
                            throw IllegalArgumentException(
                                appContext.getString(R.string.whisper_import_invalid_ggml),
                            )
                        }
                        SequenceInputStream(ByteArrayInputStream(readHeader), stream).use { combined ->
                            whisperModelManager.importModel(combined, fileName)
                        }
                    } ?: throw IOException("Could not open selected file")
                }
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    result.onSuccess { imported ->
                        WhisperModel.fromFileName(imported.name)?.let { matched ->
                            PreferenceManager.getDefaultSharedPreferences(requireContext())
                                .edit()
                                .putString("whisper_model", matched.id)
                                .apply()
                            whisperModelPreference?.value = matched.id
                        }
                        updateWhisperModelsSummary()
                        whisperModelsDialogRefresh?.invoke()
                        val msg = "${getString(R.string.whisper_import_success)}: ${imported.name}"
                        whisperModelsStatusView?.apply {
                            text = msg
                            setTextColor(
                                ContrastColors.ensureContrast(
                                    resolveThemeColor(
                                        com.google.android.material.R.attr.colorPrimary,
                                        0xFF6750A4.toInt(),
                                    ),
                                    dialogBg,
                                ),
                            )
                            visibility = View.VISIBLE
                        }
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        val msg = err.message ?: getString(R.string.whisper_import_failed)
                        showWhisperImportError(msg)
                    }
                }
            }
        }

        private fun showWhisperImportError(message: String) {
            val dialogBg = dialogBackgroundColor()
            whisperModelsStatusView?.apply {
                text = message
                setTextColor(
                    ContrastColors.ensureContrast(
                        resolveThemeColor(
                            com.google.android.material.R.attr.colorError,
                            0xFFB3261E.toInt(),
                        ),
                        dialogBg,
                    ),
                )
                visibility = View.VISIBLE
            }
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show()
        }

        private fun resolveOpenableDisplayName(uri: Uri): String? {
            return runCatching {
                requireContext().contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
                }
            }.getOrNull()
        }

        private fun dialogBackgroundColor(): Int {
            val isNight = (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            return resolveThemeColor(
                com.google.android.material.R.attr.colorSurfaceContainerHigh,
                if (isNight) 0xFF2B2930.toInt() else 0xFFECE6F0.toInt(),
            )
        }

        private fun formatFileSize(bytes: Long): String {
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.1f MB", mb)
            } else {
                val kb = (bytes / 1024.0).coerceAtLeast(1.0)
                String.format(Locale.US, "%.0f KB", kb)
            }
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
            if (json.isNullOrBlank()) return failLayoutInstall(R.string.layout_install_unreadable)

            val obj = try {
                JSONObject(json)
            } catch (_: Exception) {
                return failLayoutInstall(R.string.layout_install_invalid_json)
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
                return failLayoutInstall(R.string.layout_install_phonetic)
            }

            if (layoutMap == null || layoutMap.length() == 0 || name.isBlank()) {
                return failLayoutInstall(R.string.layout_install_missing_fields)
            }

            if (isPhonetic) {
                val patterns = layoutMap.optJSONArray("patterns")
                if (patterns == null || patterns.length() == 0) {
                    return failLayoutInstall(R.string.layout_install_missing_fields)
                }
            }

            val id = LayoutIds.unique(LayoutIds.fromDisplayName(name), layoutManager.layoutIds.toSet())
            if (!isPhonetic && !jniBridge.loadLayout(id, json)) {
                return failLayoutInstall(R.string.layout_install_invalid)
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
                return failLayoutInstall(R.string.layout_install_invalid)
            }

            layoutManager.refresh()
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val updatedEnabled = EnabledLayouts.load(prefs) + id
            EnabledLayouts.save(prefs, updatedEnabled)
            layoutManager.select(id, persist = true)
            populateLayouts()
            updateManageLayoutsSummary()
            customLayoutsDialogRefresh?.invoke()
            customLayoutsStatusView?.apply {
                text = "${getString(R.string.layout_install_success)}: $name"
                setTextColor(
                    resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt()),
                )
                visibility = View.VISIBLE
            }
            Toast.makeText(context, R.string.layout_install_success, Toast.LENGTH_SHORT).show()
        }

        private fun removeCustomLayout(id: String, file: File) {
            val context = requireContext()
            if (file.exists() && !file.delete()) {
                failLayoutInstall(R.string.layout_install_invalid)
                return
            }
            layoutManager.refresh()
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val remaining = EnabledLayouts.load(prefs) - id
            val savedEnabled = if (remaining.isEmpty()) {
                val fallback = layoutManager.layoutIds.firstOrNull { it in EnabledLayouts.DEFAULT_ENABLED }
                    ?: layoutManager.layoutIds.firstOrNull()
                    ?: "avrophonetic"
                EnabledLayouts.save(prefs, setOf(fallback))
            } else {
                EnabledLayouts.save(prefs, remaining)
            }
            if (prefs.getString("layout", null) == id) {
                val nextLayout = savedEnabled.firstOrNull { it in layoutManager.layoutIds }
                    ?: layoutManager.currentLayout
                layoutManager.select(nextLayout, persist = true)
                prefs.edit().putString(ActiveLayoutResolver.PREF_ACTIVE_LAYOUT, nextLayout).apply()
            }
            populateLayouts()
            updateManageLayoutsSummary()
            customLayoutsStatusView?.apply {
                text = getString(R.string.layout_removed_success)
                setTextColor(
                    resolveThemeColor(com.google.android.material.R.attr.colorPrimary, 0xFF6750A4.toInt()),
                )
                visibility = View.VISIBLE
            }
            Toast.makeText(context, R.string.layout_removed_success, Toast.LENGTH_SHORT).show()
        }

        private fun failLayoutInstall(messageRes: Int) {
            customLayoutsStatusView?.apply {
                text = getString(messageRes)
                setTextColor(
                    resolveThemeColor(com.google.android.material.R.attr.colorError, 0xFFB3261E.toInt()),
                )
                visibility = View.VISIBLE
            }
            Toast.makeText(requireContext(), messageRes, Toast.LENGTH_SHORT).show()
        }

        companion object {
            private val NON_ENGINE_KEYS = setOf(
                "manage_layouts",
                "preview_layout",
                "install_layout",
                "manage_whisper_models",
                "about",
                "check_data",
            )
        }
    }
}
