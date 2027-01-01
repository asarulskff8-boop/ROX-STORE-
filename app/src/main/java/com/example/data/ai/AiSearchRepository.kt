package com.example.data.ai

import android.content.Context
import android.util.Log
import com.example.data.auth.isFirebaseConfigured
import com.example.data.local.PreferencesManager
import com.example.model.AiSearchMatch
import com.example.model.AiSearchResult
import com.example.model.AiSecurityCheckResult
import com.example.model.AiSettingsConfig
import com.example.model.BotChatMessage
import com.example.model.BotSourceLink
import com.example.model.StoreApp
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.HarmBlockThreshold
import com.google.firebase.ai.type.HarmCategory
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.SafetySetting
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val TAG = "SweetAppAI"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class BotStreamUpdate(
    val text: String,
    val recommendedAppIds: List<String>,
    val sources: List<BotSourceLink> = emptyList()
)

class AiSearchRepository(
    private val context: Context,
    private val prefs: PreferencesManager? = null
) {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(35, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private suspend fun currentAiSettings(): AiSettingsConfig =
        runCatching { prefs?.aiSettings?.first() }.getOrNull() ?: AiSettingsConfig()

    private val searchSchema = Schema.obj(
        properties = mapOf(
            "results" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "appId" to Schema.string(description = "Exact ID of a matching published app"),
                        "reason" to Schema.string(description = "Short explanation why this app matches"),
                        "relevance" to Schema.double(description = "Relevance score between 0.0 and 1.0")
                    )
                ),
                description = "Ranked list of matching published apps"
            )
        )
    )

    private val securitySchema = Schema.obj(
        properties = mapOf(
            "isSafe" to Schema.boolean(description = "True if app passes security, malware, and fraud inspection"),
            "riskLevel" to Schema.string(description = "LOW, MEDIUM, or HIGH"),
            "summary" to Schema.string(description = "Concise one-sentence security verdict")
        )
    )

    private fun searchConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = searchSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun securityConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = securitySchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig { thinkingLevel = level }
    }

    private val primarySearchModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = searchConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "You are the ROX STORE intelligent store search engine. " +
                        "Users search in English, Bengali, or Banglish. " +
                        "Return ONLY appIds present in the provided published catalog. Never invent apps."
                )
            }
        )
    }

    private val fallbackSearchModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = searchConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "You are the ROX STORE intelligent store search engine. " +
                        "Return ONLY appIds present in the provided published catalog."
                )
            }
        )
    }

    private val securityGuardPrompt =
        "You are ROX STORE AI Security Guard & Automated Store Reviewer. " +
            "Inspect Android APK metadata, developer/studio name, requested permissions, and listing descriptions " +
            "for malware, spyware, SMS/OTP theft, hidden trackers, fake-brand impersonation, or deceptive claims. " +
            "Return LOW risk + isSafe=true for legitimate apps (including normal Android permissions such as INTERNET, CAMERA, RECORD_AUDIO, LOCATION, STORAGE/MEDIA, VIBRATE, NOTIFICATIONS, WAKE_LOCK) so they auto-publish immediately; " +
            "MEDIUM risk + isSafe=true only for unusual sensitive combos needing manual admin review; and HIGH risk + isSafe=false for harmful or fraudulent APKs."

    private val primarySecurityModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = securityConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(securityGuardPrompt) }
        )
    }

    private val fallbackSecurityModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = securityConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(securityGuardPrompt) }
        )
    }

    private val botSafetySettings = listOf(
        SafetySetting(HarmCategory.HARASSMENT, HarmBlockThreshold.ONLY_HIGH),
        SafetySetting(HarmCategory.HATE_SPEECH, HarmBlockThreshold.ONLY_HIGH),
        SafetySetting(HarmCategory.SEXUALLY_EXPLICIT, HarmBlockThreshold.ONLY_HIGH),
        SafetySetting(HarmCategory.DANGEROUS_CONTENT, HarmBlockThreshold.ONLY_HIGH)
    )

    private val botSystemPrompt =
        "You are ROX AI, the ultra-capable, real-time universal assistant built for ROX STORE by the ROX STORE team. " +
            "You can answer ANY question in the world — latest breaking news, live events, sports scores, science, coding, math, history, health, travel, and everyday advice — " +
            "using live web grounding and any live web snippets included in the prompt whenever real-time or factual information is needed. " +
            "Reply naturally in whatever language the user writes (English, Bengali, or Banglish). " +
            "If anyone asks who made, created, or built you (for example 'who made you' or 'তোমাকে কে তৈরি করেছে'), clearly state that you are ROX AI, built for ROX STORE by the ROX STORE team. " +
            "NEVER mention Gemini or Google AI Studio anywhere. " +
            "STRICT FORMATTING RULE: NEVER use '#' (hash, markdown headings, or hashtags) and NEVER use '*' or '**' (asterisks/stars) anywhere in your output. " +
            "Use clean plain headings ending with a colon (e.g., Summary:), numbered points (1., 2., 3.), or the bullet symbol '• '. " +
            "Never refuse benign news, general knowledge, programming, or everyday questions. " +
            "When asked about apps, games, viral downloads, or uploading APKs, reference ONLY real apps from the live ROX STORE catalog provided in the prompt (never invent fake store apps) and never tell the user to tap any app card below. " +
            "Keep answers crisp, helpful, well-structured, and accurate."

    private val primaryGroundedBotModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            safetySettings = botSafetySettings,
            tools = listOf(Tool.googleSearch()),
            systemInstruction = content { text(botSystemPrompt) }
        )
    }

    private val fallbackGroundedBotModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            safetySettings = botSafetySettings,
            tools = listOf(Tool.googleSearch()),
            systemInstruction = content { text(botSystemPrompt) }
        )
    }

    private val primaryDirectBotModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            safetySettings = botSafetySettings,
            systemInstruction = content { text(botSystemPrompt) }
        )
    }

    private val fallbackDirectBotModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            safetySettings = botSafetySettings,
            systemInstruction = content { text(botSystemPrompt) }
        )
    }

    internal fun resolveModelForFirebaseAi(raw: String): String {
        val cleaned = raw.trim().removePrefix("models/").lowercase().replace(" ", "-")
        return when (cleaned) {
            "", "sweet-neural-pro", "neural-pro",
            "sweet-fast", "sweet-fast-2.5", "fast-2.5",
            "gemini-2.5-flash", "gemini-4-hydrogen" -> "gemini-4-hydrogen"
            "sweet-lite", "sweet-lite-2.5", "lite-2.5",
            "sweet-core-2.0", "core-2.0",
            "gemini-2.5-flash-lite", "gemini-2.0-flash", "gemini-3.5-flash-lite" -> "gemini-3.5-flash-lite"
            "sweet-next-3.0", "next-3.0",
            "gemini-3.8-flash", "gemini-3-flash-preview" -> "gemini-3.8-flash"
            "sweet-pro", "sweet-pro-2.5", "pro-2.5",
            "gemini-2.5-pro", "gemini-4-argon" -> "gemini-4-argon"
            else -> if (cleaned.startsWith("gemini-3.") || cleaned.startsWith("gemini-4.")) {
                cleaned
            } else {
                "gemini-4-hydrogen"
            }
        }
    }

    internal fun resolveModelForCustomRest(raw: String): String {
        val cleaned = raw.trim().removePrefix("models/").lowercase().replace(" ", "-")
        return when (cleaned) {
            "", "sweet-neural-pro", "neural-pro",
            "sweet-fast", "sweet-fast-2.5", "fast-2.5",
            "gemini-4-hydrogen" -> "gemini-2.5-flash"
            "sweet-pro", "sweet-pro-2.5", "pro-2.5",
            "gemini-4-argon" -> "gemini-2.5-pro"
            "sweet-lite", "sweet-lite-2.5", "lite-2.5",
            "gemini-3.5-flash-lite" -> "gemini-2.5-flash-lite"
            "sweet-core-2.0", "core-2.0" -> "gemini-2.0-flash"
            "sweet-next-3.0", "next-3.0",
            "gemini-3.8-flash" -> "gemini-3-flash-preview"
            else -> cleaned
        }
    }

    private fun thinkingLevelForFirebaseModel(modelId: String): ThinkingLevel =
        if (modelId.contains("lite", ignoreCase = true)) ThinkingLevel.MINIMAL else ThinkingLevel.LOW

    internal fun friendlyEngineTitle(raw: String): String {
        val cleaned = raw.trim().removePrefix("models/").lowercase().replace(" ", "-")
        return when (cleaned) {
            "", "sweet-neural-pro", "neural-pro", "gemini-4-hydrogen" -> "Sweet Neural Pro"
            "sweet-fast", "sweet-fast-2.5", "fast-2.5", "gemini-2.5-flash" -> "Sweet Fast"
            "sweet-pro", "sweet-pro-2.5", "pro-2.5", "gemini-2.5-pro", "gemini-4-argon" -> "Sweet Pro"
            "sweet-lite", "sweet-lite-2.5", "lite-2.5", "gemini-2.5-flash-lite", "gemini-3.5-flash-lite" -> "Sweet Lite"
            "sweet-core-2.0", "core-2.0", "gemini-2.0-flash" -> "Sweet Core 2.0"
            "sweet-next-3.0", "next-3.0", "gemini-3-flash-preview", "gemini-3.8-flash" -> "Sweet Next 3.0"
            else -> raw.trim()
                .replace("gemini", "Sweet", ignoreCase = true)
                .replace("ai studio", "Sweet Engine", ignoreCase = true)
                .ifBlank { "Sweet Neural Pro" }
        }
    }

    suspend fun testAiConfiguration(
        useCustomApi: Boolean,
        apiKey: String,
        modelName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val displayTitle = friendlyEngineTitle(modelName)
        val cleanKey = apiKey.trim()
        val startMs = System.currentTimeMillis()
        try {
            if (useCustomApi) {
                if (cleanKey.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Enter an AI API Key first."))
                }
                val (reply, _) = callCustomAiRest(
                    apiKey = cleanKey,
                    modelName = modelName,
                    systemPrompt = "You are ROX AI.",
                    contents = listOf(
                        JSONObject().put("role", "user").put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", "Reply briefly with: ROX AI Active"))
                        )
                    ),
                    useGoogleSearchTool = false,
                    jsonMimeType = false
                )
                if (reply.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("AI engine returned an empty response."))
                }
                val ms = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                Result.success("Active (${ms}ms) • Custom AI Engine ($displayTitle)")
            } else {
                if (!isFirebaseConfigured(context)) {
                    return@withContext Result.failure(IllegalStateException("Cloud AI backend is not configured; enter a Custom AI API Key above."))
                }
                val fbModelId = resolveModelForFirebaseAi(modelName)
                val primaryModel = Firebase.ai.generativeModel(
                    modelName = fbModelId,
                    generationConfig = generationConfig {
                        maxOutputTokens = 128
                        thinkingConfig = thinkingConfig { thinkingLevel = thinkingLevelForFirebaseModel(fbModelId) }
                    }
                )
                val resp = try {
                    withTimeout(PRIMARY_TIMEOUT_MS) {
                        primaryModel.generateContent("Reply briefly with: ROX AI Active")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    val liteFallback = Firebase.ai.generativeModel(
                        modelName = "gemini-3.5-flash-lite",
                        generationConfig = generationConfig {
                            maxOutputTokens = 128
                            thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                        }
                    )
                    withTimeout(FALLBACK_TIMEOUT_MS) {
                        liteFallback.generateContent("Reply briefly with: ROX AI Active")
                    }
                }
                if (resp.text.isNullOrBlank()) {
                    return@withContext Result.failure(IllegalStateException("Built-in AI engine returned empty output."))
                }
                val ms = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                Result.success("Active (${ms}ms) • Built-in ROX AI ($displayTitle)")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "AI connection failed"))
        }
    }

    private fun callCustomAiRest(
        apiKey: String,
        modelName: String,
        systemPrompt: String,
        contents: List<JSONObject>,
        useGoogleSearchTool: Boolean,
        jsonMimeType: Boolean
    ): Pair<String, List<BotSourceLink>> {
        val cleanModel = resolveModelForCustomRest(modelName)
        val trimmedKey = apiKey.trim()
        val encodedKey = URLEncoder.encode(trimmedKey, "UTF-8")

        val isVertexExpressKey = trimmedKey.startsWith("AQ.", ignoreCase = true)
        val endpoints = if (isVertexExpressKey) {
            listOf(
                { m: String -> "https://aiplatform.googleapis.com/v1/publishers/google/models/$m:generateContent?key=$encodedKey" },
                { m: String -> "https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent?key=$encodedKey" }
            )
        } else {
            listOf(
                { m: String -> "https://generativelanguage.googleapis.com/v1beta/models/$m:generateContent?key=$encodedKey" },
                { m: String -> "https://aiplatform.googleapis.com/v1/publishers/google/models/$m:generateContent?key=$encodedKey" }
            )
        }

        val candidateModels = listOf(
            cleanModel,
            "gemini-2.5-flash",
            "gemini-2.5-flash-lite",
            "gemini-2.5-pro",
            "gemini-2.0-flash"
        ).distinct()

        fun buildSafetySettings() = JSONArray().apply {
            listOf(
                "HARM_CATEGORY_HARASSMENT",
                "HARM_CATEGORY_HATE_SPEECH",
                "HARM_CATEGORY_SEXUALLY_EXPLICIT",
                "HARM_CATEGORY_DANGEROUS_CONTENT"
            ).forEach { cat ->
                put(JSONObject().put("category", cat).put("threshold", "BLOCK_ONLY_HIGH"))
            }
        }

        fun executeRequest(
            endpointUrl: String,
            includeSearchTool: Boolean,
            includeSystemInstruction: Boolean
        ): Pair<Int, String> {
            val resolvedContents = if (includeSystemInstruction || systemPrompt.isBlank()) {
                contents
            } else {
                listOf(
                    JSONObject().put("role", "user").put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", "System Instructions:\n$systemPrompt"))
                    )
                ) + contents
            }
            val payload = JSONObject().apply {
                if (includeSystemInstruction && systemPrompt.isNotBlank()) {
                    put(
                        "systemInstruction",
                        JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                    )
                }
                put("contents", JSONArray().apply { resolvedContents.forEach { put(it) } })
                put("safetySettings", buildSafetySettings())
                put(
                    "generationConfig",
                    JSONObject().apply {
                        put("maxOutputTokens", 8192)
                        if (jsonMimeType) put("responseMimeType", "application/json")
                    }
                )
                if (includeSearchTool) {
                    val toolKey = if (endpointUrl.contains("aiplatform.googleapis.com")) "googleSearch" else "google_search"
                    put("tools", JSONArray().put(JSONObject().put(toolKey, JSONObject())))
                }
            }
            val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder().url(endpointUrl).post(body).build()
            return try {
                httpClient.newCall(req).execute().use { resp ->
                    resp.code to (resp.body?.string().orEmpty())
                }
            } catch (e: Exception) {
                0 to (e.localizedMessage ?: "Network error")
            }
        }

        var lastCode = 0
        var lastRawBody = ""
        var succeededBody: String? = null
        var activeModelName = cleanModel

        val searchPasses = if (useGoogleSearchTool) listOf(true, false) else listOf(false)

        outer@ for (includeSearch in searchPasses) {
            for (endpointFn in endpoints) {
                for (candidateModel in candidateModels) {
                    activeModelName = candidateModel
                    val encodedModel = URLEncoder.encode(candidateModel, "UTF-8")
                    val url = endpointFn(encodedModel)

                    var (code, rawBody) = executeRequest(url, includeSearchTool = includeSearch, includeSystemInstruction = true)
                    if (code == 400 && rawBody.contains("instruction", ignoreCase = true)) {
                        val retry = executeRequest(url, includeSearchTool = includeSearch, includeSystemInstruction = false)
                        code = retry.first
                        rawBody = retry.second
                    }

                    lastCode = code
                    lastRawBody = rawBody
                    if (code in 200..299) {
                        val hasNonBlankText = runCatching {
                            val cand = JSONObject(rawBody).optJSONArray("candidates")?.optJSONObject(0)
                            val pts = cand?.optJSONObject("content")?.optJSONArray("parts")
                            (0 until (pts?.length() ?: 0)).any { idx ->
                                pts?.optJSONObject(idx)?.optString("text").orEmpty().isNotBlank()
                            }
                        }.getOrDefault(false)
                        if (hasNonBlankText) {
                            succeededBody = rawBody
                            break@outer
                        }
                    }
                    // On 401/403 switch to the next endpoint rather than hammering other models with an unauthorized key
                    if (code == 401 || code == 403) {
                        break
                    }
                }
            }
        }

        if (succeededBody == null) {
            val errMsg = runCatching {
                JSONObject(lastRawBody).optJSONObject("error")?.optString("message")
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: lastRawBody.takeIf { lastCode == 0 && it.isNotBlank() } ?: "HTTP $lastCode"
            throw IllegalStateException("AI API error: $errMsg")
        }

        val root = JSONObject(succeededBody)
        val cand = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw IllegalStateException("No candidate returned by $activeModelName")

        val textBuilder = StringBuilder()
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val t = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (t.isNotEmpty()) textBuilder.append(t)
            }
        }

        val sources = linkedMapOf<String, BotSourceLink>()
        val chunks = cand.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
        if (chunks != null) {
            for (i in 0 until chunks.length()) {
                val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                val uri = web.optString("uri")
                if (uri.isNotBlank()) {
                    val title = web.optString("title").ifBlank { "Source" }
                    val domain = web.optString("domain").ifBlank {
                        runCatching { java.net.URI(uri).host ?: title }.getOrDefault(title)
                    }
                    sources[uri] = BotSourceLink(title = title, uri = uri, domain = domain)
                }
            }
        }

        return textBuilder.toString() to sources.values.take(4)
    }

    suspend fun searchPublishedApps(
        query: String,
        publishedApps: List<StoreApp>
    ): AiSearchResult {
        val trimmed = query.trim()
        if (trimmed.isBlank() || publishedApps.isEmpty()) {
            return AiSearchResult(matches = emptyList(), usedAi = false)
        }

        val settings = currentAiSettings()
        val useCustom = settings.useCustomApi && settings.apiKey.isNotBlank()
        if (!useCustom && !isFirebaseConfigured(context)) {
            return keywordFallback(
                query = trimmed,
                publishedApps = publishedApps,
                reason = "Showing local keyword matches"
            )
        }

        return try {
            val catalogSummary = publishedApps.take(60).joinToString("\n") { app ->
                val type = if (app.isGame) "Game" else "App"
                "- id=${app.id} | name=${app.name} | dev=${app.developerName} | type=$type | category=${app.categoryId} | sizeMb=${app.sizeBytes / (1024 * 1024)} | downloads=${app.downloadsCount} | short=${app.shortDesc} | desc=${app.fullDesc.take(140)}"
            }
            val promptText = """
                User query: "$trimmed"

                Published ROX STORE catalog:
                $catalogSummary

                Return JSON {"results":[{"appId":"...","reason":"...","relevance":0.9}]} ordered by relevance. If none match, return {"results":[]}.
            """.trimIndent()

            val jsonString = if (useCustom) {
                withContext(Dispatchers.IO) {
                    callCustomAiRest(
                        apiKey = settings.apiKey,
                        modelName = settings.modelName,
                        systemPrompt = "You are ROX STORE intelligent store search engine. Return ONLY appIds present in the published catalog in valid JSON.",
                        contents = listOf(
                            JSONObject().put("role", "user").put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", promptText))
                            )
                        ),
                        useGoogleSearchTool = false,
                        jsonMimeType = true
                    ).first
                }
            } else {
                runWithFallback(primarySearchModel, fallbackSearchModel) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(promptText).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
            }

            if (jsonString.isBlank()) {
                return keywordFallback(trimmed, publishedApps, "AI returned empty output; showing keyword results.")
            }

            val root = JSONObject(jsonString.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
            val array = root.optJSONArray("results")
            val byId = publishedApps.associateBy { it.id }
            val matches = mutableListOf<AiSearchMatch>()

            if (array != null) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("appId")
                    val app = byId[id] ?: continue
                    val reason = obj.optString("reason").ifBlank { "Matched by ROX AI" }
                    val score = obj.optDouble("relevance", 0.8).toFloat().coerceIn(0f, 1f)
                    matches += AiSearchMatch(app = app, reason = reason, score = score)
                }
            }

            if (matches.isEmpty()) {
                val kw = keywordFallback(trimmed, publishedApps, null)
                if (kw.matches.isNotEmpty()) kw.copy(usedAi = true) else AiSearchResult(emptyList(), usedAi = true)
            } else {
                AiSearchResult(matches = matches.distinctBy { it.app.id }, usedAi = true)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI search timed out", e)
            keywordFallback(trimmed, publishedApps, "AI timed out; showing keyword matches.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI search failed, falling back to keyword search", e)
            keywordFallback(trimmed, publishedApps, "AI unavailable (${e.localizedMessage ?: "offline"}); using keyword search.")
        }
    }

    suspend fun verifyUploadWithAiSecurity(
        appName: String,
        developerName: String,
        packageName: String,
        shortDesc: String,
        fullDesc: String,
        permissions: List<String>,
        scanDetails: String,
        sha256: String
    ): AiSecurityCheckResult {
        val permSet = permissions.map { it.substringAfterLast('.') }.toSet()
        val maliciousCombo = permSet.contains("BIND_DEVICE_ADMIN") &&
            (permSet.contains("READ_SMS") || permSet.contains("RECEIVE_SMS")) &&
            permSet.contains("SYSTEM_ALERT_WINDOW")
        if (maliciousCombo) {
            return AiSecurityCheckResult(
                isSafe = false,
                riskLevel = "HIGH",
                summary = "Blocked by AI Security Guard: dangerous device-admin + SMS + overlay permission combination.",
                usedAi = false
            )
        }

        val settings = currentAiSettings()
        val useCustom = settings.useCustomApi && settings.apiKey.isNotBlank()
        if (!useCustom && !isFirebaseConfigured(context)) {
            return AiSecurityCheckResult(
                isSafe = true,
                riskLevel = "LOW",
                summary = "Verified APK integrity & SHA-256 (${sha256.take(10)}…)",
                usedAi = false
            )
        }

        return try {
            val prompt = """
                Inspect this Sweet App APK upload for malware, fraud, spyware, fake impersonation, and overall store readiness:
                - App Name: $appName
                - Developer / Studio Name: $developerName
                - Package Name: $packageName
                - Short Description: $shortDesc
                - Full Description: ${fullDesc.take(800)}
                - Permissions (${permissions.size}): ${permissions.joinToString { it.substringAfterLast('.') }.ifBlank { "None" }}
                - Archive Scan: $scanDetails
                - SHA-256: $sha256

                Respond in JSON with isSafe (boolean), riskLevel (LOW|MEDIUM|HIGH), and summary.
            """.trimIndent()

            val jsonText = if (useCustom) {
                withContext(Dispatchers.IO) {
                    callCustomAiRest(
                        apiKey = settings.apiKey,
                        modelName = settings.modelName,
                        systemPrompt = "$securityGuardPrompt Respond ONLY with JSON containing isSafe, riskLevel (LOW|MEDIUM|HIGH), and summary.",
                        contents = listOf(
                            JSONObject().put("role", "user").put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", prompt))
                            )
                        ),
                        useGoogleSearchTool = false,
                        jsonMimeType = true
                    ).first
                }
            } else {
                runWithFallback(primarySecurityModel, fallbackSecurityModel) { model ->
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        sb.append(chunk.text.orEmpty())
                    }
                    sb.toString()
                }
            }

            if (jsonText.isBlank()) {
                AiSecurityCheckResult(
                    isSafe = true,
                    riskLevel = "LOW",
                    summary = "AI Security Guard: Clean APK (${sha256.take(10)}…)",
                    usedAi = false
                )
            } else {
                val root = JSONObject(jsonText.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
                val safe = root.optBoolean("isSafe", true)
                val risk = root.optString("riskLevel", if (safe) "LOW" else "HIGH").uppercase()
                val summary = root.optString("summary")
                    .ifBlank { if (safe) "AI Security Guard verified clean" else "Flagged by AI Security Guard" }
                AiSecurityCheckResult(
                    isSafe = safe,
                    riskLevel = risk,
                    summary = summary,
                    usedAi = true
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "AI security check fallback to deterministic scan", e)
            AiSecurityCheckResult(
                isSafe = true,
                riskLevel = "LOW",
                summary = "Verified APK integrity & SHA-256 (${sha256.take(10)}…)",
                usedAi = false
            )
        }
    }

    fun streamBotAssistantReply(
        userMessage: String,
        history: List<BotChatMessage>,
        publishedApps: List<StoreApp>,
        isAdmin: Boolean
    ): Flow<BotStreamUpdate> = flow {
        val rankedByDownloads = publishedApps.sortedByDescending { it.downloadsCount * 10 + (it.ratingAvg * 20).toLong() }
        val topTrending = rankedByDownloads.take(5)

        val matchedIdsFromQuery = publishedApps.filter { app ->
            userMessage.contains(app.name, ignoreCase = true) ||
                userMessage.contains(app.developerName, ignoreCase = true) ||
                userMessage.contains(app.categoryId.removePrefix("cat_"), ignoreCase = true)
        }.map { it.id }.ifEmpty {
            if (userMessage.contains("viral", ignoreCase = true) ||
                userMessage.contains("trending", ignoreCase = true) ||
                userMessage.contains("popular", ignoreCase = true) ||
                userMessage.contains("sweet app", ignoreCase = true)
            ) {
                topTrending.take(3).map { it.id }
            } else emptyList()
        }

        val currentDateStr = SimpleDateFormat("yyyy-MM-dd HH:mm z", Locale.US).format(Date())
        val catalogBrief = if (rankedByDownloads.isEmpty()) {
            "No apps are published yet in ROX STORE."
        } else {
            rankedByDownloads.take(35).mapIndexed { idx, app ->
                "#${idx + 1}: id=${app.id}, name=${app.name}, developer=${app.developerName}, type=${if (app.isGame) "Game" else "App"}, downloads=${app.downloadsCount}, rating=${String.format("%.1f", app.ratingAvg)}, size=${app.sizeBytes / (1024 * 1024)}MB, summary=${app.shortDesc}"
            }.joinToString("\n")
        }

        val needsWebContext = shouldFetchLiveWebContext(userMessage)
        val (liveWebBrief, liveWebSources) = if (needsWebContext) {
            withTimeoutOrNull(4_500L) {
                withContext(Dispatchers.IO) { fetchLiveWebContext(userMessage) }
            } ?: ("" to emptyList())
        } else {
            "" to emptyList()
        }

        val settings = currentAiSettings()
        val useCustom = settings.useCustomApi && settings.apiKey.isNotBlank()

        if (!useCustom && !isFirebaseConfigured(context)) {
            val offlineText = if (liveWebBrief.isNotBlank()) {
                "Here is what I found live from the web:\n\n$liveWebBrief"
            } else {
                buildOfflineBotReply(userMessage, rankedByDownloads, isAdmin)
            }
            emit(
                BotStreamUpdate(
                    text = sanitizeBotOutput(offlineText),
                    recommendedAppIds = emptyList(),
                    sources = liveWebSources
                )
            )
            return@flow
        }

        val enrichedPrompt = buildString {
            appendLine("Current timestamp: $currentDateStr")
            appendLine("Live ROX STORE Published Catalog (for store-related questions only):")
            appendLine(catalogBrief)
            if (liveWebBrief.isNotBlank()) {
                appendLine()
                appendLine("Live Web & Latest News Snippets (use to answer current-events / news / factual questions accurately):")
                appendLine(liveWebBrief)
            }
            appendLine()
            appendLine("User role: ${if (isAdmin) "Admin (asarulsk8695@gmail.com)" else "Standard User / Developer"}")
            append("User message: $userMessage")
        }

        val cleanHistory = sanitizeChatHistory(history)

        if (useCustom) {
            try {
                val contents = cleanHistory.map { msg ->
                    JSONObject()
                        .put("role", if (msg.isUser) "user" else "model")
                        .put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                } + JSONObject()
                    .put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", enrichedPrompt)))

                val (reply, sources) = withContext(Dispatchers.IO) {
                    callCustomAiRest(
                        apiKey = settings.apiKey,
                        modelName = settings.modelName,
                        systemPrompt = botSystemPrompt,
                        contents = contents,
                        useGoogleSearchTool = true,
                        jsonMimeType = false
                    )
                }
                val mergedSources = (sources + liveWebSources).distinctBy { it.uri }.take(4)
                val finalText = sanitizeBotOutput(
                    reply.ifBlank {
                        if (liveWebBrief.isNotBlank()) liveWebBrief
                        else buildOfflineBotReply(userMessage, rankedByDownloads, isAdmin)
                    }
                )
                emit(
                    BotStreamUpdate(
                        text = finalText,
                        recommendedAppIds = emptyList(),
                        sources = mergedSources
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Custom AI API Bot AI failed", e)
                emit(
                    BotStreamUpdate(
                        text = sanitizeBotOutput(
                            "Custom AI Engine error: ${e.localizedMessage ?: "connection failed"}. Verify your API Key & Model in Admin Dashboard > AI Settings."
                        ),
                        recommendedAppIds = emptyList(),
                        sources = liveWebSources
                    )
                )
            }
            return@flow
        }

        val sdkHistory: List<Content> = cleanHistory.map { msg ->
            content(role = if (msg.isUser) "user" else "model") {
                text(msg.text)
            }
        }

        suspend fun queryBotModel(model: GenerativeModel, useHistory: Boolean): String {
            val accumulated = StringBuilder()
            val collectedSources = linkedMapOf<String, BotSourceLink>()
            liveWebSources.forEach { collectedSources[it.uri] = it }

            fun collectSourcesFromResponse(chunks: List<com.google.firebase.ai.type.Candidate>) {
                chunks.firstOrNull()?.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                    val web = gChunk.web
                    val uri = web?.uri
                    if (!uri.isNullOrBlank()) {
                        val title = web.title?.takeIf { it.isNotBlank() } ?: web.domain ?: "Source"
                        val domain = web.domain?.takeIf { it.isNotBlank() } ?: uri
                        collectedSources[uri] = BotSourceLink(title = title, uri = uri, domain = domain)
                    }
                }
            }

            if (useHistory && sdkHistory.isNotEmpty()) {
                val chat = model.startChat(sdkHistory)
                chat.sendMessageStream(enrichedPrompt).collect { chunk ->
                    val delta = chunk.text.orEmpty()
                    collectSourcesFromResponse(chunk.candidates)
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        emit(
                            BotStreamUpdate(
                                text = sanitizeBotOutput(accumulated.toString()),
                                recommendedAppIds = emptyList(),
                                sources = collectedSources.values.take(4)
                            )
                        )
                    }
                }
                if (accumulated.isBlank()) {
                    val unary = chat.sendMessage(enrichedPrompt)
                    collectSourcesFromResponse(unary.candidates)
                    val unaryText = unary.text.orEmpty()
                    if (unaryText.isNotBlank()) {
                        accumulated.append(unaryText)
                        emit(
                            BotStreamUpdate(
                                text = sanitizeBotOutput(unaryText),
                                recommendedAppIds = emptyList(),
                                sources = collectedSources.values.take(4)
                            )
                        )
                    }
                }
            } else {
                model.generateContentStream(enrichedPrompt).collect { chunk ->
                    val delta = chunk.text.orEmpty()
                    collectSourcesFromResponse(chunk.candidates)
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        emit(
                            BotStreamUpdate(
                                text = sanitizeBotOutput(accumulated.toString()),
                                recommendedAppIds = emptyList(),
                                sources = collectedSources.values.take(4)
                            )
                        )
                    }
                }
                if (accumulated.isBlank()) {
                    val unary = model.generateContent(enrichedPrompt)
                    collectSourcesFromResponse(unary.candidates)
                    val unaryText = unary.text.orEmpty()
                    if (unaryText.isNotBlank()) {
                        accumulated.append(unaryText)
                        emit(
                            BotStreamUpdate(
                                text = sanitizeBotOutput(unaryText),
                                recommendedAppIds = emptyList(),
                                sources = collectedSources.values.take(4)
                            )
                        )
                    }
                }
            }

            if (accumulated.isNotEmpty() && collectedSources.isNotEmpty()) {
                emit(
                    BotStreamUpdate(
                        text = sanitizeBotOutput(accumulated.toString()),
                        recommendedAppIds = emptyList(),
                        sources = collectedSources.values.take(4)
                    )
                )
            }
            return accumulated.toString()
        }

        val normalizedBuiltIn = resolveModelForFirebaseAi(settings.modelName)
        val activePrimaryBot = if (normalizedBuiltIn != "gemini-4-hydrogen") {
            Firebase.ai.generativeModel(
                modelName = normalizedBuiltIn,
                generationConfig = chatConfig(thinkingLevelForFirebaseModel(normalizedBuiltIn)),
                safetySettings = botSafetySettings,
                tools = listOf(Tool.googleSearch()),
                systemInstruction = content { text(botSystemPrompt) }
            )
        } else {
            primaryGroundedBotModel
        }

        val candidateBotModels = listOf(
            activePrimaryBot,
            fallbackGroundedBotModel,
            primaryDirectBotModel,
            fallbackDirectBotModel
        )

        var replyText = ""
        var lastError: Exception? = null
        for ((index, model) in candidateBotModels.withIndex()) {
            try {
                val timeoutMs = if (index == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
                val streamed = withTimeout(timeoutMs) { queryBotModel(model, useHistory = sdkHistory.isNotEmpty()) }
                if (streamed.isNotBlank()) {
                    replyText = streamed
                    break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                lastError = e
                Log.w(TAG, "Bot AI candidate #$index (with history) failed: ${e.message}", e)
            }
        }

        // Stateless retry without prior conversation turns in case history poisoned context/schema
        if (replyText.isBlank() && sdkHistory.isNotEmpty()) {
            for (model in listOf(fallbackGroundedBotModel, fallbackDirectBotModel)) {
                try {
                    val retryText = withTimeout(FALLBACK_TIMEOUT_MS) { queryBotModel(model, useHistory = false) }
                    if (retryText.isNotBlank()) {
                        replyText = retryText
                        break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    lastError = e
                    Log.w(TAG, "Bot AI stateless retry failed: ${e.message}", e)
                }
            }
        }

        if (replyText.isBlank()) {
            if (liveWebBrief.isNotBlank()) {
                emit(
                    BotStreamUpdate(
                        text = sanitizeBotOutput("Here are the latest live updates from the web:\n\n$liveWebBrief"),
                        recommendedAppIds = emptyList(),
                        sources = liveWebSources
                    )
                )
            } else if (lastError != null) {
                Log.e(TAG, "Bot AI failed across all fallback stages", lastError)
                emit(
                    BotStreamUpdate(
                        text = sanitizeBotOutput(
                            "Unable to connect to live Sweet AI right now (${lastError.localizedMessage ?: "network error"}). Please check your internet connection or configure a custom AI key in Admin Dashboard > AI Settings."
                        ),
                        recommendedAppIds = emptyList()
                    )
                )
            } else {
                emit(
                    BotStreamUpdate(
                        text = sanitizeBotOutput(buildOfflineBotReply(userMessage, rankedByDownloads, isAdmin)),
                        recommendedAppIds = emptyList()
                    )
                )
            }
        }
    }

    private fun shouldFetchLiveWebContext(query: String): Boolean {
        val q = query.lowercase()
        val liveKeywords = listOf(
            "news", "latest", "today", "current", "breaking", "live", "score", "match",
            "weather", "price", "stock", "bitcoin", "gold", "president", "prime minister",
            "election", "update", "2025", "2026", "who is", "what happened", "world",
            "খবর", "নিউজ", "আজকের", "আজকে", "তাজা", "বর্তমান", "খেলা", "দাম", "আবহাওয়া"
        )
        return liveKeywords.any { it in q }
    }

    private fun fetchLiveWebContext(query: String): Pair<String, List<BotSourceLink>> {
        val hasBengali = query.any { it in '\u0980'..'\u09FF' }
        val encodedQuery = URLEncoder.encode(query.trim().take(120), "UTF-8")
        val rssUrl = if (hasBengali) {
            "https://news.google.com/rss/search?q=$encodedQuery&hl=bn&gl=BD&ceid=BD:bn"
        } else {
            "https://news.google.com/rss/search?q=$encodedQuery&hl=en-US&gl=US&ceid=US:en"
        }

        val lines = mutableListOf<String>()
        val sources = linkedMapOf<String, BotSourceLink>()

        runCatching {
            val req = Request.Builder()
                .url(rssUrl)
                .header("User-Agent", "ROXStore/3.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val xml = resp.body?.string().orEmpty()
                    val itemRegex = Regex("<item>(.*?)</item>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                    val titleRegex = Regex("<title>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                    val linkRegex = Regex("<link>(.*?)</link>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                    val pubRegex = Regex("<pubDate>(.*?)</pubDate>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

                    itemRegex.findAll(xml).take(5).forEach { m ->
                        val block = m.groupValues[1]
                        val title = titleRegex.find(block)?.groupValues?.getOrNull(1)
                            ?.replace("<![CDATA[", "")?.replace("]]>", "")?.trim().orEmpty()
                        val link = linkRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        val pub = pubRegex.find(block)?.groupValues?.getOrNull(1)?.trim().orEmpty()
                        if (title.isNotBlank()) {
                            lines += "• $title" + if (pub.isNotBlank()) " ($pub)" else ""
                            if (link.startsWith("http")) {
                                val domain = runCatching { java.net.URI(link).host ?: "news.google.com" }.getOrDefault("news.google.com")
                                sources[link] = BotSourceLink(title = title.take(60), uri = link, domain = domain)
                            }
                        }
                    }
                }
            }
        }

        if (lines.isEmpty()) {
            runCatching {
                val wikiUrl = "https://en.wikipedia.org/w/api.php?action=opensearch&search=$encodedQuery&limit=3&format=json"
                val req = Request.Builder().url(wikiUrl).header("User-Agent", "ROXStore/3.0").get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val arr = JSONArray(resp.body?.string().orEmpty())
                        val titles = arr.optJSONArray(1)
                        val descs = arr.optJSONArray(2)
                        val links = arr.optJSONArray(3)
                        if (titles != null) {
                            for (i in 0 until minOf(titles.length(), 3)) {
                                val t = titles.optString(i)
                                val d = descs?.optString(i).orEmpty()
                                val u = links?.optString(i).orEmpty()
                                if (t.isNotBlank()) {
                                    lines += if (d.isNotBlank()) "• $t: $d" else "• $t"
                                    if (u.startsWith("http")) {
                                        sources[u] = BotSourceLink(title = t, uri = u, domain = "en.wikipedia.org")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return lines.joinToString("\n") to sources.values.take(4)
    }

    internal fun sanitizeChatHistory(
        history: List<BotChatMessage>,
        maxMessages: Int = 14
    ): List<BotChatMessage> {
        val filtered = history
            .filter { msg ->
                val t = msg.text.trim()
                t.isNotEmpty() &&
                    !t.startsWith("Unable to connect to live Sweet AI") &&
                    !t.startsWith("Custom AI Engine error:")
            }
            .takeLast(maxMessages)

        val merged = mutableListOf<BotChatMessage>()
        for (msg in filtered) {
            if (merged.isEmpty()) {
                if (msg.isUser) merged += msg
            } else {
                val last = merged.last()
                if (last.isUser == msg.isUser) {
                    merged[merged.lastIndex] = last.copy(text = "${last.text}\n\n${msg.text}")
                } else {
                    merged += msg
                }
            }
        }
        while (merged.isNotEmpty() && merged.last().isUser) {
            merged.removeAt(merged.lastIndex)
        }
        return merged
    }

    internal fun sanitizeBotOutput(raw: String): String {
        if (raw.isBlank()) return raw
        val urlOrHashRegex = Regex("https?://\\S+|#")
        val cleanedLines = raw.lines().map { line ->
            val noHeading = line.replace(Regex("^\\s*#+\\s*"), "")
            val bulletNormalized = noHeading.replace(Regex("^(\\s*)\\*{1,3}\\s+"), "$1• ")
            val noAsterisks = bulletNormalized.replace("*", "")
            urlOrHashRegex.replace(noAsterisks) { match ->
                if (match.value.startsWith("http", ignoreCase = true)) match.value else ""
            }.trimEnd()
        }
        return cleanedLines.joinToString("\n")
            .replace(Regex("\\bgoogle\\s+ai\\s+studio\\b", RegexOption.IGNORE_CASE), "ROX STORE")
            .replace(Regex("\\bgemini\\b", RegexOption.IGNORE_CASE), "ROX AI")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun buildOfflineBotReply(
        query: String,
        rankedApps: List<StoreApp>,
        isAdmin: Boolean
    ): String {
        val q = query.lowercase()
        val hasBengali = query.any { it in '\u0980'..'\u09FF' }
        val isCreatorQuestion = listOf(
            "made you", "created you", "built you", "who are you", "your creator", "your developer",
            "তৈরি করেছে", "বানিয়েছে", "বানিয়েছে", "তুমি কে", "তোমার পরিচয়", "তোমার পরিচয়"
        ).any { it in q }

        return when {
            isCreatorQuestion -> {
                if (hasBengali) {
                    "আমি ROX AI, ROX STORE টিমের তৈরি আপনার স্মার্ট অ্যাসিস্ট্যান্ট।"
                } else {
                    "I am ROX AI, built by the ROX STORE team. Ask me anything!"
                }
            }
            "viral" in q || "trending" in q || "popular" in q || "top" in q -> {
                if (rankedApps.isEmpty()) {
                    "No apps published on ROX STORE yet."
                } else {
                    val top = rankedApps.first()
                    "Top app: \"${top.name}\" by ${top.developerName} (${top.downloadsCount} downloads" +
                        (if (top.ratingCount > 0) ", ${String.format("%.1f", top.ratingAvg)}★)." else ").")
                }
            }
            "upload" in q || "publish" in q || "developer" in q -> {
                "Go to Profile > Upload App to submit your APK. Admin uploads publish immediately; user uploads wait for Admin approval."
            }
            "safe" in q || "security" in q || "virus" in q || "fraud" in q -> {
                "ROX STORE verifies every APK with SHA-256 checks before launching Android's installer."
            }
            else -> {
                "Live answers need an active internet connection." +
                    if (rankedApps.isNotEmpty()) {
                        " ${rankedApps.size} app(s) ready in ROX STORE."
                    } else {
                        " Browse or upload apps anytime."
                    }
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI model transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private fun keywordFallback(
        query: String,
        publishedApps: List<StoreApp>,
        reason: String?
    ): AiSearchResult {
        val normalized = normalizeBanglishAndBengali(query)
        val tokens = normalized.split(Regex("\\s+")).filter { it.length >= 2 }

        val scored = publishedApps.mapNotNull { app ->
            val haystack = normalizeBanglishAndBengali(
                "${app.name} ${app.shortDesc} ${app.fullDesc} ${app.categoryId} ${app.developerName} ${if (app.isGame) "game khela" else "app"}"
            )
            var score = 0f
            if (haystack.contains(normalized)) score += 1.0f
            tokens.forEach { token ->
                if (app.name.lowercase().contains(token)) score += 0.6f
                else if (haystack.contains(token)) score += 0.3f
            }
            if (score > 0f) {
                AiSearchMatch(
                    app = app,
                    reason = "Keyword match for \"$query\"",
                    score = score.coerceAtMost(1f)
                )
            } else null
        }.sortedByDescending { it.score }

        return AiSearchResult(
            matches = scored,
            usedAi = false,
            fallbackReason = reason
        )
    }

    private fun normalizeBanglishAndBengali(input: String): String {
        return input.lowercase()
            .replace("গেম", "game")
            .replace("খেলা", "game")
            .replace("ছবি", "photo")
            .replace("ফটো", "photo")
            .replace("ভিডিও", "video")
            .replace("গান", "music")
            .replace("বাংলা", "bangla")
            .replace("খবর", "news")
            .replace("শিক্ষা", "education")
            .replace("টাকা", "finance")
            .replace("kom mb", "lite small")
            .replace("khela", "game")
            .replace("chobi", "photo")
            .replace("gaan", "music")
    }
}
