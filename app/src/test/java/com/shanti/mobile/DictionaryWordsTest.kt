package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class DictionaryWordsTest {

    @Test
    fun flattensGroupedObjectInFileOrder() {
        val json = """{"d":["দ","দু"],"k":["ক","দু"],"x":[]}"""
        assertEquals(listOf("দ", "দু", "ক"), DictionaryWords.parse(json))
    }

    @Test
    fun acceptsPlainArray() {
        val json = """["আমার","আমি"]"""
        assertEquals(listOf("আমার", "আমি"), DictionaryWords.parse(json))
    }

    @Test
    fun dropsBlanksAndTrims() {
        val json = """{"a":[" কথা ",""]}"""
        assertEquals(listOf("কথা"), DictionaryWords.parse(json))
    }
}
