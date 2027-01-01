package com.mateusrodcosta.apps.vidyamusic.data.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.mateusrodcosta.apps.vidyamusic.domain.repository.PreferencesRepository
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.LastTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Saves where each playlist was left. In the service, not the screen: Android can close the screen while the
 * music plays. Which playlist a track belongs to, and its place in it, travel with the track ([TrackMapper]).
 */
class PlaceKeeper(
    private val player: Player,
    private val preferences: PreferencesRepository,
    private val scope: CoroutineScope,
) : Player.Listener {
    private var whilePlaying: Job? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = saveNow()

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        whilePlaying?.cancel()
        whilePlaying = if (!isPlaying) null else scope.launch {
            while (true) {
                delay(SAVE_EVERY_MS)
                save()
            }
        }
        if (!isPlaying) saveNow()
    }

    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) saveNow()
    }

    suspend fun save() = save(player.currentMediaItem, player.currentPosition)

    private fun saveNow() {
        val item = player.currentMediaItem
        val positionMs = player.currentPosition
        scope.launch { save(item, positionMs) }
    }

    private suspend fun save(item: MediaItem?, positionMs: Long) {
        val extras = item?.mediaMetadata?.extras ?: return
        val playlistId = extras.getString(TrackMapper.EXTRA_PLAYLIST_ID) ?: return
        val track = LastTrack(extras.getInt(TrackMapper.EXTRA_INDEX), extras.getString(TrackMapper.EXTRA_URL))
        preferences.setLastPlayed(playlistId, track, positionMs.coerceAtLeast(0L))
    }

    private companion object {
        const val SAVE_EVERY_MS = 5_000L
    }
}
