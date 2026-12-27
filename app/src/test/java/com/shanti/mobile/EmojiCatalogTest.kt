package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmojiCatalogTest {

    @Test
    fun catalogHasAllEightCategoriesWithEntries() {
        val ids = EmojiCatalog.categories.map { it.id }
        assertEquals(
            listOf("recent", "smileys", "people", "nature", "food", "travel", "objects", "symbols"),
            ids,
        )
        assertTrue(EmojiCatalog.categories.first().entries.isEmpty())
        for (category in EmojiCatalog.categories.drop(1)) {
            assertTrue("Category ${category.id} should not be empty", category.entries.isNotEmpty())
        }
    }

    @Test
    fun catalogIncludesUnicode151And160Entries() {
        val glyphs = EmojiCatalog.allEntries().map { it.glyph }.toSet()

        val unicode151 = listOf(
            "🙂\u200D↔\uFE0F",
            "🙂\u200D↕\uFE0F",
            "🐦\u200D🔥",
            "🍋\u200D🟩",
            "🍄\u200D🟫",
        )
        for (g in unicode151) {
            assertTrue("Missing Unicode 15.1 entry: $g", g in glyphs)
        }

        val unicode160 = listOf("🫩", "🪾", "🫜", "🪉", "🪏", "🫆")
        for (g in unicode160) {
            assertTrue("Missing Unicode 16.0 entry: $g", g in glyphs)
        }
    }

    @Test
    fun searchMatchesKeywordsAndGlyphsCaseInsensitively() {
        assertTrue(EmojiCatalog.search("").isEmpty())
        assertTrue(EmojiCatalog.search("   ").isEmpty())

        val phoenix = EmojiCatalog.search("  PHOENIX ")
        assertTrue(phoenix.any { it.glyph == "🐦\u200D🔥" })

        val u16 = EmojiCatalog.search("u16")
        assertTrue(u16.any { it.glyph == "🪉" })
        assertTrue(u16.any { it.glyph == "🫆" })

        val byGlyph = EmojiCatalog.search("🇧🇩")
        assertTrue(byGlyph.any { it.keywords.contains("bangladesh") })

        assertTrue(EmojiCatalog.search("xyznonexistentkeyword").isEmpty())
    }

    @Test
    fun recentEmojisDeduplicatesAndRespectsCap() {
        val recents = RecentEmojis(maxItems = 3)
        assertTrue(recents.list().isEmpty())

        recents.record("   ")
        assertTrue(recents.list().isEmpty())

        recents.record("😀")
        recents.record("🔥")
        recents.record("😀")
        assertEquals(listOf("😀", "🔥"), recents.list())

        recents.record("🚀")
        recents.record("🎉")
        assertEquals(listOf("🎉", "🚀", "😀"), recents.list())
    }
}
