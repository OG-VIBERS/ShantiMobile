package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutIdsTest {
    @Test
    fun sanitize() = assertEquals("munir_optima_2", LayoutIds.fromDisplayName("Munir Optima 2"))

    @Test
    fun nonAlnumCollapse() =
        assertEquals("avro_easy", LayoutIds.fromDisplayName("  Avro -- Easy  "))

    @Test
    fun collision() = assertEquals("probhat_2", LayoutIds.unique("probhat", setOf("probhat")))

    @Test
    fun noCollision() = assertEquals("probhat", LayoutIds.unique("probhat", emptySet()))
}
