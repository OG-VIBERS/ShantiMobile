package com.shanti.mobile

import java.io.File

/**
 * Quantized GGML Whisper model variants supported for on-device inference.
 *
 * Model weights are never bundled inside the APK; they are stored in
 * `no_backup_dir/whisper/`.
 */
enum class WhisperModel(
    val id: String,
    val fileName: String,
    val displayName: String,
    val approxMb: Int,
    val recommendedForBangla: Boolean = false,
) {
    TINY(
        id = "tiny",
        fileName = "ggml-tiny-q5_1.bin",
        displayName = "Tiny",
        approxMb = 40,
    ),
    BASE(
        id = "base",
        fileName = "ggml-base-q5_1.bin",
        displayName = "Base",
        approxMb = 60,
    ),
    SMALL(
        id = "small",
        fileName = "ggml-small-q5_1.bin",
        displayName = "Small",
        approxMb = 190,
        recommendedForBangla = true,
    );

    /** Human-readable label with approximate size (and Bangla recommendation). */
    val displayLabel: String
        get() = if (recommendedForBangla) {
            "$displayName (~$approxMb MB, Recommended)"
        } else {
            "$displayName (~$approxMb MB)"
        }

    /** Compact badge label for the in-IME voice sheet header. */
    val badgeLabel: String
        get() = "$displayName Q5"

    /** Direct Hugging Face download URL for this quantized GGML model. */
    val downloadUrl: String
        get() = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/$fileName"

    companion object {
        const val BROWSE_MODELS_URL = "https://huggingface.co/ggerganov/whisper.cpp/tree/main"

        fun fromId(id: String?): WhisperModel? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }

        fun fromFileName(fileName: String?): WhisperModel? =
            entries.firstOrNull { it.fileName.equals(fileName?.trim(), ignoreCase = true) }
    }
}

/**
 * Language hint passed to Whisper recognition.
 */
enum class WhisperLanguage(
    val code: String,
    val displayLabel: String,
) {
    BN(code = "bn", displayLabel = "বাংলা (bn)"),
    EN(code = "en", displayLabel = "English (en)"),
    AR(code = "ar", displayLabel = "العربية (ar)"),
    AUTO(code = "auto", displayLabel = "Auto");

    /** Cycles through Bangla -> English -> Arabic -> Auto. */
    fun next(): WhisperLanguage = when (this) {
        BN -> EN
        EN -> AR
        AR -> AUTO
        AUTO -> BN
    }

    companion object {
        fun fromCode(code: String?): WhisperLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: AUTO
    }
}

/**
 * Voice recognition backend selection.
 */
enum class WhisperEngine(
    val id: String,
    val displayLabel: String,
) {
    WHISPER_OFFLINE(id = "whisper_offline", displayLabel = "Whisper (Offline)"),
    SYSTEM_VOICE(id = "system_voice", displayLabel = "System Voice");

    companion object {
        fun fromId(id: String?): WhisperEngine =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: WHISPER_OFFLINE
    }
}

/**
 * Returns the local directory under `noBackupFilesDir` storing Whisper `.bin` models.
 */
fun whisperDir(noBackupDir: File): File = File(noBackupDir, "whisper")
