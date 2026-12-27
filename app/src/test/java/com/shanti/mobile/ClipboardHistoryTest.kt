package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardHistoryTest {

    @Test
    fun addsDeduplicatesAndOrdersRecentFirst() {
        val history = ClipboardHistory(maxItems = 5)
        history.add("first")
        history.add("second")
        history.add("first")

        val texts = history.items().map { it.text }
        assertEquals(listOf("first", "second"), texts)
    }

    @Test
    fun pinMovesItemToTopAndProtectsFromEviction() {
        val history = ClipboardHistory(maxItems = 2)
        history.add("one")
        val oneId = history.items().first().id
        history.togglePin(oneId)
        assertTrue(history.items().first().pinned)

        history.add("two")
        history.add("three")

        val items = history.items()
        assertEquals(2, items.size)
        assertTrue(items.any { it.text == "one" && it.pinned })
        assertTrue(items.any { it.text == "three" && !it.pinned })
        assertFalse(items.any { it.text == "two" })
    }

    @Test
    fun ignoresBlankAndSupportsDelete() {
        val history = ClipboardHistory()
        history.add("   ")
        assertTrue(history.items().isEmpty())

        history.add("বাংলা")
        val id = history.items().first().id
        history.remove(id)
        assertTrue(history.items().isEmpty())
    }
}
