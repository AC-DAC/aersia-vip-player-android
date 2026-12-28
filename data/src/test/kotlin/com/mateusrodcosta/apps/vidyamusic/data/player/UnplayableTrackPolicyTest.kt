package com.mateusrodcosta.apps.vidyamusic.data.player

import androidx.media3.common.PlaybackException
import com.mateusrodcosta.apps.vidyamusic.data.player.UnplayableTrackPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnplayableTrackPolicyTest {
    private val policy = UnplayableTrackPolicy()

    @Test
    fun `tries the fallback before giving up on a track`() {
        assertEquals(Action.FALLBACK, policy.onFailure(hasFallback = true, hasNext = true))
        assertEquals(Action.SKIP, policy.onFailure(hasFallback = false, hasNext = true))
    }

    @Test
    fun `stops at the third failure in a row, then starts counting again`() {
        val actions = List(4) { policy.onFailure(hasFallback = false, hasNext = true) }
        assertEquals(listOf(Action.SKIP, Action.SKIP, Action.STOP, Action.SKIP), actions)
    }

    @Test
    fun `a track that plays resets the count`() {
        repeat(5) {
            assertEquals(Action.SKIP, policy.onFailure(hasFallback = false, hasNext = true))
            policy.onPlaying()
        }
    }

    @Test
    fun `stops when there is no other track`() {
        assertEquals(Action.STOP, policy.onFailure(hasFallback = false, hasNext = false))
    }

    @Test
    fun `a lost connection is not the track's fault`() {
        assertTrue(UnplayableTrackHandler.isTrackProblem(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertFalse(UnplayableTrackHandler.isTrackProblem(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
    }
}
