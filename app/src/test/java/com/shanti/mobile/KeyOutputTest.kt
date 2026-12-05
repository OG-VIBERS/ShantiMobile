package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyOutputTest {
    private val key = Key(
        primaryCode = 29,
        label = "a",
        outputNormal = "া",
        outputShift = "অ",
        outputAltGr = "ৠ",
        outputShiftAltGr = "ৡ",
    )

    @Test
    fun normal() = assertEquals("া", KeyOutput.resolve(key, false, false))

    @Test
    fun shift() = assertEquals("অ", KeyOutput.resolve(key, true, false))

    @Test
    fun altGr() = assertEquals("ৠ", KeyOutput.resolve(key, false, true))

    @Test
    fun shiftAltGr() = assertEquals("ৡ", KeyOutput.resolve(key, true, true))

    @Test
    fun shiftFallsBackToNormal() {
        val k = key.copy(outputShift = null)
        assertEquals("া", KeyOutput.resolve(k, true, false))
    }

    @Test
    fun altGrFallsBackThroughShift() {
        val k = key.copy(outputAltGr = null, outputShiftAltGr = null)
        assertEquals("অ", KeyOutput.resolve(k, true, true))
    }

    @Test
    fun missingEverythingIsNull() {
        val k = key.copy(
            outputNormal = null,
            outputShift = null,
            outputAltGr = null,
            outputShiftAltGr = null,
        )
        assertNull(KeyOutput.resolve(k, true, true))
    }
}
