package com.mateusrodcosta.apps.vidyamusic.domain.player

import com.mateusrodcosta.apps.vidyamusic.domain.entity.TrackEntity
import kotlinx.coroutines.flow.StateFlow

interface AudioController {
    val playerState: StateFlow<PlayerState>
    val currentTrack: StateFlow<TrackEntity?>
    val currentPositionMs: StateFlow<Long>
    val durationMs: StateFlow<Long>
    val bufferedPositionMs: StateFlow<Long>
    val shuffleEnabled: StateFlow<Boolean>

    /** Playing, or about to once enough has loaded: what a Pause button stops. */
    val playRequested: StateFlow<Boolean>

    /** Without a [startIndex] the player picks the track: a random one in shuffle mode. */
    fun startPlaylist(tracks: List<TrackEntity>, startIndex: Int? = 0, startPositionMs: Long = 0L)
    /** True if the player already holds exactly these [tracks]: then it carries on, and nothing is restarted. */
    fun adopt(tracks: List<TrackEntity>): Boolean
    fun setShuffleEnabled(enabled: Boolean)

    fun currentPlaybackSnapshot(): Pair<Int, Long>?

    fun play()
    fun pause()
    fun stop()

    fun skipToNext()
    fun skipToPrevious()
    fun seekTo(positionMs: Long)
}