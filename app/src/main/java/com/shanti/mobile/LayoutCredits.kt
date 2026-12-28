package com.shanti.mobile

/** Attribution metadata for a bundled layout, dictionary, font, or upstream project. */
data class CreditEntry(
    val id: String,
    val name: String,
    val source: String,
    val license: String,
    val url: String,
)

/** Upstream repository reference shown in the About dialog. */
data class RepoLink(
    val name: String,
    val url: String,
)

/**
 * Single source of truth for layout, dictionary, font, license, and privacy
 * attribution across LayoutPreviewDialog and the About dialog.
 */
object LayoutCredits {

    const val SHANTIMOBILE_REPO = "https://github.com/OG-VIBERS/ShantiMobile"

    val UPSTREAM_REPOS: List<RepoLink> = listOf(
        RepoLink("ShantiMobile", SHANTIMOBILE_REPO),
        RepoLink("ShantiKeyboard (Linux)", "https://github.com/OG-VIBERS/ShantiKeyboard"),
        RepoLink("OpenBangla-Keyboard", "https://github.com/OpenBangla/OpenBangla-Keyboard"),
        RepoLink("riti", "https://github.com/OpenBangla/riti"),
        RepoLink("okkhor", "https://github.com/OpenBangla/okkhor"),
        RepoLink("OmicronLab Avro", "https://www.omicronlab.com/avro-keyboard.html"),
    )

    val BUNDLED_LAYOUTS: List<CreditEntry> = listOf(
        CreditEntry(
            id = "avrophonetic",
            name = "Avro Phonetic",
            source = "Mehdi Hasan Khan (OmicronLab Avro Phonetic)",
            license = "OmicronLab / MPL-2.0",
            url = "https://www.omicronlab.com/avro-keyboard.html",
        ),
        CreditEntry(
            id = "khipro",
            name = "Khipro",
            source = "OpenBangla Khipro",
            license = "OpenBangla / GPL v3+",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "Avro_Easy",
            name = "Avro Easy",
            source = "OmicronLab / OpenBangla Keyboard",
            license = "OpenBangla / OmicronLab",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "Borno",
            name = "Borno",
            source = "The Safeworks / OmicronLab / OpenBangla",
            license = "OpenBangla / OmicronLab",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "Munir_Optima",
            name = "Munir Optima",
            source = "Shabab Mustafa / Ekushey.org / OpenBangla",
            license = "OpenBangla / OmicronLab",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "National_Jatiya",
            name = "National (Jatiya)",
            source = "Bangladesh Computer Council (BCC) / OpenBangla",
            license = "OpenBangla / OmicronLab",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "Probhat",
            name = "Probhat",
            source = "Shabab Mustafa / OpenBangla Keyboard",
            license = "OpenBangla / OmicronLab",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "UniBijoy",
            name = "UniBijoy",
            source = "OmicronLab / OpenBangla Keyboard",
            license = "OpenBangla / OmicronLab",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "kyo",
            name = "Arabic Phonetic (Kyo)",
            source = "Abdullah Al Mahmud (Arabic Phonetic / Kyo)",
            license = "GPL-3.0-or-later",
            url = "https://www.facebook.com/almahmud1234",
        ),
        CreditEntry(
            id = "Arabic_Standard",
            name = "Arabic Standard (101)",
            source = "PC Arabic 101 Standard / ShantiMobile",
            license = "GPL-3.0-or-later",
            url = SHANTIMOBILE_REPO,
        ),
    )

    val DICTIONARIES_AND_FONTS: List<CreditEntry> = listOf(
        CreditEntry(
            id = "dictionary.json",
            name = "Bangla Phonetic Dictionary (dictionary.json)",
            source = "OpenBangla / riti contributors",
            license = "OpenBangla / GPL v3+",
            url = "https://github.com/OpenBangla/riti",
        ),
        CreditEntry(
            id = "regex.json",
            name = "Phonetic Regex Patterns (regex.json)",
            source = "OpenBangla / riti contributors",
            license = "OpenBangla / GPL v3+",
            url = "https://github.com/OpenBangla/riti",
        ),
        CreditEntry(
            id = "suffix.json",
            name = "Bangla Suffix Inflection (suffix.json)",
            source = "OpenBangla / riti contributors",
            license = "OpenBangla / GPL v3+",
            url = "https://github.com/OpenBangla/riti",
        ),
        CreditEntry(
            id = "arabic_dictionary.json",
            name = "Arabic Word List (arabic_dictionary.json)",
            source = "ShantiMobile Contributors",
            license = "GPL-3.0-or-later",
            url = SHANTIMOBILE_REPO,
        ),
        CreditEntry(
            id = "kalpurush.ttf",
            name = "Kalpurush Bengali Font (kalpurush.ttf)",
            source = "Kalpurush Font Authors / OpenBangla",
            license = "SIL OFL",
            url = "https://github.com/OpenBangla/OpenBangla-Keyboard",
        ),
        CreditEntry(
            id = "whisper.cpp",
            name = "whisper.cpp (On-device Speech Recognition)",
            source = "Georgi Gerganov and whisper.cpp contributors",
            license = "MIT (GPL-3.0-or-later compatible)",
            url = "https://github.com/ggml-org/whisper.cpp",
        ),
    )

    const val LICENSE_SUMMARY: String =
        "ShantiMobile is licensed under GPL-3.0-or-later (matching upstream " +
            "ShantiKeyboard / OpenBangla-Keyboard / riti / okkhor). Upstream and bundled assets remain " +
            "subject to their respective licenses: MPL-2.0 / OmicronLab terms (Avro Keyboard), " +
            "SIL OFL (kalpurush.ttf), and MIT (whisper.cpp, GPL-3.0-or-later compatible)."

    const val PRIVACY_POLICY: String =
        "100% offline typing: all layout mapping, dictionary lookup, and phonetic transliteration " +
            "run locally on-device with zero telemetry, analytics, or keystroke logging. " +
            "ShantiMobile requests zero network (INTERNET) permission and zero storage permissions. " +
            "Clipboard history stays local on your device. Password and masked fields automatically " +
            "bypass composing and suggestions. Optional Whisper voice models are downloaded via " +
            "external browser links and imported locally using Android's Storage Access Framework " +
            "(OpenDocument), remaining stored locally."

    private val layoutById: Map<String, CreditEntry> = BUNDLED_LAYOUTS.associateBy { it.id }

    /** Look up attribution for a bundled layout id, or null for custom/English layouts. */
    fun forLayout(layoutId: String): CreditEntry? = layoutById[layoutId]

    /** Format a concise single-layout credit footer for [LayoutPreviewDialog]. */
    fun formatPreviewFooter(layoutId: String, displayName: String): String {
        val credit = forLayout(layoutId)
        if (credit != null) {
            return "Credits: ${credit.source} (${credit.license})\n${credit.url}"
        }
        return if (layoutId == "en_qwerty") {
            "Credits: ShantiMobile System QWERTY (GPL-3.0-or-later)\n$SHANTIMOBILE_REPO"
        } else {
            "Credits: $displayName (Custom installed layout)"
        }
    }
}
