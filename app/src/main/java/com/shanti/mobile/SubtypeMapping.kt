package com.shanti.mobile

/**
 * Maps Android IME subtype extra values to bundled layout ids.
 *
 * `en_qwerty` is handled separately: it uses the built-in Latin layout and does
 * not change the stored Bangla layout preference.
 */
object SubtypeMapping {

    private val layoutBySubtype = mapOf(
        "bn_avro" to "avrophonetic",
        "bn_khipro" to "khipro",
        "bn_avro_easy" to "Avro_Easy",
        "bn_borno" to "Borno",
        "bn_munir_optima" to "Munir_Optima",
        "bn_jatiya" to "National_Jatiya",
        "bn_probhat" to "Probhat",
        "bn_unibijoy" to "UniBijoy",
    )

    fun layoutFor(extraValue: String?): String? = layoutBySubtype[extraValue]

    fun isEnglish(extraValue: String?): Boolean = extraValue == "en_qwerty"
}
