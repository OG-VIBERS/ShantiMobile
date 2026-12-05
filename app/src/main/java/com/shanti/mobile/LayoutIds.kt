package com.shanti.mobile

/**
 * Stable ids for installed layout files.
 */
object LayoutIds {

    private val nonAlphanumeric = Regex("[^a-z0-9]+")

    /** Turn a layout display name into a file-safe id. */
    fun fromDisplayName(name: String): String {
        val id = name.lowercase().replace(nonAlphanumeric, "_").trim('_')
        return id.ifEmpty { "layout" }
    }

    /** Append `_2`, `_3`, … until the id is not already taken. */
    fun unique(base: String, taken: Set<String>): String {
        if (base !in taken) return base
        var suffix = 2
        while ("${base}_$suffix" in taken) suffix++
        return "${base}_$suffix"
    }
}
