package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtypeMappingTest {
    @Test
    fun bangla() = assertEquals("avrophonetic", SubtypeMapping.layoutFor("bn_avro"))

    @Test
    fun khipro() = assertEquals("khipro", SubtypeMapping.layoutFor("bn_khipro"))

    @Test
    fun english() {
        assertTrue(SubtypeMapping.isEnglish("en_qwerty"))
        assertFalse(SubtypeMapping.isEnglish("bn_avro"))
    }

    @Test
    fun unknown() = assertNull(SubtypeMapping.layoutFor("xx_unknown"))
}
