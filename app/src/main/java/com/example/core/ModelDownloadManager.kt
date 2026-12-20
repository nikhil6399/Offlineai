package com.example.core

import android.content.Context
import com.example.data.local.ModelAssetDao
import com.example.data.local.ModelAssetEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Real OkHttp streaming downloader for Hugging Face / Alpha Cephei model weight files
 * (.gguf, .onnx, .zip). Strictly downloads passive model data — never executable code.
 */
class ModelDownloadManager(
    private val context: Context,
    private val modelDao: ModelAssetDao,
    private val profiler: DeviceProfiler,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeCalls = ConcurrentHashMap<String, okhttp3.Call>()

    private val _liveProgress = MutableStateFlow<Map<String, DownloadLiveProgress>>(emptyMap())
    val liveProgress: StateFlow<Map<String, DownloadLiveProgress>> = _liveProgress.asStateFlow()

    val modelsDir: File by lazy {
        File(context.filesDir, "models").apply { if (!exists()) mkdirs() }
    }

    suspend fun downloadModel(asset: ModelAssetEntity): Result<File> = withContext(Dispatchers.IO) {
        if (asset.downloadUrl.isBlank() || asset.status == "BUNDLED") {
            return@withContext Result.failure(IllegalArgumentException("Is component ke liye download URL nahi hai."))
        }
        val snap = profiler.snapshot()
        val requiredMb = (asset.sizeMb + 40).toLong()
        if (snap.freeStorageMb in 1 until requiredMb) {
            return@withContext Result.failure(
                IllegalStateException("Storage kam hai (${snap.freeStorageMb} MB free, ~${requiredMb} MB chahiye).")
            )
        }

        val targetFile = File(modelsDir, asset.fileName)
        val tempFile = File(modelsDir, "${asset.fileName}.part")

        updateProgress(
            DownloadLiveProgress(
                modelId = asset.id,
                downloadedBytes = 0L,
                totalBytes = asset.expectedBytes,
                speedMbps = 0f,
                status = "DOWNLOADING",
            )
        )
        modelDao.updateDownloadState(asset.id, "DOWNLOADING", 0L, asset.expectedBytes, null)

        var call: okhttp3.Call? = null
        try {
            coroutineScope {
                activeJobs[asset.id] = coroutineContext[Job]!!
                val request = Request.Builder()
                    .url(asset.downloadUrl.trim())
                    .header("User-Agent", "VaniOfflineAssistant/1.0")
                    .build()

                val activeCall = client.newCall(request)
                call = activeCall
                activeCalls[asset.id] = activeCall
                val response = activeCall.execute()

                if (!response.isSuccessful) {
                    throw IllegalStateException("Server HTTP ${response.code}: URL check karein ya apna Hugging Face link dalein.")
                }

                val body = response.body ?: throw IllegalStateException("Empty response body mila.")
                val totalBytes = body.contentLength().takeIf { it > 0 } ?: asset.expectedBytes

                var downloaded = 0L
                val buffer = ByteArray(16 * 1024)
                var lastEmitTime = System.currentTimeMillis()
                var bytesAtLastEmit = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 250L) {
                                val dtSec = (now - lastEmitTime) / 1000f
                                val dBytes = downloaded - bytesAtLastEmit
                                val speedMb = if (dtSec > 0f) (dBytes / (1024f * 1024f)) / dtSec else 0f
                                updateProgress(
                                    DownloadLiveProgress(
                                        modelId = asset.id,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes,
                                        speedMbps = speedMb,
                                        status = "DOWNLOADING",
                                    )
                                )
                                lastEmitTime = now
                                bytesAtLastEmit = downloaded
                            }
                        }
                        output.flush()
                    }
                }

                if (!isActive) throw CancellationException("Cancelled")

                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                modelDao.updateDownloadState(
                    id = asset.id,
                    status = "DOWNLOADED",
                    downloaded = targetFile.length(),
                    expected = targetFile.length(),
                    path = targetFile.absolutePath,
                )
                clearProgress(asset.id)
                Result.success(targetFile)
            }
        } catch (ce: CancellationException) {
            tempFile.delete()
            modelDao.updateDownloadState(asset.id, "NOT_DOWNLOADED", 0L, asset.expectedBytes, null)
            clearProgress(asset.id)
            Result.failure(ce)
        } catch (e: Exception) {
            tempFile.delete()
            val msg = e.message ?: "Download fail hua. Internet ya Hugging Face URL verify karein."
            modelDao.updateDownloadState(asset.id, "ERROR", 0L, asset.expectedBytes, null)
            updateProgress(
                DownloadLiveProgress(
                    modelId = asset.id,
                    downloadedBytes = 0L,
                    totalBytes = asset.expectedBytes,
                    speedMbps = 0f,
                    status = "ERROR",
                    errorMessage = msg,
                )
            )
            Result.failure(e)
        } finally {
            activeJobs.remove(asset.id)
            activeCalls.remove(asset.id)
            call = null
        }
    }

    fun cancelDownload(modelId: String) {
        activeCalls[modelId]?.cancel()
        activeJobs[modelId]?.cancel()
    }

    suspend fun deleteLocalModel(asset: ModelAssetEntity) = withContext(Dispatchers.IO) {
        cancelDownload(asset.id)
        File(modelsDir, asset.fileName).delete()
        File(modelsDir, "${asset.fileName}.part").delete()
        modelDao.updateDownloadState(asset.id, "NOT_DOWNLOADED", 0L, asset.expectedBytes, null)
        clearProgress(asset.id)
    }

    private fun updateProgress(progress: DownloadLiveProgress) {
        val next = _liveProgress.value.toMutableMap()
        next[progress.modelId] = progress
        _liveProgress.value = next
    }

    private fun clearProgress(modelId: String) {
        val next = _liveProgress.value.toMutableMap()
        next.remove(modelId)
        _liveProgress.value = next
    }
}
