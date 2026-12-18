package com.cineworm.tv

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single place that turns API stream/subtitle options into a PlayerActivity
 * launch. YouTube links cannot play in ExoPlayer, so they open externally
 * (same behaviour as v1).
 */
object Playback {

    fun play(
        context: Context,
        title: String,
        streams: List<StreamOption>,
        subtitles: List<SubtitleOption> = emptyList(),
        isLive: Boolean = false,
        randomQueue: Boolean = false,
        movieId: String = ""
    ) {
        val playable = streams.map { it.copy(url = extractEmbedSrc(it.url)) }
            .filter { it.url.isNotBlank() }
        if (playable.isEmpty()) {
            Toast.makeText(context, R.string.no_stream, Toast.LENGTH_LONG).show()
            return
        }
        // YouTube/Vimeo page links play EMBEDDED inside the app player
        // screen (official iframe player in a WebView). They are not
        // direct media files, so ExoPlayer can never play them; that
        // was the "stream could not be played" failure. Direct
        // HLS/DASH/MP4 streams stay in ExoPlayer. PlayerActivity
        // decides per stream, so all options are passed through.
        val direct = playable
        val intent = Intent(context, PlayerActivity::class.java)
        intent.putExtra(PlayerActivity.EXTRA_TITLE, Ui.clean(title))
        intent.putExtra(PlayerActivity.EXTRA_STREAMS, streamsToJson(direct))
        intent.putExtra(PlayerActivity.EXTRA_SUBTITLES, subtitlesToJson(subtitles))
        intent.putExtra(PlayerActivity.EXTRA_IS_LIVE, isLive)
        // Random queue (app-open autoplay): when this movie ends, the
        // player itself picks another random movie and keeps going.
        intent.putExtra(PlayerActivity.EXTRA_RANDOM_QUEUE, randomQueue)
        intent.putExtra(PlayerActivity.EXTRA_MOVIE_ID, movieId)
        context.startActivity(intent)
    }

    /** Live TV API sometimes returns a full <iframe ...> embed snippet. */
    fun extractEmbedSrc(url: String): String {
        val trimmed = url.trim()
        if (!trimmed.startsWith("<")) return trimmed
        val match = Regex("src=[\"']([^\"']+)[\"']").find(trimmed)
        return match?.groupValues?.get(1)?.trim() ?: trimmed
    }

    fun isVimeo(url: String): Boolean {
        val u = extractEmbedSrc(url).lowercase()
        return u.contains("vimeo.com/")
    }

    fun vimeoId(url: String): String? {
        val uri = runCatching { Uri.parse(extractEmbedSrc(url)) }.getOrNull() ?: return null
        return uri.pathSegments?.lastOrNull { it.all { c -> c.isDigit() } }
    }

    fun youTubeId(url: String): String? {
        val uri = runCatching { Uri.parse(extractEmbedSrc(url)) }.getOrNull() ?: return null
        val host = uri.host.orEmpty().lowercase()
        val segments = uri.pathSegments.orEmpty()
        return when {
            host.contains("youtu.be") -> segments.firstOrNull()
            segments.firstOrNull() in listOf("embed", "shorts", "live", "v") ->
                segments.getOrNull(1)
            else -> uri.getQueryParameter("v")
        }?.takeIf { it.isNotBlank() }
    }

    /** youtube.com/watch, /embed/, /shorts/, /live/, youtu.be, m./music. */
    fun isYouTube(url: String): Boolean {
        val u = url.trim().lowercase()
        return u.contains("youtube.com/") || u.contains("youtu.be/") ||
            u.contains("youtube-nocookie.com/")
    }

    /** Normalise embed/shorts/live links to a watch URL the YouTube app opens. */
    fun youTubeWatchUrl(url: String): String {
        val uri = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return url
        val host = uri.host.orEmpty().lowercase()
        val segments = uri.pathSegments.orEmpty()
        val id = when {
            host.contains("youtu.be") -> segments.firstOrNull()
            segments.firstOrNull() in listOf("embed", "shorts", "live", "v") ->
                segments.getOrNull(1)
            else -> uri.getQueryParameter("v")
        }
        return if (id.isNullOrBlank()) url
        else "https://www.youtube.com/watch?v=$id"
    }

    fun openYouTube(context: Context, url: String) {
        Toast.makeText(context, R.string.external_player, Toast.LENGTH_SHORT).show()
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(youTubeWatchUrl(url)))
        // Prefer the YouTube app; fall back to any browser.
        intent.setPackage("com.google.android.youtube")
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(youTubeWatchUrl(url)))
                )
            }
        }
    }

    fun streamsToJson(streams: List<StreamOption>): String {
        val array = JSONArray()
        for (s in streams) {
            array.put(JSONObject().put("label", s.label).put("url", s.url))
        }
        return array.toString()
    }

    fun subtitlesToJson(subtitles: List<SubtitleOption>): String {
        val array = JSONArray()
        for (s in subtitles) {
            array.put(JSONObject().put("label", s.label).put("url", s.url))
        }
        return array.toString()
    }

    fun parseStreams(json: String?): List<StreamOption> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val url = Ui.clean(o.optString("url"))
                if (url.isBlank()) null
                else StreamOption(Ui.clean(o.optString("label")).ifBlank { "Auto" }, extractEmbedSrc(url))
            }
        }.getOrDefault(emptyList())
    }

    fun parseSubtitles(json: String?): List<SubtitleOption> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val url = Ui.clean(o.optString("url"))
                if (url.isBlank()) null
                else SubtitleOption(Ui.clean(o.optString("label")).ifBlank { "Subtitle" }, url)
            }
        }.getOrDefault(emptyList())
    }
}
