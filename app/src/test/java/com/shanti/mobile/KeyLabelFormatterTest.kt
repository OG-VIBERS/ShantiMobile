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
    fun formatsBanglaRephAndPhalaWithDottedCircle() {
        assertTrue(KeyLabelFormatter.isBanglaReph("\u09B0\u09CD"))
        assertTrue(KeyLabelFormatter.isBanglaReph("র্"))
        assertFalse(KeyLabelFormatter.isBanglaReph("র"))

        assertEquals("\u09B0\u09CD", KeyLabelFormatter.displayLabel("\u09B0\u09CD"))
        assertEquals("\u25CC\u09CD\u09AF", KeyLabelFormatter.displayLabel("\u09CD\u09AF"))
        assertEquals("\u25CC\u09CD\u09B0", KeyLabelFormatter.displayLabel("\u09CD\u09B0"))

        assertFalse(KeyLabelFormatter.isSpecialToken("\u09B0\u09CD"))
        assertFalse(KeyLabelFormatter.isSpecialToken("\u25CC\u09CD\u09AF"))
        assertFalse(KeyLabelFormatter.isSpecialToken("\u25CC\u09CD\u09B0"))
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
