package com.example.core

import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class AiReply(
    val text: String,
    val isPlaceholder: Boolean,
    // Kept nullable for compatibility with the existing UI model. Offline replies never set it.
    val requiresFirebaseNotice: String? = null,
)

interface AiRepository {
    suspend fun answerGeneralQuery(query: String): AiReply
}

/**
 * Real on-device GGUF inference through llama.cpp.
 * The model is loaded once and kept in native memory; calls are serialised because
 * a LlamaModel instance is not thread-safe.
 */
class LlamaOfflineAiRepository(
    private val modelsDirectory: File,
    private val modelFileProvider: () -> File?,
) : AiRepository {
    private val mutex = Mutex()
    private var loadedModel: LlamaModel? = null
    private var loadedPath: String? = null

    override suspend fun answerGeneralQuery(query: String): AiReply {
        return try {
            mutex.withLock {
                val modelFile = modelFileProvider()
                    ?: return@withLock AiReply(
                        text = "Offline AI model select nahi hua. Models section mein SmolLM2-360M-Instruct select karein.",
                        isPlaceholder = true,
                    )

                if (!modelFile.isFile || modelFile.length() < 1024L * 1024L) {
                    return@withLock AiReply(
                        text = "Abhi offline AI model download nahi hua. Models section mein SmolLM2-360M-Instruct ko download karein. Download ke baad VANI bina internet ke jawab de sakti hai.",
                        isPlaceholder = true,
                    )
                }

                val model = if (loadedModel?.isLoaded == true && loadedPath == modelFile.absolutePath) {
                    loadedModel!!
                } else {
                    loadedModel?.let(Llama::releaseModel)
                    loadedModel = null
                    loadedPath = null
                    Llama.loadModel(
                        modelPath = modelFile.absolutePath,
                        config = LlamaConfig(
                            contextSize = 1024,
                            threads = 2,
                            gpuLayers = 0,
                            temperature = 0.65f,
                            topP = 0.9f,
                            topK = 40,
                        ),
                    ).also {
                        loadedModel = it
                        loadedPath = modelFile.absolutePath
                    }
                }

                val result = Llama.complete(
                    model = model,
                    prompt = query,
                    systemPrompt = "You are VANI, a helpful offline Hindi and Hinglish assistant. Reply in the same language as the user. Use simple, clear explanations. Be honest when unsure; never invent facts. Keep answers concise unless the user asks for detail. You cannot claim to perform device actions; Android command handling is separate.",
                    maxTokens = 160,
                )
                AiReply(
                    text = result.text.trim().ifBlank { "Is baar jawab generate nahi ho paya. Dobara poochhein." },
                    isPlaceholder = false,
                )
            }
        } catch (e: Exception) {
            AiReply(
                text = "Offline AI abhi start nahi ho paya: ${e.message ?: "model load error"}. Model file aur free memory check karein.",
                isPlaceholder = true,
            )
        }
    }

    /** Call when the app is shutting down or the user changes/removes the model. */
    fun release() {
        loadedModel?.let(Llama::releaseModel)
        loadedModel = null
        loadedPath = null
    }
}
