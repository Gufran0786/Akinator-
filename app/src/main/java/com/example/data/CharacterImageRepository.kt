package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "CharacterImageRepo"
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L
private const val USER_AGENT = "MindGenieAndroidApp/1.0 (https://example.com)"
private const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

private val BING_MURL_HTML_REGEX = Regex("""murl&quot;:&quot;(https?://[^&]+?)&quot;""")
private val BING_TURL_HTML_REGEX = Regex("""turl&quot;:&quot;(https?://[^&]+?)&quot;""")
private val BING_MURL_JSON_REGEX = Regex(""""murl":"(https?:[^"]+?)"""")
private val BING_TURL_JSON_REGEX = Regex(""""turl":"(https?:[^"]+?)"""")

data class InternetImageResult(
    val url: String,
    val sourceLabel: String
)

class CharacterImageRepository {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val imageModel: GenerativeModel by lazy {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
        }
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = config
        )
    }

    suspend fun fetchInternetCharacterImages(
        wikipediaTitle: String,
        characterName: String,
        subtitle: String
    ): List<InternetImageResult> = withContext(Dispatchers.IO) {
        val results = LinkedHashMap<String, InternetImageResult>()

        fun addCandidate(url: String?, source: String) {
            if (isRenderableImageUrl(url) && !results.containsKey(url)) {
                results[url!!] = InternetImageResult(url, source)
            }
        }

        val cleanTitle = wikipediaTitle.trim().replace(' ', '_')
        if (cleanTitle.isNotEmpty()) {
            fetchSummaryThumbnail(cleanTitle)?.let { addCandidate(it, "Wikipedia") }
        }

        val cleanName = characterName.trim()
        val cleanSubtitle = subtitle.trim()
        val combinedQuery = listOf(cleanName, cleanSubtitle)
            .filter { it.isNotEmpty() }
            .joinToString(" ")

        if (cleanName.isNotEmpty() && results.size < 2) {
            fetchWikipediaSearchThumbnails("en.wikipedia.org", cleanName).forEach {
                addCandidate(it, "Wikipedia")
            }
        }

        if (combinedQuery.isNotEmpty() && combinedQuery != cleanName && results.size < 2) {
            fetchWikipediaSearchThumbnails("en.wikipedia.org", combinedQuery).forEach {
                addCandidate(it, "Wikipedia")
            }
        }

        val animeHint = isAnimeOrMangaHint(cleanSubtitle)
        if (cleanName.isNotEmpty() && (animeHint || results.isEmpty())) {
            fetchAniListCharacterImage(cleanName)?.let { addCandidate(it, "AniList") }
        }

        if (cleanName.isNotEmpty() && (animeHint || results.isEmpty())) {
            fetchJikanAnimeImage(cleanName)?.let { addCandidate(it, "Anime DB") }
        }

        if (cleanName.isNotEmpty() && results.isEmpty()) {
            fetchWikipediaSearchThumbnails("hi.wikipedia.org", cleanName).forEach {
                addCandidate(it, "Wikipedia")
            }
        }

        // Broad internet fallback (DuckDuckGo + Bing Image Search + Wikimedia)
        if (cleanName.isNotEmpty() && results.size < 2) {
            collectBroadWebImages(cleanName, cleanSubtitle).forEach { item ->
                addCandidate(item.url, item.sourceLabel)
            }
        }

        results.values.toList()
    }

    suspend fun fetchWebFallbackImages(
        characterName: String,
        subtitle: String
    ): List<InternetImageResult> = withContext(Dispatchers.IO) {
        val cleanName = characterName.trim()
        if (cleanName.isEmpty()) return@withContext emptyList()
        val results = LinkedHashMap<String, InternetImageResult>()

        fun addCandidate(url: String?, source: String) {
            if (isRenderableImageUrl(url) && !results.containsKey(url)) {
                results[url!!] = InternetImageResult(url, source)
            }
        }

        fetchAniListCharacterImage(cleanName)?.let { addCandidate(it, "AniList") }
        fetchJikanAnimeImage(cleanName)?.let { addCandidate(it, "Anime DB") }
        collectBroadWebImages(cleanName, subtitle.trim()).forEach { item ->
            addCandidate(item.url, item.sourceLabel)
        }
        results.values.toList()
    }

    private fun collectBroadWebImages(
        cleanName: String,
        cleanSubtitle: String
    ): List<InternetImageResult> {
        val collected = mutableListOf<InternetImageResult>()
        val searchQuery = listOf(cleanName, cleanSubtitle)
            .filter { it.isNotEmpty() }
            .joinToString(" ")

        fetchDuckDuckGoImage(searchQuery)?.let {
            collected.add(InternetImageResult(it, "Web"))
        }
        if (searchQuery != cleanName && collected.isEmpty()) {
            fetchDuckDuckGoImage(cleanName)?.let {
                collected.add(InternetImageResult(it, "Web"))
            }
        }

        val bingQuery = if (cleanSubtitle.isNotEmpty()) {
            "$cleanName $cleanSubtitle character photo"
        } else {
            "$cleanName character"
        }
        collected.addAll(fetchBingWebImages(bingQuery))
        if (collected.isEmpty()) {
            collected.addAll(fetchBingWebImages(cleanName))
        }

        fetchWikimediaCommonsImages(cleanName).forEach { url ->
            collected.add(InternetImageResult(url, "Wikimedia"))
        }
        return collected
    }

    private fun isAnimeOrMangaHint(subtitle: String): Boolean {
        val lower = subtitle.lowercase()
        return listOf("anime", "manga", "shinobi", "ninja", "saiyan", "pirate", "shonen", "one piece", "naruto", "dragon ball", "pokemon", "doraemon")
            .any { it in lower }
    }

    private fun fetchSummaryThumbnail(title: String): String? {
        return try {
            val encoded = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
            val url = "https://en.wikipedia.org/api/rest_v1/page/summary/$encoded"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val json = JSONObject(body)
                val thumb = json.optJSONObject("thumbnail")?.optString("source")
                val original = json.optJSONObject("originalimage")?.optString("source")
                thumb?.takeIf { isRenderableImageUrl(it) }
                    ?: original?.takeIf { isRenderableImageUrl(it) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wikipedia summary lookup failed for $title", e)
            null
        }
    }

    private fun fetchWikipediaSearchThumbnails(host: String, query: String): List<String> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://$host/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=5&prop=pageimages&piprop=thumbnail|original&pithumbsize=720&format=json"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages")
                    ?: return emptyList()
                val found = mutableListOf<String>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.optJSONObject(keys.next()) ?: continue
                    val thumb = page.optJSONObject("thumbnail")?.optString("source")
                    if (isRenderableImageUrl(thumb)) found.add(thumb!!)
                    val orig = page.optJSONObject("original")?.optString("source")
                    if (isRenderableImageUrl(orig)) found.add(orig!!)
                }
                found.distinct()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wikipedia search lookup failed on $host for $query", e)
            emptyList()
        }
    }

    private fun fetchAniListCharacterImage(characterName: String): String? {
        return try {
            val gql = """
                query (${'$'}search: String) {
                  Character(search: ${'$'}search) {
                    image {
                      large
                      medium
                    }
                  }
                }
            """.trimIndent()
            val payload = JSONObject().apply {
                put("query", gql)
                put("variables", JSONObject().put("search", characterName))
            }
            val request = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("User-Agent", USER_AGENT)
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val image = JSONObject(body)
                    .optJSONObject("data")
                    ?.optJSONObject("Character")
                    ?.optJSONObject("image")
                    ?: return null
                val large = image.optString("large")
                if (isRenderableImageUrl(large)) return large
                val medium = image.optString("medium")
                if (isRenderableImageUrl(medium)) medium else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "AniList image lookup failed for $characterName", e)
            null
        }
    }

    private fun fetchJikanAnimeImage(characterName: String): String? {
        return try {
            val encoded = URLEncoder.encode(characterName, "UTF-8")
            val url = "https://api.jikan.moe/v4/characters?q=$encoded&limit=3"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val data = JSONObject(body).optJSONArray("data") ?: return null
                for (i in 0 until data.length()) {
                    val images = data.optJSONObject(i)?.optJSONObject("images") ?: continue
                    val jpgUrl = images.optJSONObject("jpg")?.optString("image_url")
                    if (isRenderableImageUrl(jpgUrl)) return jpgUrl
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Jikan image lookup failed for $characterName", e)
            null
        }
    }

    private fun fetchDuckDuckGoImage(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val rawImg = JSONObject(body).optString("Image").trim()
                if (rawImg.isBlank()) return null
                val fullUrl = when {
                    rawImg.startsWith("https://") -> rawImg
                    rawImg.startsWith("/") -> "https://duckduckgo.com$rawImg"
                    else -> return null
                }
                fullUrl.takeIf { isRenderableImageUrl(it) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "DuckDuckGo lookup failed for $query", e)
            null
        }
    }

    private fun fetchBingWebImages(query: String): List<InternetImageResult> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://www.bing.com/images/search?q=$encoded&adlt=strict&first=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_USER_AGENT)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val html = response.body?.string().orEmpty()
                if (html.isBlank()) return emptyList()

                val murls = (BING_MURL_HTML_REGEX.findAll(html).map { it.groupValues[1] } +
                    BING_MURL_JSON_REGEX.findAll(html).map { it.groupValues[1] })
                    .map(::unescapeBingUrl)
                    .filter { isRenderableImageUrl(it) }
                    .distinct()
                    .take(4)
                    .toList()

                val turls = (BING_TURL_HTML_REGEX.findAll(html).map { it.groupValues[1] } +
                    BING_TURL_JSON_REGEX.findAll(html).map { it.groupValues[1] })
                    .map(::unescapeBingUrl)
                    .filter { isRenderableImageUrl(it) }
                    .distinct()
                    .take(4)
                    .toList()

                // Interleave high-res web URLs and ultra-reliable Bing CDN thumbnails
                val combined = mutableListOf<InternetImageResult>()
                val maxLen = maxOf(murls.size, turls.size)
                for (i in 0 until maxLen) {
                    if (i < murls.size) {
                        combined.add(InternetImageResult(murls[i], "Web Search"))
                    }
                    if (i < turls.size) {
                        combined.add(InternetImageResult(turls[i], "Web Image"))
                    }
                }
                combined.take(6)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Bing web image search failed for $query", e)
            emptyList()
        }
    }

    private fun unescapeBingUrl(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("\\u0026", "&")
            .replace("\\/", "/")
            .trim()
    }

    private fun fetchWikimediaCommonsImages(query: String): List<String> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=5&prop=imageinfo&iiprop=url|mime&iiurlwidth=720&format=json"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string() ?: return emptyList()
                val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages")
                    ?: return emptyList()
                val found = mutableListOf<String>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.optJSONObject(keys.next()) ?: continue
                    val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val mime = info.optString("mime")
                    if (mime == "image/jpeg" || mime == "image/png" || mime == "image/webp") {
                        val thumbUrl = info.optString("thumburl")
                        if (isRenderableImageUrl(thumbUrl)) found.add(thumbUrl)
                        val directUrl = info.optString("url")
                        if (isRenderableImageUrl(directUrl)) found.add(directUrl)
                    }
                }
                found.distinct()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wikimedia Commons lookup failed for $query", e)
            emptyList()
        }
    }

    private fun isRenderableImageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        if (!lower.startsWith("https://")) return false
        return ".svg" !in lower &&
            ".ico" !in lower &&
            "questionmark" !in lower &&
            "blank.gif" !in lower
    }

    suspend fun generateAiPortrait(
        characterName: String,
        subtitle: String,
        imagePrompt: String
    ): Bitmap? {
        val prompt = buildString {
            append("Clean, high-quality stylized character portrait of ")
            append(characterName)
            if (subtitle.isNotBlank()) {
                append(" (").append(subtitle).append(")")
            }
            append(". ")
            if (imagePrompt.isNotBlank()) {
                append(imagePrompt)
            } else {
                append("Centered dramatic upper-body portrait, vibrant studio lighting, clean midnight indigo backdrop, no text or watermarks.")
            }
        }
        return withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            val response = imageModel.generateContent(prompt)
            response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()?.image
        }
    }
}
