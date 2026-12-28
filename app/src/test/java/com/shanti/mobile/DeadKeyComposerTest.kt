package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeadKeyComposerTest {

    @Test
    fun recognizesAllUsAltGrIntlDeadKeys() {
        val expectedDeadKeys = listOf(
            "`", "~", "´", "¨", "^", "˝", "¯", "¸", "˛", "˘", "°", "˙", "ˇ",
            "\u031B", "\u0323", "\u0337", "\u0309",
        )
        for (symbol in expectedDeadKeys) {
            assertTrue("Expected dead key: $symbol", DeadKeyComposer.isDeadKey(symbol))
        }
        assertFalse(DeadKeyComposer.isDeadKey("a"))
        assertFalse(DeadKeyComposer.isDeadKey("€"))
        assertFalse(DeadKeyComposer.isDeadKey("ä"))
    }

    @Test
    fun composesStandardAccentsViaNfc() {
        val composer = DeadKeyComposer()

        composer.arm("`")
        assertTrue(composer.isArmed())
        assertEquals("à", composer.resolve("a"))
        assertFalse(composer.isArmed())

        composer.arm("~")
        assertEquals("ñ", composer.resolve("n"))

        composer.arm("´")
        assertEquals("É", composer.resolve("E"))

        composer.arm("¨")
        assertEquals("ü", composer.resolve("u"))

        composer.arm("^")
        assertEquals("ô", composer.resolve("o"))

        composer.arm("˝")
        assertEquals("ő", composer.resolve("o"))

        composer.arm("¯")
        assertEquals("ā", composer.resolve("a"))

        composer.arm("¸")
        assertEquals("ç", composer.resolve("c"))

        composer.arm("˛")
        assertEquals("ą", composer.resolve("a"))

        composer.arm("˘")
        assertEquals("ă", composer.resolve("a"))

        composer.arm("°")
        assertEquals("å", composer.resolve("a"))

        composer.arm("˙")
        assertEquals("ż", composer.resolve("z"))

        composer.arm("ˇ")
        assertEquals("č", composer.resolve("c"))

        composer.arm("\u031B")
        assertEquals("ơ", composer.resolve("o"))

        composer.arm("\u0323")
        assertEquals("ạ", composer.resolve("a"))

        composer.arm("\u0309")
        assertEquals("ả", composer.resolve("a"))
    }

    @Test
    fun composesStrokeCharactersViaExplicitMap() {
        val composer = DeadKeyComposer()
        val pairs = listOf(
            "l" to "ł",
            "L" to "Ł",
            "o" to "ø",
            "O" to "Ø",
            "d" to "đ",
            "D" to "Đ",
            "h" to "ħ",
            "H" to "Ħ",
            "t" to "ŧ",
            "T" to "Ŧ",
        )
        for ((base, expected) in pairs) {
            composer.arm("\u0337")
            assertEquals(expected, composer.resolve(base))
        }
    }

    @Test
    fun spaceYieldsStandaloneSymbolAndUnsupportedBaseFallsBack() {
        val composer = DeadKeyComposer()

        composer.arm("´")
        assertEquals("´", composer.resolve(" "))
        assertFalse(composer.isArmed())

        composer.arm("´")
        assertEquals("´q", composer.resolve("q"))

        composer.arm("\u0337")
        assertEquals("\u0337b", composer.resolve("b"))

        composer.arm("\u031B")
        assertEquals("\u031B", composer.resolve(" "))
    }

    @Test
    fun cancelDropsArmedState() {
        val composer = DeadKeyComposer()
        composer.arm("^")
        assertEquals("^", composer.pendingSymbol())
        composer.cancel()
        assertFalse(composer.isArmed())
        assertNull(composer.pendingSymbol())
        assertEquals("a", composer.resolve("a"))
    }
}
