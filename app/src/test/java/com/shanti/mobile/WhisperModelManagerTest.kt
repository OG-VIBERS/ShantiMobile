package com.shanti.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File

class WhisperModelManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun catalogMetadataMatchesSpecVariants() {
        assertEquals("ggml-tiny-q5_1.bin", WhisperModel.TINY.fileName)
        assertEquals(40, WhisperModel.TINY.approxMb)
        assertFalse(WhisperModel.TINY.recommendedForBangla)

        assertEquals("ggml-base-q5_1.bin", WhisperModel.BASE.fileName)
        assertEquals(60, WhisperModel.BASE.approxMb)
        assertFalse(WhisperModel.BASE.recommendedForBangla)

        assertEquals("ggml-small-q5_1.bin", WhisperModel.SMALL.fileName)
        assertEquals(190, WhisperModel.SMALL.approxMb)
        assertTrue(WhisperModel.SMALL.recommendedForBangla)
        assertTrue(WhisperModel.SMALL.displayLabel.contains("Recommended"))

        assertEquals(WhisperModel.SMALL, WhisperModel.fromId("SMALL"))
        assertEquals(WhisperModel.BASE, WhisperModel.fromFileName("ggml-base-q5_1.bin"))
        assertNull(WhisperModel.fromId("large"))
        assertEquals(
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin",
            WhisperModel.SMALL.downloadUrl,
        )

        assertEquals("বাংলা (bn)", WhisperLanguage.BN.displayLabel)
        assertEquals("English (en)", WhisperLanguage.EN.displayLabel)
        assertEquals("العربية (ar)", WhisperLanguage.AR.displayLabel)
        assertEquals("Auto", WhisperLanguage.AUTO.displayLabel)
        assertEquals(WhisperLanguage.EN, WhisperLanguage.BN.next())
        assertEquals(WhisperLanguage.AR, WhisperLanguage.EN.next())
        assertEquals(WhisperLanguage.AUTO, WhisperLanguage.AR.next())
        assertEquals(WhisperLanguage.BN, WhisperLanguage.AUTO.next())
        assertEquals(WhisperLanguage.AR, WhisperLanguage.fromCode("ar"))

        assertEquals("whisper_offline", WhisperEngine.WHISPER_OFFLINE.id)
        assertEquals("system_voice", WhisperEngine.SYSTEM_VOICE.id)

        val noBackup = tempFolder.newFolder("no_backup")
        assertEquals(File(noBackup, "whisper"), whisperDir(noBackup))
    }

    @Test
    fun modelDiscoveryIgnoresTmpAndNonBinFiles() {
        val noBackup = tempFolder.newFolder("no_backup_discovery")
        val manager = WhisperModelManager(noBackup)
        assertTrue(manager.listInstalledModels().isEmpty())
        assertNull(manager.resolveActiveModelFile())

        val dir = manager.ensureDirectory()
        File(dir, WhisperModel.TINY.fileName).writeBytes(byteArrayOf(1, 2, 3))
        File(dir, "${WhisperModel.BASE.fileName}.tmp").writeBytes(byteArrayOf(4, 5))
        File(dir, "readme.txt").writeText("ignore me")

        assertTrue(manager.isInstalled(WhisperModel.TINY))
        assertFalse(manager.isInstalled(WhisperModel.BASE))
        assertEquals(listOf(WhisperModel.TINY), manager.listInstalledModels())
        assertEquals(listOf(WhisperModel.TINY.fileName), manager.listInstalledFiles().map { it.name })
        assertEquals(manager.modelFile(WhisperModel.TINY), manager.resolveActiveModelFile())
    }

    @Test
    fun resolveActiveModelPrefersRequestedOrBanglaRecommended() {
        val noBackup = tempFolder.newFolder("no_backup_resolve")
        val manager = WhisperModelManager(noBackup)
        val dir = manager.ensureDirectory()

        File(dir, WhisperModel.TINY.fileName).writeBytes(byteArrayOf(1))
        File(dir, WhisperModel.SMALL.fileName).writeBytes(byteArrayOf(2))

        assertEquals(manager.modelFile(WhisperModel.SMALL), manager.resolveActiveModelFile())
        assertEquals(manager.modelFile(WhisperModel.TINY), manager.resolveActiveModelFile(WhisperModel.TINY))
        assertEquals(manager.modelFile(WhisperModel.SMALL), manager.resolveActiveModelFile(WhisperModel.BASE))
    }

    @Test
    fun atomicImportAndDeleteLeaveNoTmpArtifacts() {
        val noBackup = tempFolder.newFolder("no_backup_import")
        val manager = WhisperModelManager(noBackup)
        val payload = "ggml-q5-test-weights".toByteArray()

        val imported = manager.importModel(
            ByteArrayInputStream(payload),
            WhisperModel.SMALL.fileName,
        )

        assertTrue(imported.isFile)
        assertEquals(payload.toList(), imported.readBytes().toList())
        assertFalse(File(manager.modelsDirectory, "${WhisperModel.SMALL.fileName}.tmp").exists())
        assertTrue(manager.isInstalled(WhisperModel.SMALL))

        assertTrue(manager.deleteModel(WhisperModel.SMALL))
        assertFalse(manager.isInstalled(WhisperModel.SMALL))
        assertFalse(manager.deleteModel(WhisperModel.SMALL))
    }

    @Test
    fun importFromFileRejectsInvalidNamesAndEmptyPayloads() {
        val noBackup = tempFolder.newFolder("no_backup_invalid")
        val manager = WhisperModelManager(noBackup)

        var badExtensionRejected = false
        try {
            manager.importModel(ByteArrayInputStream(byteArrayOf(1, 2)), "not-a-model.txt")
        } catch (_: IllegalArgumentException) {
            badExtensionRejected = true
        }
        assertTrue(badExtensionRejected)

        var pathTraversalRejected = false
        try {
            manager.importModel(ByteArrayInputStream(byteArrayOf(1, 2)), "../escape.bin")
        } catch (_: IllegalArgumentException) {
            pathTraversalRejected = true
        }
        assertTrue(pathTraversalRejected)

        var emptyRejected = false
        try {
            manager.importModel(ByteArrayInputStream(ByteArray(0)), WhisperModel.BASE.fileName)
        } catch (_: Exception) {
            emptyRejected = true
        }
        assertTrue(emptyRejected)
        assertFalse(File(manager.modelsDirectory, "${WhisperModel.BASE.fileName}.tmp").exists())
        assertFalse(manager.isInstalled(WhisperModel.BASE))
    }

    @Test
    fun computeRmsAndSilenceDetectionAreAccurate() {
        assertEquals(0f, WhisperModelManager.computeRms(FloatArray(0)), 1e-6f)
        assertEquals(0f, WhisperModelManager.computeRms(FloatArray(16) { 0f }), 1e-6f)
        assertEquals(0.5f, WhisperModelManager.computeRms(floatArrayOf(0.5f, -0.5f, 0.5f, -0.5f)), 1e-6f)
        assertEquals(0.01f, WhisperModelManager.computeRms(FloatArray(100) { 0.01f }), 1e-6f)

        assertTrue(WhisperModelManager.isSilence(0f))
        assertTrue(WhisperModelManager.isSilence(0.014f))
        assertFalse(WhisperModelManager.isSilence(0.015f))
        assertFalse(WhisperModelManager.isSilence(0.2f))
        assertTrue(WhisperModelManager.isSilence(0.02f, threshold = 0.05f))
        assertTrue(WhisperModelManager.isSilence(Float.NaN))
    }

    @Test
    fun ggmlMagicHeaderValidationAcceptsBothEndianVariants() {
        assertTrue(WhisperModelManager.isValidGgmlHeader(byteArrayOf(0x67, 0x67, 0x6D, 0x6C, 0x00)))
        assertTrue(WhisperModelManager.isValidGgmlHeader(byteArrayOf(0x6C, 0x6D, 0x67, 0x67, 0x01)))
        assertFalse(WhisperModelManager.isValidGgmlHeader(byteArrayOf(0x67, 0x67, 0x6D)))
        assertFalse(WhisperModelManager.isValidGgmlHeader(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertFalse(WhisperModelManager.isValidGgmlHeader(ByteArray(0)))
    }
}
