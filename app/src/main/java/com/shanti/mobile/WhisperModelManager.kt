package com.shanti.mobile

import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.sqrt

/**
 * Installed GGML model entry discovered in `no_backup_dir/whisper/`.
 */
data class InstalledWhisperModel(
    val file: File,
    val variant: WhisperModel?,
    val sizeBytes: Long,
)

/**
 * Manages on-device Whisper `.bin` model files under `no_backup_dir/whisper/`
 * and provides pure-Kotlin audio energy helpers.
 */
class WhisperModelManager(noBackupDir: File) {

    val modelsDirectory: File = whisperDir(noBackupDir)

    /** Ensures `no_backup_dir/whisper/` exists and returns it. */
    fun ensureDirectory(): File {
        if (!modelsDirectory.exists() && !modelsDirectory.mkdirs() && !modelsDirectory.isDirectory) {
            throw IOException("Failed to create Whisper model directory: ${modelsDirectory.absolutePath}")
        }
        return modelsDirectory
    }

    /** Returns the expected file path for a catalog [WhisperModel]. */
    fun modelFile(model: WhisperModel): File = File(modelsDirectory, model.fileName)

    /** Returns `true` if the catalog [model] `.bin` file exists on disk. */
    fun isInstalled(model: WhisperModel): Boolean = modelFile(model).isFile

    /** Lists all installed catalog [WhisperModel] variants in declaration order. */
    fun listInstalledModels(): List<WhisperModel> =
        WhisperModel.entries.filter { isInstalled(it) }

    /** Lists all `.bin` files in `no_backup_dir/whisper/`, ignoring `.tmp` staging files. */
    fun listInstalledFiles(): List<File> {
        val entries = modelsDirectory.listFiles() ?: return emptyList()
        return entries
            .filter { it.isFile && it.name.endsWith(".bin", ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
    }

    /** Lists all installed `.bin` files paired with matched catalog metadata when known. */
    fun listInstalledEntries(): List<InstalledWhisperModel> =
        listInstalledFiles().map { file ->
            InstalledWhisperModel(
                file = file,
                variant = WhisperModel.fromFileName(file.name),
                sizeBytes = file.length(),
            )
        }

    /**
     * Resolves the best available `.bin` file, preferring [preferred], then
     * `SMALL` -> `BASE` -> `TINY`, and finally any installed custom `.bin` file.
     */
    fun resolveActiveModelFile(preferred: WhisperModel? = null): File? {
        if (preferred != null && isInstalled(preferred)) {
            return modelFile(preferred)
        }
        val fallbackOrder = listOf(WhisperModel.SMALL, WhisperModel.BASE, WhisperModel.TINY)
        for (candidate in fallbackOrder) {
            if (isInstalled(candidate)) {
                return modelFile(candidate)
            }
        }
        return listInstalledFiles().firstOrNull()
    }

    /**
     * Imports a local `.bin` file into `no_backup_dir/whisper/` atomically via a `.tmp` rename.
     */
    fun importModel(sourceFile: File, targetFileName: String = sourceFile.name): File {
        require(sourceFile.isFile && sourceFile.canRead()) {
            "Source model file is missing or unreadable: ${sourceFile.absolutePath}"
        }
        return sourceFile.inputStream().use { input ->
            importModel(input, targetFileName)
        }
    }

    /**
     * Imports a `.bin` stream into `no_backup_dir/whisper/` atomically via a `.tmp` file rename.
     */
    fun importModel(source: InputStream, targetFileName: String): File {
        val safeName = validateModelFileName(targetFileName)
        val dir = ensureDirectory()
        val destFile = File(dir, safeName)
        val tmpFile = File(dir, "$safeName.tmp")

        if (tmpFile.exists()) {
            tmpFile.delete()
        }

        try {
            var bytesCopied = 0L
            tmpFile.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    if (read > 0) {
                        out.write(buffer, 0, read)
                        bytesCopied += read
                    }
                }
                out.flush()
            }

            if (bytesCopied <= 0L) {
                throw IOException("Imported model file is empty: $safeName")
            }

            if (!tmpFile.renameTo(destFile)) {
                if (destFile.exists() && !destFile.delete()) {
                    throw IOException("Unable to replace existing model file: ${destFile.absolutePath}")
                }
                if (!tmpFile.renameTo(destFile)) {
                    throw IOException("Failed to rename temporary model file to ${destFile.absolutePath}")
                }
            }
            return destFile
        } finally {
            if (tmpFile.exists()) {
                tmpFile.delete()
            }
        }
    }

    /** Deletes an installed catalog model `.bin` file if present. */
    fun deleteModel(model: WhisperModel): Boolean = deleteModelFile(model.fileName)

    /** Deletes a `.bin` model file inside `no_backup_dir/whisper/` by filename. */
    fun deleteModelFile(fileName: String): Boolean {
        val safeName = validateModelFileName(fileName)
        val target = File(modelsDirectory, safeName)
        return target.isFile && target.delete()
    }

    private fun validateModelFileName(fileName: String): String {
        val trimmed = fileName.trim()
        require(trimmed.isNotEmpty()) { "Model filename must not be blank" }
        require(!trimmed.contains('/') && !trimmed.contains('\\') && !trimmed.contains("..")) {
            "Model filename must be a single path segment: $fileName"
        }
        require(trimmed.endsWith(".bin", ignoreCase = true)) {
            "Model filename must end with .bin: $fileName"
        }
        return trimmed
    }

    companion object {
        const val DEFAULT_SILENCE_THRESHOLD = 0.015f

        /**
         * Returns `true` when [bytes] begins with the 4-byte GGML file magic
         * (`"ggml"` big-endian or `"lmgg"` little-endian).
         */
        @JvmStatic
        fun isValidGgmlHeader(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            val isBigEndianMagic = b0 == 0x67 && b1 == 0x67 && b2 == 0x6D && b3 == 0x6C
            val isLittleEndianMagic = b0 == 0x6C && b1 == 0x6D && b2 == 0x67 && b3 == 0x67
            return isBigEndianMagic || isLittleEndianMagic
        }

        /** Computes root-mean-square amplitude for mono PCM float samples. */
        @JvmStatic
        fun computeRms(samples: FloatArray): Float {
            if (samples.isEmpty()) return 0f
            var sumSq = 0.0
            for (sample in samples) {
                if (sample.isFinite()) {
                    val v = sample.toDouble()
                    sumSq += v * v
                }
            }
            return sqrt(sumSq / samples.size).toFloat()
        }

        /** Returns `true` when [rms] falls below the silence [threshold]. */
        @JvmStatic
        fun isSilence(rms: Float, threshold: Float = DEFAULT_SILENCE_THRESHOLD): Boolean =
            !rms.isFinite() || rms < threshold
    }
}
