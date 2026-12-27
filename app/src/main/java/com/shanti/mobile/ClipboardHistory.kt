package com.shanti.mobile

/** Single entry in the clipboard history panel. */
data class ClipItem(
    val id: Long,
    val text: String,
    val pinned: Boolean = false,
)

/**
 * Pure-Kotlin clipboard history manager (deduped, pinned-preserving, capped).
 *
 * Kept free of Android framework classes so it can be unit-tested on the host JVM.
 */
class ClipboardHistory(private val maxItems: Int = 20) {

    private var nextId = 1L
    private val entries = mutableListOf<ClipItem>()

    fun items(): List<ClipItem> = entries.toList()

    /** Add copied text to the top, deduplicating identical entries and preserving pin state. */
    fun add(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        val existingIdx = entries.indexOfFirst { it.text == text }
        if (existingIdx >= 0) {
            val existing = entries.removeAt(existingIdx)
            entries.add(0, existing)
            return
        }

        entries.add(0, ClipItem(id = nextId++, text = text, pinned = false))
        trimToLimit()
    }

    fun togglePin(id: Long) {
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return
        val item = entries[idx]
        entries[idx] = item.copy(pinned = !item.pinned)
        // Sort pinned items to top while preserving relative recency.
        val pinned = entries.filter { it.pinned }
        val unpinned = entries.filterNot { it.pinned }
        entries.clear()
        entries.addAll(pinned)
        entries.addAll(unpinned)
    }

    fun remove(id: Long) {
        entries.removeAll { it.id == id }
    }

    fun clearUnpinned() {
        entries.removeAll { !it.pinned }
    }

    private fun trimToLimit() {
        while (entries.size > maxItems) {
            val dropIdx = entries.indexOfLast { !it.pinned }
            if (dropIdx < 0) break
            entries.removeAt(dropIdx)
        }
    }
}
