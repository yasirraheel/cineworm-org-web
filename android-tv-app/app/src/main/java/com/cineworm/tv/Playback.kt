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
        isLive: Boolean = false
    ) {
        val playable = streams.filter { it.url.isNotBlank() }
        if (playable.isEmpty()) {
            Toast.makeText(context, R.string.no_stream, Toast.LENGTH_LONG).show()
            return
        }
        // YouTube videos must open in YouTube itself, never in the app
        // player. If the preferred stream is YouTube, or every stream is
        // YouTube, hand off externally. YouTube entries are also stripped
        // from the quality list so they can never reach ExoPlayer.
        val direct = playable.filterNot { isYouTube(it.url) }
        if (isYouTube(playable.first().url) || direct.isEmpty()) {
            openYouTube(context, playable.first { isYouTube(it.url) }.url)
            return
        }
        val intent = Intent(context, PlayerActivity::class.java)
        intent.putExtra(PlayerActivity.EXTRA_TITLE, Ui.clean(title))
        intent.putExtra(PlayerActivity.EXTRA_STREAMS, streamsToJson(direct))
        intent.putExtra(PlayerActivity.EXTRA_SUBTITLES, subtitlesToJson(subtitles))
        intent.putExtra(PlayerActivity.EXTRA_IS_LIVE, isLive)
        context.startActivity(intent)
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
                if (url.isBlank() || isYouTube(url)) null
                else StreamOption(Ui.clean(o.optString("label")).ifBlank { "Auto" }, url)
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
