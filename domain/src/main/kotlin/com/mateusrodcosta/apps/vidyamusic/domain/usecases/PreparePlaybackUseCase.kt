package com.mateusrodcosta.apps.vidyamusic.domain.usecases

import com.mateusrodcosta.apps.vidyamusic.domain.entity.PlaylistConfigEntity
import com.mateusrodcosta.apps.vidyamusic.domain.entity.PlaylistEntity
import com.mateusrodcosta.apps.vidyamusic.domain.entity.TrackEntity
import com.mateusrodcosta.apps.vidyamusic.domain.repository.PreferencesRepository
import kotlinx.coroutines.flow.first

/**
 * A playlist ready to play: [tracks] is what goes to the player, [offset] how many were left off the
 * front (the intro), and [startIndex] and [startPositionMs] where it was left, counted in [tracks].
 */
data class PlaybackPlan(
    val playlist: PlaylistEntity,
    val tracks: List<TrackEntity>,
    val offset: Int,
    val startIndex: Int,
    val startPositionMs: Long,
    val shuffle: Boolean,
)

/** Loads a playlist, or without an id the one played last, and works out where it was left. */
class PreparePlaybackUseCase(
    private val getAvailablePlaylists: GetAvailablePlaylistsUseCase,
    private val loadPlaylist: LoadPlaylistUseCase,
    private val loadOmniPlaylist: LoadOmniPlaylistUseCase,
    private val preferences: PreferencesRepository,
) {
    suspend operator fun invoke(playlistId: String? = null): Result<PlaybackPlan> {
        val available = getAvailablePlaylists().getOrElse { return Result.failure(it) }
        val config = choose(available, playlistId ?: preferences.lastPlaylistId.first())
            ?: return Result.failure(IllegalArgumentException("Playlist $playlistId not found"))
        val playlist = (if (config.isComposite) loadOmniPlaylist(config) else loadPlaylist(config.id))
            .getOrElse { return Result.failure(it) }

        // Only where the first track is an intro: Source and Omni begin with a song.
        val skip = config.hasIntro && playlist.tracks.size > 1 && preferences.skipPlaylistIntro.first()
        val offset = if (skip) 1 else 0
        val saved = resumeAt(playlist.tracks, preferences.getLastTrack(playlist.id))
        val tracks = playlist.tracks.drop(offset)
        return Result.success(
            PlaybackPlan(
                playlist = playlist,
                tracks = tracks,
                offset = offset,
                startIndex = (saved - offset).coerceIn(0, maxOf(0, tracks.lastIndex)),
                startPositionMs = if (saved >= offset) preferences.getLastPlaybackPositionMs(playlist.id) else 0L,
                shuffle = preferences.shuffleEnabled.first(),
            )
        )
    }

    private fun choose(available: List<PlaylistConfigEntity>, id: String?) =
        available.find { it.id == id }
            ?: available.firstOrNull { it.isComposite }
            ?: available.firstOrNull { it.isDefault }
            ?: available.firstOrNull()
}

/** Where a playlist was left: [index] in the full list, and the track itself. */
data class LastTrack(val index: Int, val url: String?)

/**
 * The saved track's place now. By address first: a playlist update moves the numbers, and going by those
 * resumed another song. The number is for a track that has gone, and for what older builds saved.
 */
fun resumeAt(tracks: List<TrackEntity>, saved: LastTrack): Int =
    tracks.indexOfFirst { it.url == saved.url }.takeIf { saved.url != null && it >= 0 }
        ?: saved.index.coerceIn(0, maxOf(0, tracks.lastIndex))
