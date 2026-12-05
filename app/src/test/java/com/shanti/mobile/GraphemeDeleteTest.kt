package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Test

class GraphemeDeleteTest {
    @Test
    fun ascii() = assertEquals(1, GraphemeDelete.lastClusterCodePoints("abc"))

    @Test
    fun bengaliKar() = assertEquals(2, GraphemeDelete.lastClusterCodePoints("কি"))

    @Test
    fun empty() = assertEquals(0, GraphemeDelete.lastClusterCodePoints(""))

    @Test
    fun surrogatePair() = assertEquals(1, GraphemeDelete.lastClusterCodePoints("a\uD83D\uDE00"))
}
