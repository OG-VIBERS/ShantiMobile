package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class ActiveLayoutResolverTest {

    @Test
    fun newTextFieldRemembersSavedLayoutOverBornoSubtype() {
        for (saved in listOf("avrophonetic", "Probhat", "kyo", "en_qwerty")) {
            val resolved = ActiveLayoutResolver.resolve(
                savedActive = saved,
                savedLayout = "avrophonetic",
                subtypeExtra = "bn_borno",
                explicitSubtypeChange = false,
            )
            assertEquals(saved, resolved)
        }
    }

    @Test
    fun newTextFieldFallsBackToSavedLayoutWhenActiveIsMissingOrBlank() {
        assertEquals(
            "kyo",
            ActiveLayoutResolver.resolve(
                savedActive = null,
                savedLayout = "kyo",
                subtypeExtra = "bn_borno",
                explicitSubtypeChange = false,
            ),
        )
        assertEquals(
            "Probhat",
            ActiveLayoutResolver.resolve(
                savedActive = "   ",
                savedLayout = "Probhat",
                subtypeExtra = "bn_borno",
                explicitSubtypeChange = false,
            ),
        )
    }

    @Test
    fun explicitSubtypeChangeSwitchesToNewSubtype() {
        assertEquals(
            "en_qwerty",
            ActiveLayoutResolver.resolve(
                savedActive = "kyo",
                savedLayout = "kyo",
                subtypeExtra = "en_qwerty",
                explicitSubtypeChange = true,
            ),
        )
        assertEquals(
            "Probhat",
            ActiveLayoutResolver.resolve(
                savedActive = "en_qwerty",
                savedLayout = "avrophonetic",
                subtypeExtra = "bn_probhat",
                explicitSubtypeChange = true,
            ),
        )
        assertEquals(
            "Borno",
            ActiveLayoutResolver.resolve(
                savedActive = "avrophonetic",
                savedLayout = "avrophonetic",
                subtypeExtra = "bn_borno",
                explicitSubtypeChange = true,
            ),
        )
    }

    @Test
    fun explicitSubtypeChangeFallsBackWhenSubtypeUnknown() {
        assertEquals(
            "kyo",
            ActiveLayoutResolver.resolve(
                savedActive = "kyo",
                savedLayout = "Probhat",
                subtypeExtra = "unknown_subtype",
                explicitSubtypeChange = true,
            ),
        )
        assertEquals(
            "Probhat",
            ActiveLayoutResolver.resolve(
                savedActive = null,
                savedLayout = "Probhat",
                subtypeExtra = null,
                explicitSubtypeChange = true,
            ),
        )
    }

    @Test
    fun firstLaunchFallsBackToSubtypeThenAvroPhonetic() {
        assertEquals(
            "Borno",
            ActiveLayoutResolver.resolve(
                savedActive = null,
                savedLayout = null,
                subtypeExtra = "bn_borno",
                explicitSubtypeChange = false,
            ),
        )
        assertEquals(
            "en_qwerty",
            ActiveLayoutResolver.resolve(
                savedActive = null,
                savedLayout = null,
                subtypeExtra = "en_qwerty",
                explicitSubtypeChange = false,
            ),
        )
        assertEquals(
            "avrophonetic",
            ActiveLayoutResolver.resolve(
                savedActive = null,
                savedLayout = null,
                subtypeExtra = null,
                explicitSubtypeChange = false,
            ),
        )
        assertEquals(
            "avrophonetic",
            ActiveLayoutResolver.resolve(
                savedActive = "",
                savedLayout = "",
                subtypeExtra = "unknown",
                explicitSubtypeChange = false,
            ),
        )
    }
}
