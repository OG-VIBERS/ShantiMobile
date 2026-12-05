package com.shanti.mobile

/**
 * Result of a key event from the Rust engine, carried across JNI as JSON.
 *
 * [text] is the composing text for [COMPOSE] or the exact text to commit for
 * [COMMIT]. The engine clears its own composing state on commit, so the text
 * must be consumed from this result rather than re-read afterwards.
 */
data class KeyResult(val code: Int, val text: String) {
    companion object {
        const val COMMIT = 0
        const val COMPOSE = 1
        const val CLEAR = 2
        const val NONE = 3
    }
}
