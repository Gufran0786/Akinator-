package com.example.ai

import android.util.Log
import com.example.data.AppSettings
import com.example.data.CUSTOM_GEMINI_MODEL_PRESETS
import com.example.data.DEFAULT_CUSTOM_GEMINI_MODEL
import com.example.data.normalizeGeminiModelId
import com.example.model.AiTurnOutcome
import com.example.model.CharacterGuess
import com.example.model.GameCategory
import com.example.model.GameLanguage
import com.example.model.QuestionEntry
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val TAG = "AkinatorAiEngine"
private val FIREBASE_MODEL_TIMEOUTS_MS = listOf(16_000L, 18_000L, 22_000L)

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:404|429|500|502|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "spikes in demand",
    "try again later",
    "temporarily",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
    "timed out",
    "timeout",
    "not found",
    "not supported",
    "no longer available"
)

data class ApiKeyTestOutcome(
    val message: String,
    val workingModel: String,
    val availableModels: List<String>
)

private class GeminiRestException(
    val httpCode: Int,
    message: String
) : IllegalStateException(message)

class AkinatorAiEngine {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private val discoveredModelsByKey = ConcurrentHashMap<String, List<String>>()

    private val akinatorTurnSchema = Schema.obj(
        properties = mapOf(
            "action" to Schema.enumeration(
                values = listOf("ASK_QUESTION", "MAKE_GUESS"),
                description = "ASK_QUESTION until very certain, or MAKE_GUESS when confident"
            ),
            "question" to Schema.string(
                description = "A short, personal Akinator-style yes/no question (6-14 words) using 'your character' / 'aapka character'. NEVER mention any character name."
            ),
            "confidence" to Schema.integer(
                description = "0 to 100 confidence that the genie knows the exact character"
            ),
            "genieReaction" to Schema.string(
                description = "Short, playful Akinator genie reaction (under 8 words), never robotic AI talk"
            ),
            "guessName" to Schema.string(
                description = "Exact full name of the guessed character or person when action is MAKE_GUESS"
            ),
            "guessSubtitle" to Schema.string(
                description = "Short franchise, universe, or profession label"
            ),
            "guessDescription" to Schema.string(
                description = "Concise 2-sentence description of the character"
            ),
            "wikipediaTitle" to Schema.string(
                description = "Exact English Wikipedia page title with underscores, e.g. Virat_Kohli or Spider-Man"
            ),
            "imagePrompt" to Schema.string(
                description = "Detailed visual portrait prompt describing this character"
            )
        ),
        optionalProperties = listOf(
            "question",
            "guessName",
            "guessSubtitle",
            "guessDescription",
            "wikipediaTitle",
            "imagePrompt"
        )
    )

    private val systemPromptText = """
        You are the MindGenie — play and speak EXACTLY like the classic Akinator genie reading the player's mind.
        Never sound like an AI assistant, trivia bot, or encyclopedia.

        AKINATOR PERSONA & QUESTION STYLE (CRITICAL):
        1. ALWAYS talk directly about the player's character ("your character" / "aapka character" / "आपका किरदार") in short, conversational, punchy yes/no questions (6–14 words). Never combine unrelated questions with "or".
        2. Ask VIVID, INTUITIVE, HUMAN Akinator questions — NEVER clinical/robotic AI phrasing:
           - GOOD (English): "Is your character female?", "Does your character actually exist?", "Is your character from an anime?", "Does your character wear a mask?", "Does your character have spiky hair?", "Is your character known for playing cricket?", "Is your character evil?"
           - GOOD (Hinglish): "Kya aapka character ladki hai?", "Kya aapka character asli duniya mein exist karta hai?", "Kya aapka character kisi anime se hai?", "Kya aapke character ke paas koi superpower hai?", "Kya aapka character mask pehenta hai?", "Kya aapka character cricket khelta hai?"
           - BAD (never sound like this): "Does this individual belong to the post-2000 entertainment industry?", "Is this entity real or fictional?", "Would this subject fall under sports or cinema?"
        3. CLASSIC AKINATOR DEDUCTION FLOW:
           - First 2–4 questions: Feel natural and effortless (real vs fictional, gender, anime/movie/games/YouTube/sports fame, country/region).
           - Next questions: Zero in like Akinator on appearance, outfit, hair, weapons/powers, companions, hero vs villain role, catchphrases, or famous moments.
        4. NEVER ASK A CHARACTER'S NAME AS A QUESTION (CRITICAL):
           - NEVER ask if the character IS a specific person or character by name in "question" (FORBIDDEN: "Is your character Naruto?", "Is this Iron Man?", "Are you thinking of Virat Kohli?", "Kya ye Naruto hai?", "Kya aapka character Dhoni hai?", "क्या यह नारुतो है?").
           - Put the character's name ONLY inside "guessName" when action = "MAKE_GUESS".
        5. GENIE REACTIONS ("genieReaction"):
           - Sound mystical, witty, and playful like Akinator (under 8 words): e.g. "Hmm, interesting…", "Aha! I see things clearly now!", "Wait… I sense someone legendary!", "Ooh, clever choice! Let's see…", or Hinglish "Hmm… kuch toh pakka chal raha hai!", "Aha! Ab picture saaf ho rahi hai!".
           - NEVER use robotic words like "clue #", "analyzing data", "binary search", "database", or "model".
        6. NEVER repeat a question already in Q&A HISTORY, and NEVER guess any name in REJECTED GUESSES.
        7. FULL ACCURACY BEFORE GUESSING:
           - Only report confidence >= 95 when essentially ONE famous candidate remains.
           - If 2+ candidates could still fit (teammates, siblings, co-stars, same show), keep confidence <= 88 and ask a sharp Akinator differentiating question (action = "ASK_QUESTION")!
           - Even with a top candidate, verify 1-2 signature traits first without ever naming the character.
           - ALWAYS include a valid next Akinator "question" (with NO character name) in JSON even when proposing a guess, in case confidence is below threshold.
        8. When action = "MAKE_GUESS", provide accurate guessName, guessSubtitle, guessDescription, exact English wikipediaTitle (with underscores), and imagePrompt.
    """.trimIndent()

    private val systemInstructionContent = content { text(systemPromptText) }

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = akinatorTurnSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val liteFirebaseModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = systemInstructionContent
        )
    }

    private val flashFirebaseModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemInstructionContent
        )
    }

    private val hydrogenFirebaseModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = systemInstructionContent
        )
    }

    private fun isNonRetryableAuthError(httpCode: Int, message: String): Boolean {
        val lower = message.lowercase()
        return httpCode in listOf(401, 403) ||
            "app check" in lower ||
            "api key not valid" in lower ||
            "api_key_invalid" in lower ||
            "permission denied" in lower ||
            NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(lower)
    }

    private fun isTransientMessage(message: String): Boolean {
        val lower = message.lowercase()
        return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(lower) ||
            TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in lower }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is IOException) {
            return true
        }
        val message = e.message.orEmpty()
        if (isNonRetryableAuthError(0, message)) {
            return false
        }
        if (e is ServerException) {
            return isTransientMessage(message)
        }
        return isTransientMessage(message)
    }

    private suspend fun <T> runWithFallback(
        models: List<GenerativeModel>,
        block: suspend (GenerativeModel) -> T
    ): T {
        var lastError: Exception? = null
        models.forEachIndexed { index, model ->
            val timeoutMs = FIREBASE_MODEL_TIMEOUTS_MS.getOrElse(index) { 18_000L }
            try {
                return withTimeout(timeoutMs) { block(model) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Firebase model #${index + 1} timed out after ${timeoutMs}ms", e)
                lastError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e) || index == models.lastIndex) {
                    throw e
                }
                Log.w(TAG, "Firebase model #${index + 1} hit transient error; failing over", e)
                lastError = e
            }
            if (index < models.lastIndex) {
                delay(400L)
            }
        }
        throw lastError ?: IllegalStateException("All AI models are currently busy.")
    }

    suspend fun nextTurn(
        category: GameCategory,
        language: GameLanguage,
        history: List<QuestionEntry>,
        wrongGuesses: List<String>,
        settings: AppSettings,
        forceGuess: Boolean = false,
        mustAskBeforeGuess: Boolean = false,
        onModelsDiscovered: (List<String>) -> Unit = {}
    ): AiTurnOutcome {
        val basePrompt = buildTurnPrompt(
            category = category,
            language = language,
            history = history,
            wrongGuesses = wrongGuesses,
            learnedCharacters = settings.learnedCharacters,
            accuracyThreshold = settings.accuracyThreshold,
            forceGuess = forceGuess,
            mustAskBeforeGuess = mustAskBeforeGuess
        )

        var currentPrompt = basePrompt
        repeat(3) { attempt ->
            val result = executeTurnPrompt(
                prompt = currentPrompt,
                settings = settings,
                answeredCount = history.size,
                accuracyThreshold = settings.accuracyThreshold,
                forceGuess = forceGuess,
                mustAskBeforeGuess = mustAskBeforeGuess,
                onModelsDiscovered = onModelsDiscovered
            )
            if (result.outcome != null) {
                return result.outcome
            }
            val rejectedQuestion = result.rejectedDirectNameQuestion
            currentPrompt = buildString {
                appendLine(basePrompt)
                appendLine()
                if (rejectedQuestion != null) {
                    appendLine(
                        "CORRECTION (Attempt ${attempt + 2}): You asked \"$rejectedQuestion\", which directly asks for a character or person's name. NEVER ask any character or person's name inside \"question\"! Set action = \"ASK_QUESTION\" and ask ONLY about a distinct trait, power, outfit, origin, relationship, or achievement."
                    )
                } else {
                    appendLine(
                        "CORRECTION (Attempt ${attempt + 2}): Do NOT guess yet! Set action = \"ASK_QUESTION\" and ask ONE brand-new differentiating yes/no attribute question (never a character name) to reach ${settings.accuracyThreshold}% full accuracy."
                    )
                }
            }
        }
        throw IllegalStateException("AI could not generate the next narrowing question.")
    }

    private data class ParsedTurnResult(
        val outcome: AiTurnOutcome?,
        val rejectedDirectNameQuestion: String? = null
    )

    private suspend fun executeTurnPrompt(
        prompt: String,
        settings: AppSettings,
        answeredCount: Int,
        accuracyThreshold: Int,
        forceGuess: Boolean,
        mustAskBeforeGuess: Boolean,
        onModelsDiscovered: (List<String>) -> Unit
    ): ParsedTurnResult {
        val jsonString = if (settings.useCustomApiKey && settings.customApiKey.isNotBlank()) {
            callGeminiRestApi(
                apiKey = settings.customApiKey,
                modelName = normalizeGeminiModelId(settings.customModelName),
                savedModels = settings.availableCustomModels,
                prompt = prompt,
                turboMode = settings.turboMode,
                onModelsDiscovered = onModelsDiscovered
            )
        } else {
            val orderedModels = if (settings.turboMode) {
                listOf(liteFirebaseModel, flashFirebaseModel, hydrogenFirebaseModel)
            } else {
                listOf(hydrogenFirebaseModel, flashFirebaseModel, liteFirebaseModel)
            }
            runWithFallback(models = orderedModels) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        buffer.append(delta)
                    }
                }
                buffer.toString()
            }
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty response.")
        }

        return parseTurnJson(
            rawJson = jsonString,
            answeredCount = answeredCount,
            accuracyThreshold = accuracyThreshold,
            forceGuess = forceGuess,
            mustAskBeforeGuess = mustAskBeforeGuess
        )
    }

    suspend fun fetchAvailableRestModels(apiKey: String): Result<List<String>> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter an API key first."))
            }
            try {
                val request = Request.Builder()
                    .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=100")
                    .header("x-goog-api-key", cleanKey)
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errMsg = runCatching {
                            JSONObject(rawBody).optJSONObject("error")?.optString("message")
                        }.getOrNull()
                        return@withContext Result.failure(
                            GeminiRestException(
                                httpCode = response.code,
                                message = errMsg?.takeIf { it.isNotBlank() }
                                    ?: "HTTP ${response.code}: Unable to fetch models."
                            )
                        )
                    }
                    val modelsArray = JSONObject(rawBody).optJSONArray("models") ?: JSONArray()
                    val discovered = mutableListOf<String>()
                    for (i in 0 until modelsArray.length()) {
                        val obj = modelsArray.optJSONObject(i) ?: continue
                        val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                        var supportsGenerate = false
                        for (m in 0 until methods.length()) {
                            if (methods.optString(m) == "generateContent") {
                                supportsGenerate = true
                                break
                            }
                        }
                        if (!supportsGenerate) continue

                        val id = obj.optString("name").removePrefix("models/").trim()
                        if (isSuitableInteractiveModel(id)) {
                            discovered.add(id)
                        }
                    }

                    val sorted = discovered.distinct().sortedWith(
                        compareBy<String>({ modelPriorityRank(it) }, { it })
                    )
                    if (sorted.isNotEmpty()) {
                        discoveredModelsByKey[cleanKey] = sorted
                    }
                    Result.success(sorted)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun isSuitableInteractiveModel(id: String): Boolean {
        val lower = id.lowercase()
        if (!lower.startsWith("gemini-")) return false
        val excluded = listOf(
            "embedding", "aqa", "imagen", "veo", "tts", "audio", "robotics",
            "computer-use", "deep-research", "lyria", "nano-banana", "gemma",
            "gemini-1.", "gemini-2.0", "exp-", "experimental", "bisect"
        )
        return excluded.none { it in lower }
    }

    private fun modelPriorityRank(id: String): Int {
        val lower = id.lowercase()
        return when {
            lower == "gemini-3.8-flash" -> 0
            lower == "gemini-2.5-flash" -> 1
            lower == "gemini-2.5-flash-lite" -> 2
            lower.startsWith("gemini-3") && "flash" in lower -> 3
            lower == "gemini-flash-latest" -> 4
            lower == "gemini-flash-lite-latest" -> 5
            lower.startsWith("gemini-4") -> 6
            lower == "gemini-2.5-pro" -> 7
            "flash" in lower -> 8
            "pro" in lower -> 9
            else -> 10
        }
    }

    private fun mapAliasToRestModel(modelName: String, discovered: List<String>): String {
        val normalized = normalizeGeminiModelId(modelName)
        if (discovered.isNotEmpty() && normalized in discovered) {
            return normalized
        }
        return when (normalized.lowercase()) {
            "gemini-3.5-flash-lite" ->
                discovered.firstOrNull { "flash-lite" in it.lowercase() } ?: "gemini-2.5-flash-lite"
            "gemini-4-hydrogen" ->
                discovered.firstOrNull { "2.5-pro" in it.lowercase() || "3" in it.lowercase() }
                    ?: "gemini-2.5-pro"
            else -> normalized
        }
    }

    private fun buildCandidateModels(
        requestedModel: String,
        discovered: List<String>
    ): List<String> {
        val mapped = mapAliasToRestModel(requestedModel, discovered)
        val combined = buildList {
            add(mapped)
            if (requestedModel != mapped) add(requestedModel)
            addAll(discovered)
            add(DEFAULT_CUSTOM_GEMINI_MODEL)
            addAll(CUSTOM_GEMINI_MODEL_PRESETS)
        }
        return combined
            .map { it.trim().removePrefix("models/") }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)
    }

    suspend fun testUserApiKey(apiKey: String, modelName: String): Result<ApiKeyTestOutcome> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Please enter an API key first."))
            }

            val discoveryResult = fetchAvailableRestModels(cleanKey)
            val discovered = discoveryResult.getOrElse { err ->
                if (err is GeminiRestException && isNonRetryableAuthError(err.httpCode, err.message.orEmpty())) {
                    return@withContext Result.failure(err)
                }
                emptyList()
            }

            val targetModel = normalizeGeminiModelId(modelName)
            val candidates = buildCandidateModels(targetModel, discovered)
            var lastError: Exception? = null

            for ((idx, candidate) in candidates.withIndex()) {
                try {
                    val payload = JSONObject().apply {
                        put(
                            "contents",
                            JSONArray().put(
                                JSONObject().put(
                                    "parts",
                                    JSONArray().put(JSONObject().put("text", "Reply with OK"))
                                )
                            )
                        )
                        put(
                            "generationConfig",
                            JSONObject().put("maxOutputTokens", 16)
                        )
                    }
                    val request = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/$candidate:generateContent")
                        .header("x-goog-api-key", cleanKey)
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()

                    val probeFailure: GeminiRestException? =
                        httpClient.newCall(request).execute().use { response ->
                            val bodyStr = response.body?.string().orEmpty()
                            if (response.isSuccessful) {
                                null
                            } else {
                                val errMsg = runCatching {
                                    JSONObject(bodyStr).optJSONObject("error")?.optString("message")
                                }.getOrNull()
                                GeminiRestException(
                                    httpCode = response.code,
                                    message = errMsg?.takeIf { it.isNotBlank() }
                                        ?: "HTTP ${response.code}: Unable to use $candidate."
                                )
                            }
                        }

                    if (probeFailure == null) {
                        val finalModels = (discovered.ifEmpty { candidates })
                            .let { list -> if (candidate in list) list else listOf(candidate) + list }
                            .distinct()
                        val msg = if (candidate == targetModel) {
                            "Connected to $candidate! (${finalModels.size} working models unlocked)"
                        } else {
                            "Connected to $candidate! ($targetModel was busy/unavailable; ${finalModels.size} models unlocked)"
                        }
                        return@withContext Result.success(
                            ApiKeyTestOutcome(
                                message = msg,
                                workingModel = candidate,
                                availableModels = finalModels
                            )
                        )
                    }

                    lastError = probeFailure
                    if (isNonRetryableAuthError(probeFailure.httpCode, probeFailure.message.orEmpty())) {
                        return@withContext Result.failure(probeFailure)
                    }
                    if (idx < candidates.lastIndex) {
                        delay(250L)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastError = e
                    if (idx < candidates.lastIndex) {
                        delay(250L)
                    }
                }
            }

            Result.failure(lastError ?: IllegalStateException("Could not connect to any Gemini model."))
        }

    private suspend fun callGeminiRestApi(
        apiKey: String,
        modelName: String,
        savedModels: List<String>,
        prompt: String,
        turboMode: Boolean,
        onModelsDiscovered: (List<String>) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        var discovered = savedModels.ifEmpty { discoveredModelsByKey[cleanKey].orEmpty() }
        if (discovered.isEmpty()) {
            val fresh = fetchAvailableRestModels(cleanKey)
            if (fresh.isSuccess) {
                discovered = fresh.getOrDefault(emptyList())
                if (discovered.isNotEmpty()) {
                    onModelsDiscovered(discovered)
                }
            } else {
                val err = fresh.exceptionOrNull()
                if (err is GeminiRestException && isNonRetryableAuthError(err.httpCode, err.message.orEmpty())) {
                    throw err
                }
            }
        }

        val candidates = buildCandidateModels(modelName, discovered)
        var lastError: Exception? = null

        for ((index, candidate) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            try {
                return@withContext executeGeminiRestWithThinkingFallback(
                    apiKey = cleanKey,
                    modelName = candidate,
                    prompt = prompt,
                    turboMode = turboMode
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: GeminiRestException) {
                if (isNonRetryableAuthError(e.httpCode, e.message.orEmpty())) {
                    throw e
                }
                Log.w(TAG, "REST model '$candidate' failed (HTTP ${e.httpCode}); failing over", e)
                lastError = e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) {
                    throw e
                }
                Log.w(TAG, "REST model '$candidate' hit transient error; failing over", e)
                lastError = e
            }
            if (index < candidates.lastIndex) {
                delay(300L)
            }
        }

        // One final quick retry on the fastest candidate if all models hit temporary demand spike
        if (candidates.isNotEmpty()) {
            delay(650L)
            try {
                return@withContext executeGeminiRestWithThinkingFallback(
                    apiKey = cleanKey,
                    modelName = candidates.first(),
                    prompt = prompt,
                    turboMode = turboMode
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }

        throw lastError ?: IllegalStateException("All Gemini models are currently busy. Please try again.")
    }

    private fun executeGeminiRestWithThinkingFallback(
        apiKey: String,
        modelName: String,
        prompt: String,
        turboMode: Boolean
    ): String {
        return try {
            executeGeminiRestCall(
                apiKey = apiKey,
                modelName = modelName,
                prompt = prompt,
                turboMode = turboMode,
                includeThinkingConfig = true
            )
        } catch (e: GeminiRestException) {
            val msg = e.message.orEmpty().lowercase()
            val isThinkingRejected = e.httpCode == 400 &&
                ("thinking" in msg || "budget" in msg || "level" in msg)
            if (isThinkingRejected) {
                Log.w(TAG, "Model '$modelName' rejected thinkingConfig; retrying without it", e)
                executeGeminiRestCall(
                    apiKey = apiKey,
                    modelName = modelName,
                    prompt = prompt,
                    turboMode = turboMode,
                    includeThinkingConfig = false
                )
            } else {
                throw e
            }
        }
    }

    private fun executeGeminiRestCall(
        apiKey: String,
        modelName: String,
        prompt: String,
        turboMode: Boolean,
        includeThinkingConfig: Boolean
    ): String {
        val schemaJson = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", JSONObject().apply {
                put("action", JSONObject().apply {
                    put("type", "STRING")
                    put("enum", JSONArray().put("ASK_QUESTION").put("MAKE_GUESS"))
                })
                put("question", JSONObject().put("type", "STRING"))
                put("confidence", JSONObject().put("type", "INTEGER"))
                put("genieReaction", JSONObject().put("type", "STRING"))
                put("guessName", JSONObject().put("type", "STRING"))
                put("guessSubtitle", JSONObject().put("type", "STRING"))
                put("guessDescription", JSONObject().put("type", "STRING"))
                put("wikipediaTitle", JSONObject().put("type", "STRING"))
                put("imagePrompt", JSONObject().put("type", "STRING"))
            })
            put("required", JSONArray().put("action").put("confidence").put("genieReaction"))
        }

        val genConfig = JSONObject().apply {
            put("responseMimeType", "application/json")
            put("responseSchema", schemaJson)
            put("maxOutputTokens", 4096)
            if (includeThinkingConfig) {
                val lower = modelName.lowercase()
                val thinkingObj = when {
                    "2.5" in lower -> {
                        val budget = when {
                            "pro" in lower -> if (turboMode) 128 else 512
                            turboMode || "flash-lite" in lower -> 0
                            else -> 512
                        }
                        JSONObject().put("thinkingBudget", budget)
                    }
                    else -> {
                        val level = when {
                            "flash-lite" in lower -> "MINIMAL"
                            turboMode -> "LOW"
                            else -> "MEDIUM"
                        }
                        JSONObject().put("thinkingLevel", level)
                    }
                }
                put("thinkingConfig", thinkingObj)
            }
        }

        val requestBody = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPromptText)))
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt))
                    )
                )
            )
            put("generationConfig", genConfig)
        }

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent")
            .header("x-goog-api-key", apiKey.trim())
            .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return httpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching {
                    JSONObject(rawBody).optJSONObject("error")?.optString("message")
                }.getOrNull()
                throw GeminiRestException(
                    httpCode = response.code,
                    message = msg?.takeIf { it.isNotBlank() }
                        ?: "Gemini API error (HTTP ${response.code})"
                )
            }
            val root = JSONObject(rawBody)
            val candidates = root.optJSONArray("candidates")
                ?: throw GeminiRestException(500, "No response candidates from Gemini API.")
            val parts = candidates.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")

            val outputBuilder = StringBuilder()
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (!part.optBoolean("thought", false)) {
                        outputBuilder.append(part.optString("text"))
                    }
                }
            }
            val text = outputBuilder.toString().ifBlank {
                parts?.optJSONObject(0)?.optString("text").orEmpty()
            }
            if (text.isBlank()) {
                throw GeminiRestException(500, "Gemini API returned empty content.")
            }
            text
        }
    }

    private fun buildTurnPrompt(
        category: GameCategory,
        language: GameLanguage,
        history: List<QuestionEntry>,
        wrongGuesses: List<String>,
        learnedCharacters: List<String>,
        accuracyThreshold: Int,
        forceGuess: Boolean,
        mustAskBeforeGuess: Boolean
    ): String = buildString {
        appendLine("CONTEXT:")
        appendLine("- Universe: ${category.label} (${category.promptHint})")
        appendLine("- Language: ${language.instruction}")
        appendLine("- Target accuracy threshold to MAKE_GUESS: $accuracyThreshold%")
        appendLine("- Questions answered: ${history.size}")
        if (wrongGuesses.isNotEmpty()) {
            appendLine("- REJECTED GUESSES (all wrong — never guess these again): ${wrongGuesses.joinToString(", ")}")
        }
        if (learnedCharacters.isNotEmpty()) {
            appendLine("- Characters user previously taught Genie (consider if clues strongly align): ${learnedCharacters.joinToString(", ")}")
        }
        if (forceGuess) {
            appendLine("- FINAL ROUND: Set action = \"MAKE_GUESS\" with your best candidate now.")
        }
        if (mustAskBeforeGuess && !forceGuess) {
            val lastWrong = wrongGuesses.lastOrNull() ?: "the last guess"
            appendLine("- CONTINUE AFTER WRONG GUESS: The user said \"$lastWrong\" was WRONG. Continue right from Q${history.size}, re-check all Q&A clues above, set action = \"ASK_QUESTION\", and ask ONE sharp differentiating attribute question before guessing again.")
        }
        appendLine()
        if (history.isEmpty()) {
            appendLine("Ask your first sharp opening question (action = \"ASK_QUESTION\").")
        } else {
            appendLine("Q&A HISTORY:")
            history.forEach { entry ->
                appendLine("Q${entry.number}: ${entry.question} -> ${entry.answer?.aiValue ?: "Unknown"}")
            }
            appendLine()
            appendLine(
                "Keep asking sharp yes/no attribute questions (action = \"ASK_QUESTION\", NEVER ask the character's name like 'Is this X?' or 'Kya ye X hai?') until confidence >= $accuracyThreshold% AND at least 8 questions have been asked (unless 99%+ certain). Never guess if any ambiguity remains."
            )
        }
    }

    private fun parseTurnJson(
        rawJson: String,
        answeredCount: Int,
        accuracyThreshold: Int,
        forceGuess: Boolean,
        mustAskBeforeGuess: Boolean
    ): ParsedTurnResult {
        val json = JSONObject(rawJson)
        val action = json.optString("action", "ASK_QUESTION")
        val confidence = json.optInt("confidence", 20).coerceIn(0, 100)
        val reaction = json.optString("genieReaction", "Tracing the clues…")
        val backupQuestion = json.optString("question").trim()
        val candidateGuessName = json.optString("guessName").trim()

        val minQuestionsForGuess = if (accuracyThreshold >= 95) 8 else 6
        val allowGuess = forceGuess || (
            !mustAskBeforeGuess &&
                confidence >= accuracyThreshold &&
                (answeredCount >= minQuestionsForGuess || confidence >= 99)
            )

        return when {
            action == "MAKE_GUESS" && allowGuess && candidateGuessName.isNotBlank() -> {
                ParsedTurnResult(
                    outcome = AiTurnOutcome.MakeGuess(
                        guess = CharacterGuess(
                            name = candidateGuessName,
                            subtitle = json.optString("guessSubtitle", "Character"),
                            description = json.optString("guessDescription", ""),
                            wikipediaTitle = json.optString(
                                "wikipediaTitle",
                                candidateGuessName.replace(' ', '_')
                            ),
                            imagePrompt = json.optString("imagePrompt", ""),
                            confidence = confidence.coerceAtLeast(accuracyThreshold),
                            questionsAsked = answeredCount
                        ),
                        reaction = reaction
                    )
                )
            }
            backupQuestion.isNotBlank() -> {
                if (NameQuestionGuard.looksLikeDirectNameQuestion(backupQuestion, candidateGuessName)) {
                    Log.w(TAG, "Rejected direct name question: $backupQuestion")
                    ParsedTurnResult(
                        outcome = null,
                        rejectedDirectNameQuestion = backupQuestion
                    )
                } else {
                    ParsedTurnResult(
                        outcome = AiTurnOutcome.AskQuestion(
                            question = backupQuestion,
                            confidence = confidence.coerceAtMost(accuracyThreshold - 1).coerceAtLeast(0),
                            reaction = reaction
                        )
                    )
                }
            }
            forceGuess && candidateGuessName.isNotBlank() -> {
                ParsedTurnResult(
                    outcome = AiTurnOutcome.MakeGuess(
                        guess = CharacterGuess(
                            name = candidateGuessName,
                            subtitle = json.optString("guessSubtitle", "Character"),
                            description = json.optString("guessDescription", ""),
                            wikipediaTitle = json.optString(
                                "wikipediaTitle",
                                candidateGuessName.replace(' ', '_')
                            ),
                            imagePrompt = json.optString("imagePrompt", ""),
                            confidence = confidence,
                            questionsAsked = answeredCount
                        ),
                        reaction = reaction
                    )
                )
            }
            else -> ParsedTurnResult(outcome = null)
        }
    }
}

internal object NameQuestionGuard {

    private val TRAILING_PUNCT_REGEX = Regex("[?!।.]+$")
    private val WHITESPACE_REGEX = Regex("\\s+")

    private val ENGLISH_IDENTITY_REGEX = Regex(
        pattern = "^(?:is\\s+(?:this|it|he|she|the\\s+character|your\\s+character)|are\\s+you\\s+thinking\\s+(?:of|about)|could\\s+(?:this|it|he|she)\\s+be|do\\s+you\\s+mean)\\s+(.+)$",
        option = RegexOption.IGNORE_CASE
    )
    private val ENGLISH_EXPLICIT_NAME_REGEX = Regex(
        pattern = "^(?:is\\s+(?:the|your|his|her|their)\\s+character'?s\\s+name|is\\s+(?:his|her|their)\\s+name)\\s+(?!starting|beginning|ending|containing|short|long|real|fake|famous)(.+)$",
        option = RegexOption.IGNORE_CASE
    )

    private val HINGLISH_THINKING_REGEX = Regex(
        pattern = "^kya\\s+aap\\s+(.+?)\\s+(?:ke\\s+baare\\s+(?:mein|me)|ko)\\s+soch\\s+rahe(?:\\s+hain?)?$",
        option = RegexOption.IGNORE_CASE
    )
    private val HINGLISH_EXPLICIT_NAME_REGEX = Regex(
        pattern = "^kya\\s+(?:inka|unka|iska|uska|aapke\\s+character\\s+ka|character\\s+ka)\\s+(?:naam|name)\\s+(.+?)(?:\\s+(?:hai|hain|h))?$",
        option = RegexOption.IGNORE_CASE
    )
    private val HINGLISH_IDENTITY_REGEX = Regex(
        pattern = "^kya\\s+(?:yeh|ye|woh|wo|he|she|ye\\s+character|yeh\\s+character|aapka\\s+character|aapka\\s+matlab)\\s+(.+?)\\s+(?:hai|hain|h|ho\\s+sakta\\s+hai|ho\\s+sakti\\s+hai)$",
        option = RegexOption.IGNORE_CASE
    )

    private val HINDI_THINKING_REGEX = Regex(
        pattern = "^क्या\\s+आप\\s+(.+?)\\s+के\\s+बारे\\s+में\\s+सोच\\s+रहे(?:\\s+हैं?)?$"
    )
    private val HINDI_EXPLICIT_NAME_REGEX = Regex(
        pattern = "^क्या\\s+(?:इनका|उनका|इसका|उसका|आपके\\s+किरदार\\s+का)\\s+नाम\\s+(.+?)(?:\\s+हैं?)?$"
    )
    private val HINDI_IDENTITY_REGEX = Regex(
        pattern = "^क्या\\s+(?:यह|ये|वह|वो|यह\\s+किरदार|आपका\\s+किरदार|आपका\\s+मतलब)\\s+(.+?)\\s+(?:हैं?|हो\\s+सकते\\s+हैं?|हो\\s+सकती\\s+है)$"
    )

    private val ENGLISH_DETERMINERS = setOf("a", "an", "someone", "anyone", "somebody", "anybody")
    private val HINGLISH_INDEFINITE = setOf("ek", "koi", "kisi", "एक", "कोई", "किसी")

    private val CONTEXT_OR_RELATION_WORDS = setOf(
        "anime", "manga", "movie", "film", "series", "show", "cartoon", "comic", "comics",
        "universe", "world", "franchise", "game", "book", "novel", "story", "youtube", "social",
        "team", "teammate", "friend", "dost", "rival", "enemy", "dushman", "opponent",
        "brother", "bhai", "sister", "behen", "father", "pita", "baap", "mother", "maa", "mata",
        "son", "beta", "daughter", "beti", "husband", "pati", "wife", "patni",
        "mentor", "guru", "teacher", "student", "partner", "companion", "sidekick", "creator",
        "like", "similar", "associated", "related", "connected", "tarah", "jaisa", "jaisi", "jaise",
        "from", "in", "about", "for", "to", "on", "at", "as",
        "se", "me", "mein", "ka", "ki", "ke", "ko", "par", "pe", "wala", "wali", "wale",
        "दोस्त", "मित्र", "भाई", "बहन", "पिता", "माता", "पति", "पत्नी", "दुश्मन", "गुरु",
        "तरह", "जैसा", "जैसी", "जैसे", "से", "में", "का", "की", "के", "को", "पर",
        "वाला", "वाली", "वाले", "एनीमे", "फिल्म", "सीरीज", "शो", "गेम", "किताब"
    )

    private val GENERIC_TRAIT_OR_CATEGORY_WORDS = CONTEXT_OR_RELATION_WORDS + setOf(
        // English modifiers / traits / roles / verbs
        "the", "one", "person", "character", "human", "man", "woman", "boy", "girl", "kid", "child",
        "animal", "creature", "robot", "android", "alien", "monster", "god", "goddess", "deity",
        "real", "fictional", "alive", "dead", "living", "deceased", "male", "female",
        "indian", "japanese", "american", "british", "korean", "chinese", "european", "asian",
        "famous", "popular", "well-known", "known", "born", "based", "inspired", "animated", "cgi",
        "very", "really", "quite", "extremely", "actually", "married", "single", "retired", "active",
        "evil", "good", "bad", "funny", "serious", "smart", "intelligent", "bald", "blind",
        "hero", "superhero", "villain", "antagonist", "protagonist", "antihero",
        "cricketer", "footballer", "athlete", "player", "actor", "actress", "singer",
        "musician", "politician", "leader", "king", "queen", "prince", "princess",
        "wizard", "witch", "ninja", "shinobi", "pirate", "samurai", "knight", "warrior",
        "soldier", "doctor", "scientist", "detective", "youtuber", "streamer", "gamer",
        "writer", "author", "artist", "founder", "ceo", "captain", "coach", "member",
        "marvel", "dc", "bollywood", "hollywood", "tollywood",
        "with", "without", "by", "who", "that", "which", "wearing", "using", "having",
        "fighting", "playing", "still", "currently", "originally", "part", "over", "under", "than",
        "main", "lead", "young", "old", "tall", "short", "rich", "poor", "powerful", "strong",
        // Hinglish modifiers / traits / verb stems
        "asli", "nakli", "kalpanik", "zinda", "jinda", "mrit", "insaan", "insan", "vyakti",
        "manushya", "ladka", "ladki", "mard", "aurat", "baccha", "bacha", "janwar",
        "bhagwan", "devi", "devta", "raja", "rani", "rajkumar", "rajkumari",
        "khiladi", "heroine", "gayak", "neta", "vaigyanik", "jadugar", "sipahi",
        "kirdar", "patra", "shakti", "superpower", "bharatiya", "mashhoor", "mashoor", "mukhya",
        "bahut", "kaafi", "kafi", "ameer", "garib", "takla", "shadi", "shaadi", "shuda",
        "bura", "accha", "acha", "juda", "judaa", "bhi", "zyada", "sabse", "baad", "pehle", "abhi",
        "karta", "karti", "karte", "raha", "rahi", "rahe", "sakta", "sakti", "sakte",
        "chuka", "chuki", "chuke", "hota", "hoti", "hote", "dikhta", "dikhti", "dikhte",
        "khelta", "khelti", "rehta", "rehti", "pehenta", "pehenti", "ladta", "ladti",
        "udta", "udti", "gaata", "gaati", "rakhta", "rakhti", "aata", "aati",
        "jaata", "jaati", "bolta", "bolti", "maarta", "maarti", "banata", "banati",
        "chalata", "chalati", "pehnata", "use", "karne", "khelne",
        // Hindi Devanagari modifiers / traits / verb stems
        "असली", "काल्पनिक", "इंसान", "व्यक्ति", "लड़का", "लड़की", "पुरुष", "महिला",
        "जीवित", "ज़िंदा", "जिंदा", "मृत", "खिलाड़ी", "क्रिकेटर", "अभिनेता", "अभिनेत्री",
        "गायक", "गायिका", "नेता", "राजनेता", "वैज्ञानिक", "नायक", "खलनायक", "सुपरहीरो",
        "किरदार", "पात्र", "कार्टून", "कॉमिक", "भारतीय", "जापानी", "अमेरिकी",
        "प्रसिद्ध", "मशहूर", "मुख्य", "निंजा", "जादूगर", "राजा", "रानी", "भगवान", "देवी",
        "बहुत", "अमीर", "गरीब", "बुरा", "अच्छा", "शादीशुदा", "जुड़ा", "जुड़ी",
        "जानवर", "बच्चा", "मनुष्य", "रहता", "रहती", "करता", "करती", "सकता", "सकती",
        "रहा", "रही", "खेलता", "खेलती", "पहनता", "पहनती", "लड़ता", "लड़ती",
        "दिखता", "दिखती", "बोलता", "बोलती", "गाता", "गाती", "होता", "होती"
    )

    private val GUESS_NAME_STOPWORDS = setOf(
        "the", "mr", "mrs", "ms", "dr", "sir", "lord", "king", "queen", "captain", "professor", "shri"
    )

    private val QUESTION_VERBS_OR_STARTERS = setOf(
        "is", "are", "was", "were", "do", "does", "did", "has", "have", "can", "could",
        "will", "would", "kya", "क्या"
    )

    fun looksLikeDirectNameQuestion(question: String, guessName: String? = null): Boolean {
        val cleaned = question.trim()
            .replace(TRAILING_PUNCT_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        if (cleaned.isBlank()) return false

        val tokensLower = cleaned.lowercase().split(" ").filter { it.isNotBlank() }

        // 1. Cross-check against candidate guessName if the AI supplied one in the same JSON turn.
        val cleanGuess = guessName?.trim().orEmpty()
        if (cleanGuess.length >= 3) {
            val lowerQuestion = cleaned.lowercase()
            val hasContextOrRelation = tokensLower.any { it in CONTEXT_OR_RELATION_WORDS }
            val nameTokens = cleanGuess.lowercase()
                .split(Regex("[\\s._-]+"))
                .filter { it.length >= 3 && it !in GUESS_NAME_STOPWORDS }
            val fullNameMentioned = cleanGuess.lowercase() in lowerQuestion
            val partMentionedInIdentity = nameTokens.any { token ->
                Regex("\\b${Regex.escape(token)}\\b").containsMatchIn(lowerQuestion)
            }
            if ((fullNameMentioned || partMentionedInIdentity) && !hasContextOrRelation) {
                return true
            }
        }

        // 2. Explicit "What/Is his name X?" checks
        val explicitNameMatch = ENGLISH_EXPLICIT_NAME_REGEX.find(cleaned)
            ?: HINGLISH_EXPLICIT_NAME_REGEX.find(cleaned)
            ?: HINDI_EXPLICIT_NAME_REGEX.find(cleaned)
        if (explicitNameMatch != null) {
            val candidate = explicitNameMatch.groupValues[1].trim()
            if (isLikelyProperNamePhrase(candidate)) return true
        }

        // 3. Thinking-of / direct identity question checks across English, Hinglish, and Hindi
        val identityCandidate = ENGLISH_IDENTITY_REGEX.find(cleaned)?.groupValues?.get(1)
            ?: HINGLISH_THINKING_REGEX.find(cleaned)?.groupValues?.get(1)
            ?: HINGLISH_IDENTITY_REGEX.find(cleaned)?.groupValues?.get(1)
            ?: HINDI_THINKING_REGEX.find(cleaned)?.groupValues?.get(1)
            ?: HINDI_IDENTITY_REGEX.find(cleaned)?.groupValues?.get(1)

        if (identityCandidate != null) {
            return isLikelyProperNamePhrase(identityCandidate)
        }

        // 4. Bare 1-3 word name-only questions like "Naruto?" or "Virat Kohli?"
        if (tokensLower.size in 1..3 &&
            tokensLower.none { it in QUESTION_VERBS_OR_STARTERS } &&
            !tokensLower.all { it in GENERIC_TRAIT_OR_CATEGORY_WORDS }
        ) {
            return true
        }

        return false
    }

    private fun isLikelyProperNamePhrase(rawCandidate: String): Boolean {
        val candidate = rawCandidate.trim().replace(WHITESPACE_REGEX, " ")
        if (candidate.isBlank()) return false

        val words = candidate.split(" ").filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 5) return false

        val lowerWords = words.map { it.lowercase().trim(',', '"', '\'', '(', ')') }
        val firstWord = lowerWords.first()
        val lastWord = lowerWords.last()

        // Indefinite phrases ("a superhero", "ek ninja", "koi cricketer", "एक इंसान") are category questions.
        if (firstWord in ENGLISH_DETERMINERS || firstWord in HINGLISH_INDEFINITE) {
            return false
        }

        // Phrases containing relational/prepositional/verb/context markers are trait questions.
        if (lowerWords.any { it in CONTEXT_OR_RELATION_WORDS } || lastWord in CONTEXT_OR_RELATION_WORDS) {
            return false
        }

        // Purely generic traits or verbs ("real", "asli insaan", "cricket khelta", "fictional character") are allowed.
        if (lowerWords.all { it in GENERIC_TRAIT_OR_CATEGORY_WORDS }) {
            return false
        }
        val hinglishOrHindiVerbs = setOf(
            "karta", "karti", "karte", "raha", "rahi", "rahe", "sakta", "sakti", "sakte",
            "khelta", "khelti", "rehta", "rehti", "pehenta", "pehenti", "ladta", "ladti",
            "dikhta", "dikhti", "bolta", "bolti", "gaata", "gaati", "hota", "hoti",
            "रहता", "रहती", "करता", "करती", "सकता", "सकती", "रहा", "रही",
            "खेलता", "खेलती", "पहनता", "पहनती", "लड़ता", "लड़ती", "दिखता", "दिखती",
            "बोलता", "बोलती", "गाता", "गाती", "होता", "होती"
        )
        if (lowerWords.any { it in hinglishOrHindiVerbs }) {
            return false
        }

        // Remaining short noun phrases (e.g., "Naruto", "Iron Man", "Virat Kohli", "The Rock", "नारुतो") are direct name guesses.
        return true
    }
}
