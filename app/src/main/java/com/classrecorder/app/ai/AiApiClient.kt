package com.classrecorder.app.ai

import com.classrecorder.app.data.prefs.AiLlmProvider
import com.classrecorder.app.domain.TranscriptChunker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

class AiApiException(
    val statusCode: Int,
    override val message: String,
    val retryAfterSeconds: Long? = null
) : IOException(message)

object AiApiClient {

    private const val GROQ_TRANSCRIPTION_URL = "https://api.groq.com/openai/v1/audio/transcriptions"
    private const val GROQ_CHAT_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_MODELS_URL = "https://api.groq.com/openai/v1/models"

    private const val NIM_CHAT_URL = "https://integrate.api.nvidia.com/v1/chat/completions"
    private const val NIM_MODELS_URL = "https://integrate.api.nvidia.com/v1/models"

    private const val OPENROUTER_CHAT_URL = "https://openrouter.ai/api/v1/chat/completions"
    private const val OPENROUTER_MODELS_URL = "https://openrouter.ai/api/v1/models"

    private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"

    suspend fun transcribeWithGroqWhisper(
        apiKey: String,
        audioFile: File,
        model: String,
        promptHint: String = "",
        onStatusUpdate: ((String) -> Unit)? = null
    ): String = executeWithRateLimitRetry(onStatusUpdate = onStatusUpdate) {
        withContext(Dispatchers.IO) {
            if (!audioFile.exists() || audioFile.length() == 0L) {
                throw AiApiException(0, "找不到有效的音訊檔案")
            }

            val boundary = "----ClassRecorder${System.nanoTime()}"
            val cleanModel = model.trim().ifBlank { "whisper-large-v3-turbo" }
            val promptValue = if (promptHint.isNotBlank()) {
                "以下是台灣大學課堂上課語音，請輸出繁體中文，專有名詞維持原文：${promptHint.take(120)}"
            } else {
                "以下是台灣課堂上課錄音，請以繁體中文轉錄。"
            }

            val headerBytes = buildString {
                fun appendField(name: String, value: String) {
                    append("--").append(boundary).append("\r\n")
                    append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
                    append(value).append("\r\n")
                }
                appendField("model", cleanModel)
                appendField("response_format", "verbose_json")
                appendField("language", "zh")
                appendField("prompt", promptValue)
                append("--").append(boundary).append("\r\n")
                append("Content-Disposition: form-data; name=\"file\"; filename=\"")
                    .append(audioFile.name.replace("\"", "_"))
                    .append("\"\r\n")
                append("Content-Type: audio/mp4\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)
            val tailBytes = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
            val totalLength = headerBytes.size.toLong() + audioFile.length() + tailBytes.size.toLong()

            val url = URL(GROQ_TRANSCRIPTION_URL)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                doInput = true
                useCaches = false
                connectTimeout = 20_000
                readTimeout = 240_000
                setFixedLengthStreamingMode(totalLength)
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }

            try {
                BufferedOutputStream(conn.outputStream).use { out ->
                    out.write(headerBytes)
                    val buffer = ByteArray(32 * 1024)
                    FileInputStream(audioFile).use { fis ->
                        while (true) {
                            val read = fis.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                    }
                    out.write(tailBytes)
                    out.flush()
                }

                val code = conn.responseCode
                val body = readResponseBody(conn, isError = code >= 400)
                if (code !in 200..299) {
                    val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                    throw AiApiException(code, extractErrorMessage(code, body, model), retryAfter)
                }
                parseWhisperResponse(body)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun completeText(
        provider: AiLlmProvider,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 2048,
        onStatusUpdate: ((String) -> Unit)? = null
    ): String = executeWithRateLimitRetry(onStatusUpdate = onStatusUpdate) {
        withContext(Dispatchers.IO) {
            val cleanModel = model.trim().ifBlank { provider.defaultModel }
            val cleanKey = apiKey.trim()
            when (provider) {
                AiLlmProvider.GEMINI -> callGemini(cleanKey, cleanModel, systemPrompt, userPrompt, maxTokens)
                AiLlmProvider.GROQ_CHUNKED -> callOpenAiCompatible(
                    endpoint = GROQ_CHAT_URL,
                    apiKey = cleanKey,
                    model = cleanModel,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = maxTokens
                )
                AiLlmProvider.NVIDIA_NIM -> callOpenAiCompatible(
                    endpoint = NIM_CHAT_URL,
                    apiKey = cleanKey,
                    model = cleanModel,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = maxTokens
                )
                AiLlmProvider.OPENROUTER_FREE -> callOpenAiCompatible(
                    endpoint = OPENROUTER_CHAT_URL,
                    apiKey = cleanKey,
                    model = cleanModel,
                    systemPrompt = systemPrompt,
                    userPrompt = userPrompt,
                    maxTokens = maxTokens,
                    extraHeaders = mapOf(
                        "HTTP-Referer" to "https://github.com/marker1111014/class-recorder",
                        "X-Title" to "ClassRecorder"
                    )
                )
            }
        }
    }

    suspend fun fetchAvailableModels(
        provider: AiLlmProvider,
        apiKey: String
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) throw IllegalArgumentException("請先輸入對應的 API Key")

            val (urlStr, headers) = when (provider) {
                AiLlmProvider.GROQ_CHUNKED -> GROQ_MODELS_URL to mapOf("Authorization" to "Bearer $cleanKey")
                AiLlmProvider.NVIDIA_NIM -> NIM_MODELS_URL to mapOf("Authorization" to "Bearer $cleanKey")
                AiLlmProvider.OPENROUTER_FREE -> OPENROUTER_MODELS_URL to mapOf("Authorization" to "Bearer $cleanKey")
                AiLlmProvider.GEMINI -> "$GEMINI_BASE_URL?pageSize=100" to mapOf("x-goog-api-key" to cleanKey)
            }

            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }

            try {
                val code = conn.responseCode
                val body = readResponseBody(conn, isError = code >= 400)
                if (code !in 200..299) {
                    throw AiApiException(code, extractErrorMessage(code, body, provider.defaultModel))
                }
                val models = parseModelsList(provider, body)
                if (models.isEmpty()) throw IllegalStateException("找不到可用的文字模型清單")
                models
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun callOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        extraHeaders: Map<String, String> = emptyMap()
    ): String {
        val payload = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray().apply {
                    if (systemPrompt.isNotBlank()) {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                    }
                    put(JSONObject().put("role", "user").put("content", userPrompt))
                }
            )
            put("temperature", 0.3)
            put("max_tokens", maxTokens)
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            connectTimeout = 20_000
            readTimeout = 150_000
            setRequestProperty("Authorization", "Bearer $apiKey")
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
        }

        try {
            val bytes = payload.toString().toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(bytes.size)
            BufferedOutputStream(conn.outputStream).use { it.write(bytes) }

            val code = conn.responseCode
            val body = readResponseBody(conn, isError = code >= 400)
            if (code !in 200..299) {
                val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                throw AiApiException(code, extractErrorMessage(code, body, model), retryAfter)
            }
            return parseOpenAiChatResponse(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int
    ): String {
        val normalizedModel = model.removePrefix("models/").trim()
        val endpoint = "$GEMINI_BASE_URL/$normalizedModel:generateContent"
        val payload = JSONObject().apply {
            if (systemPrompt.isNotBlank()) {
                put(
                    "system_instruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemPrompt))
                    )
                )
            }
            put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                )
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.3)
                    .put("maxOutputTokens", maxTokens)
            )
        }

        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            connectTimeout = 20_000
            readTimeout = 150_000
            setRequestProperty("x-goog-api-key", apiKey)
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }

        try {
            val bytes = payload.toString().toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(bytes.size)
            BufferedOutputStream(conn.outputStream).use { it.write(bytes) }

            val code = conn.responseCode
            val body = readResponseBody(conn, isError = code >= 400)
            if (code !in 200..299) {
                val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                throw AiApiException(code, extractErrorMessage(code, body, normalizedModel), retryAfter)
            }
            return parseGeminiResponse(body)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun <T> executeWithRateLimitRetry(
        maxRetries: Int = 2,
        onStatusUpdate: ((String) -> Unit)? = null,
        block: suspend () -> T
    ): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: AiApiException) {
                val shouldRetry = (e.statusCode == 429 || e.statusCode in listOf(502, 503, 504)) && attempt < maxRetries
                if (!shouldRetry) throw e
                val waitSeconds = (e.retryAfterSeconds ?: ((attempt + 1) * 15L)).coerceIn(2L, 65L)
                onStatusUpdate?.invoke("觸及 API 頻率限制，等待 ${waitSeconds} 秒後自動重試…")
                delay(waitSeconds * 1000L)
                attempt++
            }
        }
    }

    private fun readResponseBody(conn: HttpURLConnection, isError: Boolean): String {
        val stream = (if (isError) conn.errorStream else conn.inputStream) ?: conn.inputStream ?: return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    internal fun parseWhisperResponse(jsonString: String): String {
        val root = JSONObject(jsonString)
        val segments = root.optJSONArray("segments")
        if (segments != null && segments.length() > 0) {
            val sb = StringBuilder()
            var lastStampSecond = -60
            for (i in 0 until segments.length()) {
                val seg = segments.optJSONObject(i) ?: continue
                val text = seg.optString("text", "").trim()
                if (text.isEmpty()) continue
                val startSec = seg.optDouble("start", 0.0).toInt().coerceAtLeast(0)
                if (startSec - lastStampSecond >= 45 || sb.isEmpty()) {
                    if (sb.isNotEmpty()) sb.append('\n')
                    sb.append('[')
                    sb.append(String.format(Locale.US, "%02d:%02d", startSec / 60, startSec % 60))
                    sb.append("] ")
                    lastStampSecond = startSec
                } else {
                    sb.append(' ')
                }
                sb.append(text)
            }
            val formatted = sb.toString().trim()
            if (formatted.isNotEmpty()) return formatted
        }
        return root.optString("text", "").trim()
    }

    internal fun parseOpenAiChatResponse(jsonString: String): String {
        val root = JSONObject(jsonString)
        val choices = root.optJSONArray("choices")
            ?: throw AiApiException(0, "模型回應格式異常（缺少 choices）")
        if (choices.length() == 0) throw AiApiException(0, "模型未回傳內容")
        val msg = choices.optJSONObject(0)?.optJSONObject("message")
            ?: throw AiApiException(0, "模型回應缺少 message")
        val content = msg.optString("content", "").ifBlank {
            msg.optString("reasoning_content", "")
        }
        val clean = TranscriptChunker.stripThinkingTags(content)
        if (clean.isBlank()) throw AiApiException(0, "模型回傳空白結果")
        return clean
    }

    internal fun parseGeminiResponse(jsonString: String): String {
        val root = JSONObject(jsonString)
        val candidates = root.optJSONArray("candidates")
            ?: throw AiApiException(0, "Gemini 未回傳候選結果")
        if (candidates.length() == 0) throw AiApiException(0, "Gemini 回傳空白")
        val parts = candidates.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: throw AiApiException(0, "Gemini 回傳缺少 content.parts")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val t = part.optString("text", "")
            if (t.isNotEmpty()) sb.append(t)
        }
        val clean = TranscriptChunker.stripThinkingTags(sb.toString())
        if (clean.isBlank()) throw AiApiException(0, "Gemini 回傳內容為空")
        return clean
    }

    internal fun parseModelsList(provider: AiLlmProvider, jsonString: String): List<String> {
        val root = JSONObject(jsonString)
        return when (provider) {
            AiLlmProvider.GEMINI -> {
                val arr = root.optJSONArray("models") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods")
                        var supportsGenerate = false
                        if (methods != null) {
                            for (m in 0 until methods.length()) {
                                if (methods.optString(m) == "generateContent") {
                                    supportsGenerate = true
                                    break
                                }
                            }
                        }
                        if (!supportsGenerate) continue
                        val id = obj.optString("name", "").removePrefix("models/").trim()
                        if (id.contains("gemini") && !id.contains("tts") && !id.contains("image")) {
                            add(id)
                        }
                    }
                }.distinct().sortedDescending()
            }
            AiLlmProvider.GROQ_CHUNKED -> {
                val arr = root.optJSONArray("data") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        if (id.isNotEmpty() &&
                            !id.contains("whisper", ignoreCase = true) &&
                            !id.contains("orpheus", ignoreCase = true) &&
                            !id.contains("guard", ignoreCase = true)
                        ) {
                            add(id)
                        }
                    }
                }.distinct().sorted()
            }
            AiLlmProvider.NVIDIA_NIM -> {
                val arr = root.optJSONArray("data") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        if (id.isNotEmpty() &&
                            !id.contains("whisper", ignoreCase = true) &&
                            !id.contains("embed", ignoreCase = true) &&
                            !id.contains("rerank", ignoreCase = true) &&
                            !id.contains("flux", ignoreCase = true) &&
                            !id.contains("stable-diffusion", ignoreCase = true)
                        ) {
                            add(id)
                        }
                    }
                }.distinct().sorted()
            }
            AiLlmProvider.OPENROUTER_FREE -> {
                val arr = root.optJSONArray("data") ?: return emptyList()
                buildList {
                    add("openrouter/free")
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val id = obj.optString("id", "").trim()
                        val pricing = obj.optJSONObject("pricing")
                        val isZeroPrice = pricing != null &&
                            (pricing.optString("prompt") == "0" || pricing.optDouble("prompt", 1.0) == 0.0) &&
                            (pricing.optString("completion") == "0" || pricing.optDouble("completion", 1.0) == 0.0)
                        if (id.isNotEmpty() && (id.endsWith(":free") || isZeroPrice)) {
                            add(id)
                        }
                    }
                }.distinct()
            }
        }
    }

    internal fun extractErrorMessage(code: Int, body: String, model: String): String {
        val rawMsg = runCatching {
            val root = JSONObject(body)
            val errObj = root.optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("detail").takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()

        return when (code) {
            401 -> "API Key 無效或已過期（401）"
            403 -> "此 API Key 沒有呼叫該模型的權限（403）"
            404 -> "找不到模型「$model」，請於設定點擊「載入模型」更換（404）"
            413 -> "音檔超過單次傳輸限制（413）"
            429 -> "已達免費額度上限，請稍後再試（429）${rawMsg?.let { "：$it" } ?: ""}"
            else -> "請求失敗（HTTP $code）${rawMsg?.let { "：$it" } ?: ""}"
        }
    }
}
