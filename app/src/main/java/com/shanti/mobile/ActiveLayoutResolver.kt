package com.shanti.mobile

/**
 * Resolves which layout id should become active when an input field starts
 * or when the user explicitly switches Android IME subtypes.
 */
object ActiveLayoutResolver {

    const val PREF_ACTIVE_LAYOUT = "active_layout"

    fun resolve(
        savedActive: String?,
        savedLayout: String?,
        subtypeExtra: String?,
        explicitSubtypeChange: Boolean,
    ): String {
        val subtypeLayout = if (SubtypeMapping.isEnglish(subtypeExtra)) {
            "en_qwerty"
        } else {
            SubtypeMapping.layoutFor(subtypeExtra)
        }

        if (explicitSubtypeChange) {
            return subtypeLayout
                ?: savedActive?.takeIf { it.isNotBlank() }
                ?: savedLayout?.takeIf { it.isNotBlank() }
                ?: "avrophonetic"
        }

        return savedActive?.takeIf { it.isNotBlank() }
            ?: savedLayout?.takeIf { it.isNotBlank() }
            ?: subtypeLayout
            ?: "avrophonetic"
    }
}
