package com.shanti.mobile

import android.content.SharedPreferences

/** Language category for grouping layouts in Manage Layouts UI. */
enum class LayoutLanguage(val label: String) {
    BANGLA("Bangla"),
    ENGLISH("English"),
    ARABIC("Arabic"),
}

/** Descriptor for a known layout shown in Manage Layouts. */
data class ManagedLayoutInfo(
    val id: String,
    val displayName: String,
    val language: LayoutLanguage,
    val typeBadge: String,
)

/**
 * Pure-Kotlin state & persistence helper for which layouts are enabled in
 * Settings and spacebar swipe cycling.
 *
 * Defaults: Avro Phonetic, Probhat, and English QWERTY are enabled; all other
 * bundled layouts (including Arabic Phonetic (Kyo) and Arabic Standard) start
 * disabled until explicitly enabled by the user. At least 1 layout must always
 * remain enabled.
 */
object EnabledLayouts {

    const val PREF_KEY = "enabled_layouts"

    val DEFAULT_ENABLED: Set<String> = setOf(
        "avrophonetic",
        "Probhat",
        "en_qwerty",
    )

    val BUNDLED_CATALOG: List<ManagedLayoutInfo> = listOf(
        ManagedLayoutInfo("avrophonetic", "Avro Phonetic", LayoutLanguage.BANGLA, "Phonetic"),
        ManagedLayoutInfo("khipro", "Khipro", LayoutLanguage.BANGLA, "Phonetic"),
        ManagedLayoutInfo("Avro_Easy", "Avro Easy", LayoutLanguage.BANGLA, "Fixed"),
        ManagedLayoutInfo("Borno", "Borno", LayoutLanguage.BANGLA, "Fixed"),
        ManagedLayoutInfo("Munir_Optima", "Munir Optima", LayoutLanguage.BANGLA, "Fixed"),
        ManagedLayoutInfo("National_Jatiya", "National (Jatiya)", LayoutLanguage.BANGLA, "Fixed"),
        ManagedLayoutInfo("Probhat", "Probhat", LayoutLanguage.BANGLA, "Fixed"),
        ManagedLayoutInfo("UniBijoy", "UniBijoy", LayoutLanguage.BANGLA, "Fixed"),
        ManagedLayoutInfo("en_qwerty", "English QWERTY", LayoutLanguage.ENGLISH, "Direct"),
        ManagedLayoutInfo("kyo", "Arabic Phonetic (Kyo)", LayoutLanguage.ARABIC, "Phonetic"),
        ManagedLayoutInfo("Arabic_Standard", "Arabic Standard (101)", LayoutLanguage.ARABIC, "Fixed"),
    )

    /** Load enabled layout ids from [prefs], enforcing at least 1 enabled layout. */
    fun load(prefs: SharedPreferences): Set<String> {
        if (!prefs.contains(PREF_KEY)) {
            return DEFAULT_ENABLED
        }
        val stored = prefs.getStringSet(PREF_KEY, null)?.toSet().orEmpty()
        return enforceMinimum(stored)
    }

    /**
     * Persist [enabled] to [prefs], enforcing the min-1-enabled guardrail.
     * Returns the actual set stored.
     */
    fun save(prefs: SharedPreferences, enabled: Set<String>): Set<String> {
        val current = if (prefs.contains(PREF_KEY)) {
            prefs.getStringSet(PREF_KEY, null)?.toSet().orEmpty()
        } else {
            DEFAULT_ENABLED
        }
        val sanitized = if (enabled.isEmpty()) {
            enforceMinimum(current)
        } else {
            enabled.toSet()
        }
        prefs.edit().putStringSet(PREF_KEY, HashSet(sanitized)).apply()
        return sanitized
    }

    /** Returns true if [id] can be disabled without dropping below 1 enabled layout. */
    fun canDisable(enabled: Set<String>, id: String): Boolean {
        if (id !in enabled) return true
        return enabled.size > 1
    }

    /** Return an updated enabled set with [id] toggled, respecting the min-1 guardrail. */
    fun withToggled(enabled: Set<String>, id: String, enable: Boolean): Set<String> {
        if (enable) return enabled + id
        if (!canDisable(enabled, id)) return enabled
        return enabled - id
    }

    /** Ensure a non-empty set, falling back to [DEFAULT_ENABLED]. */
    fun enforceMinimum(enabled: Set<String>): Set<String> =
        if (enabled.isEmpty()) DEFAULT_ENABLED else enabled

    /**
     * Filter [allIds] to only layouts present in [enabled], preserving [allIds] order.
     * If filtering leaves no candidates, falls back to enabled defaults present in
     * [allIds] or the first item of [allIds].
     */
    fun filterCycleList(allIds: List<String>, enabled: Set<String>): List<String> {
        if (allIds.isEmpty()) return emptyList()
        val filtered = allIds.filter { it in enabled }
        if (filtered.isNotEmpty()) return filtered
        val defaults = allIds.filter { it in DEFAULT_ENABLED }
        return defaults.ifEmpty { listOf(allIds.first()) }
    }
}
