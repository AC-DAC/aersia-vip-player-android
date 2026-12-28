package com.mateusrodcosta.apps.vidyamusic.domain.entity

data class TrackEntity(
    val id: Int? = null,
    val game: String,
    val title: String,
    val comp: String,
    val arr: String? = null,
    val file: String,
    val url: String,
    /** Played instead when [url] can't be (the normal version of a Source track). */
    val fallbackUrl: String? = null,
)
