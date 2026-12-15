package com.cineworm.tv

enum class ItemKind { MOVIE, LIVE_TV, CINEX, NEWS }

data class MediaItem(
    val id: String,
    val kind: ItemKind,
    val title: String,
    val imageUrl: String,
    val subtitle: String = "",
    val link: String = "",
    val excerpt: String = "",
    val date: String = ""
) {
    /** Portrait poster cards for films, landscape cards for TV/news. */
    val wide: Boolean get() = kind == ItemKind.LIVE_TV || kind == ItemKind.NEWS
}

data class RowData(
    val title: String,
    val kind: ItemKind,
    val items: List<MediaItem>
)

/** One playable stream choice, e.g. label "720p" or "Server 2". */
data class StreamOption(val label: String, val url: String)

/** One sideloaded subtitle track from the API. */
data class SubtitleOption(val label: String, val url: String)

/**
 * Full movie/cinex details from movies_details. Every field may be blank:
 * the API has no separate backdrop, so [backdropUrl] is movie_image and
 * falls back to the poster.
 */
data class MovieDetails(
    val id: String,
    val title: String,
    val backdropUrl: String,
    val posterUrl: String,
    val description: String,
    val releaseDate: String,
    val imdbRating: String,
    val contentRating: String,
    val duration: String,
    val genres: List<String>,
    val language: String,
    val cast: List<String>,
    val directors: List<String>,
    val streams: List<StreamOption>,
    val subtitles: List<SubtitleOption>,
    val related: List<MediaItem>
) {
    val year: String get() = releaseDate.take(4).takeIf { it.length == 4 && it.all { c -> c.isDigit() } } ?: ""

    /** "8.4 IMDb  •  2023  •  2h 10m  •  PG-13" style line, blanks skipped. */
    fun metaLine(): String {
        val parts = mutableListOf<String>()
        fun usable(v: String) = v.isNotBlank() && !v.equals("null", true)
        if (usable(imdbRating) && imdbRating != "0" && imdbRating != "0.0") {
            parts += "$imdbRating IMDb"
        }
        if (usable(year)) parts += year
        if (usable(duration)) parts += duration
        if (usable(contentRating)) parts += contentRating
        if (usable(language)) parts += language
        return parts.joinToString("  •  ")
    }
}

/** Live channel details from livetv_details. */
data class LiveDetails(
    val id: String,
    val title: String,
    val logoUrl: String,
    val description: String,
    val category: String,
    val streams: List<StreamOption>,
    val related: List<MediaItem>
)
