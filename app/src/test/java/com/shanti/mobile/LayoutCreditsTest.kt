package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutCreditsTest {

    @Test
    fun allTenBundledLayoutsHaveCreditsWithSourceLicenseAndUrl() {
        val expectedIds = listOf(
            "avrophonetic",
            "khipro",
            "Avro_Easy",
            "Borno",
            "Munir_Optima",
            "National_Jatiya",
            "Probhat",
            "UniBijoy",
            "kyo",
            "Arabic_Standard",
        )
        assertEquals(10, LayoutCredits.BUNDLED_LAYOUTS.size)
        for (id in expectedIds) {
            val credit = LayoutCredits.forLayout(id)
            assertNotNull("Missing credit for $id", credit)
            assertTrue(credit!!.source.isNotBlank())
            assertTrue(credit.license.isNotBlank())
            assertTrue(credit.url.startsWith("https://"))
        }
        assertNull(LayoutCredits.forLayout("custom_user_layout"))
    }

    @Test
    fun dictionariesFontAndUpstreamReposArePresent() {
        val assetIds = LayoutCredits.DICTIONARIES_AND_FONTS.map { it.id }.toSet()
        assertTrue("dictionary.json" in assetIds)
        assertTrue("regex.json" in assetIds)
        assertTrue("suffix.json" in assetIds)
        assertTrue("arabic_dictionary.json" in assetIds)
        assertTrue("kalpurush.ttf" in assetIds)
        assertTrue("whisper.cpp" in assetIds)

        val repoUrls = LayoutCredits.UPSTREAM_REPOS.map { it.url }
        assertTrue(LayoutCredits.SHANTIMOBILE_REPO in repoUrls)
        assertTrue("https://github.com/OG-VIBERS/ShantiKeyboard" in repoUrls)
        assertTrue(repoUrls.any { "OpenBangla-Keyboard" in it })
        assertTrue(repoUrls.any { it.endsWith("/riti") })
        assertTrue(repoUrls.any { it.endsWith("/okkhor") })
        assertTrue(repoUrls.any { "omicronlab.com" in it })
    }

    @Test
    fun licenseSummaryAndPrivacyPolicyCoverKeyTerms() {
        assertTrue(LayoutCredits.LICENSE_SUMMARY.contains("GPL-3.0-or-later"))
        assertTrue(LayoutCredits.LICENSE_SUMMARY.contains("ShantiKeyboard"))
        assertTrue(LayoutCredits.LICENSE_SUMMARY.contains("MPL-2.0"))
        assertTrue(LayoutCredits.LICENSE_SUMMARY.contains("SIL OFL"))
        assertTrue(LayoutCredits.LICENSE_SUMMARY.contains("whisper.cpp"))
        assertTrue(LayoutCredits.PRIVACY_POLICY.contains("offline", ignoreCase = true))
        assertTrue(LayoutCredits.PRIVACY_POLICY.contains("INTERNET"))
        assertTrue(LayoutCredits.PRIVACY_POLICY.contains("zero storage permissions"))
        assertTrue(LayoutCredits.PRIVACY_POLICY.contains("OpenDocument"))

        val kyoCredit = LayoutCredits.forLayout("kyo")
        assertNotNull(kyoCredit)
        assertTrue(kyoCredit!!.source.contains("Abdullah Al Mahmud"))
        assertEquals("https://www.facebook.com/almahmud1234", kyoCredit.url)

        val footer = LayoutCredits.formatPreviewFooter("kyo", "Kyo (Arabic)")
        assertTrue(footer.contains("Abdullah Al Mahmud"))
        assertTrue(footer.contains("GPL-3.0-or-later"))
        assertTrue(footer.contains("https://www.facebook.com/almahmud1234"))

        val qwertyFooter = LayoutCredits.formatPreviewFooter("en_qwerty", "English (QWERTY)")
        assertTrue(qwertyFooter.contains("GPL-3.0-or-later"))
    }
}
