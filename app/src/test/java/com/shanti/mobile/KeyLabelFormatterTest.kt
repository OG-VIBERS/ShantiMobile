package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyLabelFormatterTest {

    @Test
    fun formatsInvisibleControlCharactersToReadableTokens() {
        assertEquals("ZWJ", KeyLabelFormatter.displayLabel("\u200D"))
        assertEquals("ZWNJ", KeyLabelFormatter.displayLabel("\u200C"))
        assertEquals("NBSP", KeyLabelFormatter.displayLabel("\u00A0"))

        assertTrue(KeyLabelFormatter.isSpecialToken("ZWJ"))
        assertTrue(KeyLabelFormatter.isSpecialToken("ZWNJ"))
        assertTrue(KeyLabelFormatter.isSpecialToken("NBSP"))
    }

    @Test
    fun leavesRegularCharactersAndLabelsUnchanged() {
        assertEquals("a", KeyLabelFormatter.displayLabel("a"))
        assertEquals("ক", KeyLabelFormatter.displayLabel("ক"))
        assertEquals("~", KeyLabelFormatter.displayLabel("~"))
        assertEquals("Shift", KeyLabelFormatter.displayLabel("Shift"))
        assertEquals("", KeyLabelFormatter.displayLabel(""))

        assertFalse(KeyLabelFormatter.isSpecialToken("a"))
        assertFalse(KeyLabelFormatter.isSpecialToken("ক"))
        assertFalse(KeyLabelFormatter.isSpecialToken("\u200D"))
        assertFalse(KeyLabelFormatter.isSpecialToken(""))
    }
}
