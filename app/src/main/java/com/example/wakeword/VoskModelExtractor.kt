package com.example.wakeword

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

data class VoskModelInfo(
    val isReady: Boolean,
    val directory: File? = null,
    val displayName: String = "Not installed",
)

/**
 * Safely extracts Alpha Cephei Vosk ZIP archives into filesDir/models/vosk_active/
 * (protecting against Zip Slip path traversal) and locates valid acoustic model folders.
 */
object VoskModelExtractor {
    private const val ACTIVE_DIR_NAME = "vosk_active"

    fun findActiveModel(context: Context): VoskModelInfo {
        val modelsRoot = File(context.filesDir, "models")
        if (!modelsRoot.exists()) return VoskModelInfo(false)

        val candidates = listOf(
            File(modelsRoot, ACTIVE_DIR_NAME),
            modelsRoot,
        )
        for (root in candidates) {
            val located = findValidModelDir(root, depth = 0)
            if (located != null) {
                return VoskModelInfo(
                    isReady = true,
                    directory = located,
                    displayName = located.name,
                )
            }
        }
        return VoskModelInfo(false)
    }

    suspend fun extractZip(context: Context, zipFile: File): Result<VoskModelInfo> =
        withContext(Dispatchers.IO) {
            if (!zipFile.exists() || zipFile.length() < 1024L) {
                return@withContext Result.failure(IllegalArgumentException("Vosk zip file missing ya incomplete hai."))
            }
            val modelsRoot = File(context.filesDir, "models").apply { mkdirs() }
            val destRoot = File(modelsRoot, ACTIVE_DIR_NAME)
            if (destRoot.exists()) destRoot.deleteRecursively()
            destRoot.mkdirs()

            val canonicalDest = destRoot.canonicalPath + File.separator

            runCatching {
                ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                    val buffer = ByteArray(16 * 1024)
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val outFile = File(destRoot, entry.name)
                        // Prevent Zip Slip path traversal
                        if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                            throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                        }
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { fos ->
                                while (true) {
                                    val count = zis.read(buffer)
                                    if (count == -1) break
                                    fos.write(buffer, 0, count)
                                }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
                val info = findActiveModel(context)
                if (!info.isReady) {
                    throw IllegalStateException("Extracted zip mein valid Vosk model (am/conf/graph) nahi mila.")
                }
                info
            }.onFailure {
                destRoot.deleteRecursively()
            }
        }

    fun deleteActiveModel(context: Context) {
        val destRoot = File(context.filesDir, "models/$ACTIVE_DIR_NAME")
        if (destRoot.exists()) destRoot.deleteRecursively()
    }

    private fun findValidModelDir(dir: File, depth: Int): File? {
        if (!dir.isDirectory || depth > 3) return null
        val am = File(dir, "am")
        val conf = File(dir, "conf")
        val graph = File(dir, "graph")
        if (am.isDirectory && conf.isDirectory && graph.isDirectory) {
            return dir
        }
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                val found = findValidModelDir(child, depth + 1)
                if (found != null) return found
            }
        }
        return null
    }
}
