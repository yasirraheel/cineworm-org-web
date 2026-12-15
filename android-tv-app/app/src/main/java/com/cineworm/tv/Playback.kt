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
        val first = playable.first().url
        if (first.contains("youtube.com") || first.contains("youtu.be")) {
            Toast.makeText(context, R.string.external_player, Toast.LENGTH_SHORT).show()
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(first))) }
            return
        }
        val intent = Intent(context, PlayerActivity::class.java)
        intent.putExtra(PlayerActivity.EXTRA_TITLE, title)
        intent.putExtra(PlayerActivity.EXTRA_STREAMS, streamsToJson(playable))
        intent.putExtra(PlayerActivity.EXTRA_SUBTITLES, subtitlesToJson(subtitles))
        intent.putExtra(PlayerActivity.EXTRA_IS_LIVE, isLive)
        context.startActivity(intent)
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
                val url = o.optString("url")
                if (url.isBlank()) null else StreamOption(o.optString("label", "Auto"), url)
            }
        }.getOrDefault(emptyList())
    }

    fun parseSubtitles(json: String?): List<SubtitleOption> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url")
                if (url.isBlank()) null else SubtitleOption(o.optString("label", "Subtitle"), url)
            }
        }.getOrDefault(emptyList())
    }
}
