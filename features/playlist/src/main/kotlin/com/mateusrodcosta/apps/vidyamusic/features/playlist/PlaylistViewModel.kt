package com.mateusrodcosta.apps.vidyamusic.features.playlist

import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mateusrodcosta.apps.vidyamusic.domain.entity.TrackEntity
import com.mateusrodcosta.apps.vidyamusic.domain.player.AudioController
import com.mateusrodcosta.apps.vidyamusic.domain.player.PlayerState
import com.mateusrodcosta.apps.vidyamusic.domain.repository.PreferencesRepository
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.GetAvailablePlaylistsUseCase
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.LastTrack
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.PlaybackPlan
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.PreparePlaybackUseCase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class PlaylistViewModel(
    private val preparePlaybackUseCase: PreparePlaybackUseCase,
    private val getAvailablePlaylistsUseCase: GetAvailablePlaylistsUseCase,
    private val audioController: AudioController,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlaylistUiState())
    val uiState: StateFlow<PlaylistUiState> = _uiState.asStateFlow()

    private val _debugEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val debugEvents: SharedFlow<String> = _debugEvents.asSharedFlow()

    val playerState = audioController.playerState
    val currentTrack = audioController.currentTrack

    val currentPositionMs = audioController.currentPositionMs
    val bufferedPositionMs = audioController.bufferedPositionMs
    val durationMs = audioController.durationMs
    val shuffleEnabled = audioController.shuffleEnabled
    val playRequested = audioController.playRequested

    private var playingTracks: List<TrackEntity> = emptyList()

    // How many tracks were left off the front of the playlist (the intro). The saved position
    // counts from the full playlist, because a track tapped in the list plays from that one.
    private var playingOffset = 0

    // The playlist those tracks belong to. Not the selected one: that changes as soon as a new
    // playlist has loaded, while the old one is still playing.
    private var playingPlaylistId: String? = null

    // The newest request to open a playlist, and which one it was. Only that one may land: a slow playlist
    // must not take over from one chosen after it.
    private var request = 0
    private var requestedPlaylistId: String? = null

    private val saveInBackground = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            runBlocking { savePosition() }
        }
    }

    init {
        debugLog("PlaylistViewModel init")
        open(null, resume = true)
        observeTrackChangesForSave()
        ProcessLifecycleOwner.get().lifecycle.addObserver(saveInBackground)
        periodicPositionSave()
    }

    // Playback goes on without this screen. Left behind, the observer kept the old screen's playlist in memory
    // and went on saving positions under it.
    override fun onCleared() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(saveInBackground)
    }

    private suspend fun savePosition() {
        val (index, positionMs) = audioController.currentPlaybackSnapshot() ?: return
        val playlistId = playingPlaylistId ?: return
        val track = playingTracks.getOrNull(index) ?: return
        preferencesRepository.setLastPlayed(playlistId, LastTrack(index + playingOffset, track.url), positionMs)
    }

    private fun observeTrackChangesForSave() {
        viewModelScope.launch {
            audioController.currentTrack.collect { track ->
                if (track == null) return@collect
                val idx = playingTracks.indexOf(track)
                val playlistId = playingPlaylistId ?: return@collect
                debugLog("trackChange: playlist=$playlistId idx=$idx track=${track.id}")
                if (idx >= 0) {
                    preferencesRepository.setLastPlayed(playlistId, LastTrack(idx + playingOffset, track.url), 0L)
                }
            }
        }
    }

    private fun periodicPositionSave() {
        viewModelScope.launch {
            while (true) {
                delay(5_000L)
                if (playerState.value == PlayerState.PLAYING) savePosition()
            }
        }
    }

    /** Loads a playlist (none given: the one played last) and plays it, from the saved position if [resume]. */
    private fun open(playlistId: String?, resume: Boolean) {
        val mine = ++request
        requestedPlaylistId = playlistId
        viewModelScope.launch {
            savePosition()
            _uiState.update { it.copy(isLoading = true, error = null) }
            if (_uiState.value.availablePlaylists.isEmpty()) {
                getAvailablePlaylistsUseCase().onSuccess { playlists ->
                    _uiState.update { it.copy(availablePlaylists = playlists) }
                }
            }

            val result = preparePlaybackUseCase(playlistId)
            if (mine != request) return@launch

            result.onSuccess { plan ->
                _uiState.update { it.copy(selectedPlaylist = plan.playlist, isLoading = false) }
                preferencesRepository.setLastPlaylistId(plan.playlist.id)
                if (plan.tracks.isEmpty()) return@onSuccess
                // Android can close this screen while the music plays. Opened again, it carries on.
                if (resume && carryOn(plan)) return@onSuccess
                audioController.setShuffleEnabled(plan.shuffle)
                startPlaying(
                    plan.playlist.id, plan.tracks, plan.offset,
                    plan.startIndex.takeUnless { plan.shuffle }, if (resume) plan.startPositionMs else 0L
                )
            }.onFailure { error ->
                _uiState.update { it.copy(error = error.message ?: "Unknown connection error", isLoading = false) }
            }
        }
    }

    // The player holds the playlist with or without its intro: a tapped track plays from the full one.
    private fun carryOn(plan: PlaybackPlan): Boolean {
        for (offset in 0..1) {
            val tracks = plan.playlist.tracks.drop(offset)
            playingPlaylistId = plan.playlist.id
            playingTracks = tracks
            playingOffset = offset
            if (audioController.adopt(tracks)) return true
        }
        playingPlaylistId = null
        return false
    }

    private fun debugLog(msg: String) {
        Log.d("PLAYLIST_DEBUG", msg)
    }

    fun selectPlaylist(playlistId: String) = open(playlistId, resume = false)

    /** The one that failed, which isn't always the one still playing. */
    fun reload() = open(requestedPlaylistId, resume = requestedPlaylistId == null)

    fun playTrack(trackIndex: Int) {
        val currentPlaylist = _uiState.value.selectedPlaylist ?: return
        // In shuffle mode too: the tapped track plays first, then random ones
        startPlaying(currentPlaylist.id, currentPlaylist.tracks, 0, trackIndex, 0L)
    }

    // Together and without suspending, so a position is never saved under the wrong playlist.
    private fun startPlaying(playlistId: String, tracks: List<TrackEntity>, offset: Int, startIndex: Int?, startPositionMs: Long) {
        playingPlaylistId = playlistId
        playingTracks = tracks
        playingOffset = offset
        audioController.startPlaylist(tracks, startIndex, startPositionMs)
    }

    fun togglePlayPause() {
        if (playRequested.value) {
            audioController.pause()
        } else {
            audioController.play()
        }
    }

    fun resume() {
        audioController.play()
    }

    fun skipToNext() {
        audioController.skipToNext()
    }

    fun skipToPrevious() {
        audioController.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        audioController.seekTo(positionMs)
    }

    fun toggleShuffle() {
        val newValue = !shuffleEnabled.value
        audioController.setShuffleEnabled(newValue)
        viewModelScope.launch {
            preferencesRepository.setShuffleEnabled(newValue)
        }
    }
}
