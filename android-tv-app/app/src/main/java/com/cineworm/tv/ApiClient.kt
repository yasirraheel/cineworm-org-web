package com.cineworm.tv

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Talks to the existing Cineworm API (api/v1) exactly like the old mobile
 * app did: POST form field "data" = base64(JSON) where the JSON carries
 * sign = md5(API_KEY + salt) and a random salt. No user_id is sent for
 * lists, and user_id is sent empty for details, so no login or
 * subscription is involved.
 */
object ApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun md5(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    private suspend fun post(endpoint: String, params: Map<String, String> = emptyMap(), page: Int = 1): JSONObject =
        withContext(Dispatchers.IO) {
            val salt = Random.nextInt(100000, 999999).toString()
            val json = JSONObject()
            json.put("sign", md5(Config.API_KEY + salt))
            json.put("salt", salt)
            for ((k, v) in params) json.put(k, v)
            val data = Base64.encodeToString(json.toString().toByteArray(), Base64.NO_WRAP)
            val body = FormBody.Builder().add("data", data).build()
            val url = Config.BASE_URL.trimEnd('/') + "/api/v1/" + endpoint +
                if (page > 1) "?page=$page" else ""
            val request = Request.Builder().url(url).post(body).build()
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
                JSONObject(text)
            }
        }

    /** optString returns "null" for JSON null; always clean API text. */
    private fun JSONObject.str(key: String): String = Ui.clean(optString(key))

    private fun appObject(root: JSONObject): JSONObject =
        root.optJSONObject("VIDEO_STREAMING_APP") ?: JSONObject()

    private fun parseMovies(array: JSONArray?, kind: ItemKind): List<MediaItem> {
        if (array == null) return emptyList()
        val out = mutableListOf<MediaItem>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            out += MediaItem(
                id = o.str("movie_id"),
                kind = kind,
                title = o.str("movie_title"),
                imageUrl = o.str("movie_poster"),
                subtitle = o.str("movie_duration")
            )
        }
        return out.filter { it.id.isNotBlank() && it.title.isNotBlank() }
    }

    private fun parseLiveTv(array: JSONArray?): List<MediaItem> {
        if (array == null) return emptyList()
        val out = mutableListOf<MediaItem>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            out += MediaItem(
                id = o.str("tv_id"),
                kind = ItemKind.LIVE_TV,
                title = o.str("tv_title"),
                imageUrl = o.str("tv_logo")
            )
        }
        return out.filter { it.id.isNotBlank() && it.title.isNotBlank() }
    }

    suspend fun movies(): List<MediaItem> {
        val all = mutableListOf<MediaItem>()
        for (page in 1..Config.PAGES_PER_ROW) {
            val root = post("movies", page = page)
            val items = parseMovies(appObject(root).optJSONArray("movies"), ItemKind.MOVIE)
            if (items.isEmpty()) break
            all += items
        }
        return all.distinctBy { it.id }
    }

    suspend fun cinex(): List<MediaItem> {
        val root = post("cinex")
        return parseMovies(appObject(root).optJSONArray("cinex"), ItemKind.CINEX)
    }

    suspend fun liveTv(): List<MediaItem> {
        val all = mutableListOf<MediaItem>()
        for (page in 1..Config.PAGES_PER_ROW) {
            val root = post("livetv", page = page)
            val items = parseLiveTv(appObject(root).optJSONArray("livetv"))
            if (items.isEmpty()) break
            all += items
        }
        return all.distinctBy { it.id }
    }

    suspend fun news(): List<MediaItem> {
        val root = post("news")
        val array = appObject(root).optJSONArray("news") ?: return emptyList()
        val out = mutableListOf<MediaItem>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            out += MediaItem(
                id = o.str("link"),
                kind = ItemKind.NEWS,
                title = o.str("headline"),
                imageUrl = o.str("image"),
                subtitle = o.str("feed_name"),
                link = o.str("link"),
                excerpt = Ui.clean(o.optString("details")),
                date = formatNewsDate(o.str("created_at"))
            )
        }
        return out.filter { it.title.isNotBlank() && it.link.isNotBlank() }
    }

    /** "Tue, 15 Dec 2026 12:38:42 +0000" -> "15 Dec 2026". */
    private fun formatNewsDate(raw: String): String {
        val m = Regex("""(\d{1,2})\s+(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\s+(\d{4})""").find(raw)
        return if (m != null) "${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}" else ""
    }

    /**
     * Search across the catalogue. The endpoint also returns shows[] and
     * sports[], which this app does not play, so only movies + live_tv are
     * used. Cinex films are movies in the same table, so they appear here
     * as MOVIE and their details/playback work the same way.
     */
    suspend fun search(query: String): List<MediaItem> {
        val root = post("search", mapOf("search_text" to query))
        val app = appObject(root)
        val movies = parseMovies(app.optJSONArray("movies"), ItemKind.MOVIE)
        val live = parseLiveTv(app.optJSONArray("live_tv"))
        return movies + live
    }

    private fun nameList(array: JSONArray?, vararg keys: String): List<String> {
        if (array == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i)
            if (o == null) {
                val s = Ui.clean(array.optString(i))
                if (s.isNotBlank()) out += s
                continue
            }
            for (key in keys) {
                val s = o.str(key)
                if (s.isNotBlank()) {
                    out += s
                    break
                }
            }
        }
        return out.distinct()
    }

    /**
     * Full details for a movie/cinex film, including every quality URL and
     * subtitle track the API offers. Fields the API leaves blank stay blank
     * and the UI hides them.
     */
    suspend fun movieDetails(movieId: String): MovieDetails {
        val root = post("movies_details", mapOf("user_id" to "", "movie_id" to movieId))
        val o = appObject(root)

        val streams = mutableListOf<StreamOption>()
        val qualityFields = listOf(
            "1080p" to "video_url_1080",
            "720p" to "video_url_720",
            "480p" to "video_url_480",
            "Auto" to "video_url"
        )
        for ((label, key) in qualityFields) {
            val url = o.str(key)
            if (url.isNotBlank() && streams.none { it.url == url }) {
                streams += StreamOption(label, url)
            }
        }

        val subtitles = mutableListOf<SubtitleOption>()
        for (n in 1..3) {
            val url = o.str("subtitle_url$n")
            if (url.isNotBlank()) {
                val label = o.str("subtitle_language$n").ifBlank { "Subtitle $n" }
                subtitles += SubtitleOption(label, url)
            }
        }

        val poster = o.str("movie_poster")
        return MovieDetails(
            id = movieId,
            title = o.str("movie_title"),
            // No separate backdrop field exists; movie_image is the full
            // image, the poster is the fallback.
            backdropUrl = o.str("movie_image").ifBlank { poster },
            posterUrl = poster,
            description = Ui.cleanParagraphs(o.optString("description")),
            releaseDate = o.str("release_date"),
            imdbRating = o.str("imdb_rating"),
            contentRating = o.str("content_rating"),
            duration = o.str("movie_duration"),
            genres = nameList(o.optJSONArray("genre_list"), "genre_name", "name"),
            language = o.str("language_name"),
            cast = nameList(o.optJSONArray("actor_list"), "actor_name", "name"),
            directors = nameList(o.optJSONArray("director_list"), "director_name", "name"),
            streams = streams,
            subtitles = subtitles,
            related = parseMovies(o.optJSONArray("related_movies"), ItemKind.MOVIE)
                .filter { it.id != movieId }
        )
    }

    /** Channel details: title, logo, description, category, stream choices. */
    suspend fun liveDetails(tvId: String): LiveDetails {
        val root = post("livetv_details", mapOf("user_id" to "", "tv_id" to tvId))
        val o = appObject(root)

        val streams = mutableListOf<StreamOption>()
        val fields = listOf(
            "Server 1" to "tv_url",
            "Server 2" to "tv_url2",
            "Server 3" to "tv_url3"
        )
        for ((label, key) in fields) {
            val url = o.str(key)
            if (url.isNotBlank() && streams.none { it.url == url }) {
                streams += StreamOption(label, url)
            }
        }

        return LiveDetails(
            id = tvId,
            title = o.str("tv_title"),
            logoUrl = o.str("tv_logo"),
            description = Ui.cleanParagraphs(o.optString("description")),
            category = o.str("category_name"),
            streams = streams,
            related = parseLiveTv(o.optJSONArray("related_live_tv"))
                .filter { it.id != tvId }
        )
    }
}
