package com.example.core

import java.util.Locale

data class BlueprintSnippet(
    val title: String,
    val subtitle: String,
    val code: String,
)

object KotlinBlueprintProvider {

    fun snippetsForDevice(snapshot: DeviceHardwareSnapshot): List<BlueprintSnippet> {
        val ramStr = String.format(Locale.ROOT, "%.1f", snapshot.totalRamGb)
        val tierModel = when (snapshot.recommendedTier) {
            RamTier.LITE_4GB -> "SmolLM2-360M-Instruct-Q4_K_M.gguf"
            RamTier.BALANCED_6GB -> "qwen2.5-0.5b-instruct-q3_k_m.gguf"
            RamTier.PRO_8GB -> "qwen2.5-0.5b-instruct-q5_k_m.gguf"
        }

        return listOf(
            BlueprintSnippet(
                title = "1. Auto-RAM Detector (This device: $ramStr GB)",
                subtitle = "ActivityManager se sahi <500 MB model automatic chuno",
                code = """
fun pickModelForDevice(context: Context): String {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val mem = ActivityManager.MemoryInfo()
    am.getMemoryInfo(mem)
    val totalGb = mem.totalMem / (1024.0 * 1024.0 * 1024.0)
    return when {
        totalGb >= 6.9 -> "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q5_k_m.gguf"
        totalGb >= 4.9 -> "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q3_k_m.gguf"
        else -> "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf"
    }
}
// Detected on this phone: $tierModel
                """.trimIndent(),
            ),
            BlueprintSnippet(
                title = "2. Hugging Face Downloader (OkHttp)",
                subtitle = "Progress tracking ke saath local filesDir/models/ mein save",
                code = """
suspend fun downloadModel(url: String, outFile: File, onProgress: (Int) -> Unit) =
    withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).build()
        OkHttpClient().newCall(req).execute().use { res ->
            check(res.isSuccessful) { "HTTP ${'$'}{res.code}" }
            val body = res.body ?: error("Empty body")
            val total = body.contentLength().coerceAtLeast(1L)
            var done = 0L
            val buf = ByteArray(16 * 1024)
            body.byteStream().use { inp ->
                outFile.outputStream().use { out ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n == -1) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(((done * 100) / total).toInt())
                    }
                }
            }
        }
    }
                """.trimIndent(),
            ),
            BlueprintSnippet(
                title = "3. Hinglish JSON System Prompt",
                subtitle = "Chhote LLM ko super-smart banane ka Layer-2 prompt",
                code = """
const val VANI_SYSTEM_PROMPT = \"\"\"
User Hinglish mein kuch bhi bole, uska matlab samjho.
Agar woh phone ka koi kaam bol raha hai (jaise battery kam hai
brightness ghatao, neend aa rahi hai alarm lagao, torch on karo),
toh sirf JSON do:
{"cmd":"ALARM","time":"07:00"}
{"cmd":"BRIGHTNESS","level":20}
{"cmd":"TORCH_ON"}
{"cmd":"OPEN_APP","app":"youtube"}
Agar sirf baat kar raha hai, toh pyar se 1-2 line mein jawab do.
\"\"\"
                """.trimIndent(),
            ),
            BlueprintSnippet(
                title = "4. Vosk + Sherpa-ONNX Dependencies",
                subtitle = "Full native C++/ONNX offline audio build.gradle.kts snippet",
                code = """
dependencies {
    // 1. Offline Hindi-Indian English STT (~42 MB model)
    implementation("com.alphacephei:vosk-android:0.3.47")

    // 2. Natural Offline Piper Voice via Sherpa-ONNX (~25 MB .onnx)
    // Add sherpa-onnx AAR into app/libs/
    implementation(files("libs/sherpa-onnx.aar"))

    // 3. On-device LLM (llama.cpp Android JNI wrapper)
    // Load downloaded .gguf from filesDir/models/$tierModel
}
                """.trimIndent(),
            ),
        )
    }
}
