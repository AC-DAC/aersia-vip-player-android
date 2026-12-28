package com.mateusrodcosta.apps.vidyamusic.data.player

/**
 * What to do when a track can't be played. Stops after [maxFailures] in a row, so a server that
 * is down doesn't send the player through the whole playlist (the web player does the same).
 */
class UnplayableTrackPolicy(private val maxFailures: Int = 3) {
    enum class Action { FALLBACK, SKIP, STOP }

    /** Tracks given up on since one last played. */
    var failures = 0
        private set

    fun onPlaying() {
        failures = 0
    }

    fun onFailure(hasFallback: Boolean, hasNext: Boolean): Action {
        if (hasFallback) return Action.FALLBACK
        failures += 1
        return if (hasNext && failures < maxFailures) Action.SKIP else Action.STOP.also { failures = 0 }
    }
}
