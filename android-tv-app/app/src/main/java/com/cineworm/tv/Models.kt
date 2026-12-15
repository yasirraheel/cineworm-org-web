package com.cineworm.tv

enum class ItemKind { MOVIE, LIVE_TV, CINEX, NEWS }

data class MediaItem(
    val id: String,
    val kind: ItemKind,
    val title: String,
    val imageUrl: String,
    val subtitle: String = "",
    val link: String = ""
)

data class RowData(
    val title: String,
    val kind: ItemKind,
    val items: List<MediaItem>
)
