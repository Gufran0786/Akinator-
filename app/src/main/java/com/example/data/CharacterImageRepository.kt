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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

private const val TAG = "CharacterImageRepo"
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L
private const val USER_AGENT = "MindGenieAndroidApp/1.0 (https://example.com)"

data class InternetImageResult(
    val url: String,
    val sourceLabel: String
)

class CharacterImageRepository {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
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

    suspend fun fetchInternetCharacterImage(
        wikipediaTitle: String,
        characterName: String,
        subtitle: String
    ): InternetImageResult? = withContext(Dispatchers.IO) {
        val cleanTitle = wikipediaTitle.trim().replace(' ', '_')
        if (cleanTitle.isNotEmpty()) {
            fetchSummaryThumbnail(cleanTitle)?.let {
                return@withContext InternetImageResult(it, "Wikipedia")
            }
        }

        val cleanName = characterName.trim()
        val combinedQuery = listOf(cleanName, subtitle.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")

        if (cleanName.isNotEmpty()) {
            fetchWikipediaSearchThumbnail(cleanName)?.let {
                return@withContext InternetImageResult(it, "Wikipedia")
            }
        }

        if (combinedQuery.isNotEmpty() && combinedQuery != cleanName) {
            fetchWikipediaSearchThumbnail(combinedQuery)?.let {
                return@withContext InternetImageResult(it, "Wikipedia")
            }
        }

        if (cleanName.isNotEmpty()) {
            fetchJikanAnimeImage(cleanName)?.let {
                return@withContext InternetImageResult(it, "Anime DB")
            }
            fetchWikimediaCommonsImage(cleanName)?.let {
                return@withContext InternetImageResult(it, "Wikimedia")
            }
        }

        null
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

    private fun fetchWikipediaSearchThumbnail(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=$encoded&gsrlimit=5&prop=pageimages&piprop=thumbnail|original&pithumbsize=720&format=json"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val json = JSONObject(body)
                val pages = json.optJSONObject("query")?.optJSONObject("pages") ?: return null
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.optJSONObject(keys.next()) ?: continue
                    val thumb = page.optJSONObject("thumbnail")?.optString("source")
                    if (isRenderableImageUrl(thumb)) return thumb
                    val orig = page.optJSONObject("original")?.optString("source")
                    if (isRenderableImageUrl(orig)) return orig
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wikipedia search lookup failed for $query", e)
            null
        }
    }

    private fun fetchJikanAnimeImage(characterName: String): String? {
        return try {
            val encoded = URLEncoder.encode(characterName, "UTF-8")
            val url = "https://api.jikan.moe/v4/characters?q=$encoded&limit=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val data = JSONObject(body).optJSONArray("data") ?: return null
                if (data.length() == 0) return null
                val images = data.optJSONObject(0)?.optJSONObject("images") ?: return null
                val jpgUrl = images.optJSONObject("jpg")?.optString("image_url")
                if (isRenderableImageUrl(jpgUrl)) jpgUrl else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Jikan image lookup failed for $characterName", e)
            null
        }
    }

    private fun fetchWikimediaCommonsImage(query: String): String? {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = "https://commons.wikimedia.org/w/api.php?action=query&generator=search&gsrnamespace=6&gsrsearch=$encoded&gsrlimit=5&prop=imageinfo&iiprop=url|mime&iiurlwidth=720&format=json"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val body = response.body?.string() ?: return null
                val pages = JSONObject(body).optJSONObject("query")?.optJSONObject("pages") ?: return null
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.optJSONObject(keys.next()) ?: continue
                    val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val mime = info.optString("mime")
                    if (mime == "image/jpeg" || mime == "image/png" || mime == "image/webp") {
                        val thumbUrl = info.optString("thumburl")
                        if (isRenderableImageUrl(thumbUrl)) return thumbUrl
                        val directUrl = info.optString("url")
                        if (isRenderableImageUrl(directUrl)) return directUrl
                    }
                }
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wikimedia Commons lookup failed for $query", e)
            null
        }
    }

    private fun isRenderableImageUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        return lower.startsWith("https://") && !lower.endsWith(".svg")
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
