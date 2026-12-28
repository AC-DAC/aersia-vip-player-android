package com.mateusrodcosta.apps.vidyamusic.data.player

import androidx.annotation.StringRes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.mateusrodcosta.apps.vidyamusic.data.R

/**
 * Keeps the music going past a track the server doesn't have, or one the phone can't play: its
 * fallback is tried first, then the next track. Without this the player stops with no message.
 *
 * A lost connection is left alone: every track would fail, and AudioControllerImpl reports it.
 */
class UnplayableTrackHandler(
    private val player: Player,
    private val showMessage: (Int) -> Unit
) : Player.Listener {

    private val policy = UnplayableTrackPolicy()

    // Where the first failure in a row happened, to go back to if they all fail
    private var firstFailedIndex = 0

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) policy.onPlaying()
    }

    override fun onPlayerError(error: PlaybackException) {
        if (!isTrackProblem(error.errorCode)) return
        val item = player.currentMediaItem ?: return
        val index = player.currentMediaItemIndex
        val fallback = item.mediaMetadata.extras?.getString(TrackMapper.EXTRA_FALLBACK_URL)
            ?.takeIf { it != item.localConfiguration?.uri?.toString() }

        if (policy.failures == 0) firstFailedIndex = index
        when (policy.onFailure(hasFallback = fallback != null, hasNext = player.mediaItemCount > 1)) {
            UnplayableTrackPolicy.Action.FALLBACK -> {
                player.replaceMediaItem(index, item.buildUpon().setUri(fallback).build())
                player.prepare()
            }

            UnplayableTrackPolicy.Action.SKIP -> {
                show(R.string.playback_track_skipped)
                player.seekToNextMediaItem()
                player.prepare()
            }

            UnplayableTrackPolicy.Action.STOP -> {
                show(R.string.playback_stopped_unavailable)
                player.pause()
                player.seekTo(firstFailedIndex, 0L)
            }
        }
    }

    private fun show(@StringRes message: Int) = showMessage(message)

    companion object {
        /** True when this track is at fault, false when the connection or the player is. */
        fun isTrackProblem(errorCode: Int): Boolean = when (errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true

            else -> false
        }
    }
}
