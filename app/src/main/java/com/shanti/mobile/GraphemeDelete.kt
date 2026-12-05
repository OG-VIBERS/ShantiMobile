package com.shanti.mobile

import java.text.BreakIterator

/**
 * Computes how much to delete for one user-perceived character.
 *
 * `InputConnection.deleteSurroundingTextInCodePoints` counts code points, not
 * UTF-16 units, so the last grapheme cluster's length must be converted before
 * deleting. This keeps a Bangla kar or conjunct from being split in half.
 */
object GraphemeDelete {
    fun lastClusterCodePoints(text: String): Int {
        if (text.isEmpty()) return 0
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        val end = iterator.last()
        val start = iterator.previous()
        if (start == BreakIterator.DONE || end <= start) return 0
        return text.codePointCount(start, end)
    }
}
