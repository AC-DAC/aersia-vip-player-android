package com.mateusrodcosta.apps.vidyamusic.features.playlist

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mateusrodcosta.apps.vidyamusic.domain.player.AudioController
import com.mateusrodcosta.apps.vidyamusic.domain.repository.PreferencesRepository
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.GetAvailablePlaylistsUseCase
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.PlaybackPlan
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.PreparePlaybackUseCase
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

    // The newest request to open a playlist, and which one it was. Only that one may land: a slow playlist
    // must not take over from one chosen after it.
    private var request = 0
    private var requestedPlaylistId: String? = null

    init {
        debugLog("PlaylistViewModel init")
        open(null, resume = true)
    }

    /** Loads a playlist (none given: the one played last) and plays it, from the saved position if [resume]. */
    private fun open(playlistId: String?, resume: Boolean) {
        val mine = ++request
        requestedPlaylistId = playlistId
        viewModelScope.launch {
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
                audioController.startPlaylist(
                    plan.playlist.id, plan.tracks, plan.offset,
                    plan.startIndex.takeUnless { plan.shuffle }, if (resume) plan.startPositionMs else 0L
                )
            }.onFailure { error ->
                _uiState.update { it.copy(error = error.message ?: "Unknown connection error", isLoading = false) }
            }
        }
    }

    // The player holds the playlist with or without its intro: a tapped track plays from the full one.
    private fun carryOn(plan: PlaybackPlan): Boolean =
        (0..1).any { offset -> audioController.adopt(plan.playlist.tracks.drop(offset)) }

    private fun debugLog(msg: String) {
        Log.d("PLAYLIST_DEBUG", msg)
    }

    fun selectPlaylist(playlistId: String) = open(playlistId, resume = false)

    /** The one that failed, which isn't always the one still playing. */
    fun reload() = open(requestedPlaylistId, resume = requestedPlaylistId == null)

    fun playTrack(trackIndex: Int) {
        val currentPlaylist = _uiState.value.selectedPlaylist ?: return
        // In shuffle mode too: the tapped track plays first, then random ones
        audioController.startPlaylist(currentPlaylist.id, currentPlaylist.tracks, 0, trackIndex, 0L)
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
