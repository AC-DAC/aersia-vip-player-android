package com.mateusrodcosta.apps.vidyamusic.data.player

import androidx.core.net.toUri
import androidx.core.os.bundleOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.mateusrodcosta.apps.vidyamusic.domain.entity.TrackEntity

class TrackMapper(
    private val packageName: String
) {
    /** [index] counts from the full playlist, its intro included. */
    fun mapToMediaItem(track: TrackEntity, playlistId: String, index: Int): MediaItem {
        val artworkUri = "android.resource://$packageName/drawable/cover_art".toUri()

        return MediaItem.Builder()
            .setMediaId(track.id.toString())
            .setUri(track.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.game)
                    .setComposer(track.comp)
                    .setArtworkUri(artworkUri)
                    .setExtras(
                        bundleOf(
                            EXTRA_PLAYLIST_ID to playlistId,
                            EXTRA_INDEX to index,
                            EXTRA_URL to track.url,
                            EXTRA_FALLBACK_URL to track.fallbackUrl,
                        )
                    )
                    .build()
            )
            .build()
    }

    companion object {
        const val EXTRA_PLAYLIST_ID = "playlist_id"
        const val EXTRA_INDEX = "index"
        const val EXTRA_URL = "url"
        const val EXTRA_FALLBACK_URL = "fallback_url"
    }
}
