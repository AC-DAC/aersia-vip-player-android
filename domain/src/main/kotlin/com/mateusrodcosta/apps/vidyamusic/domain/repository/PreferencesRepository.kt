package com.mateusrodcosta.apps.vidyamusic.domain.repository

import com.mateusrodcosta.apps.vidyamusic.core.enums.ThemeMode
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.LastTrack
import kotlinx.coroutines.flow.Flow

interface PreferencesRepository {
    val themeMode: Flow<ThemeMode>
    val useDynamicColor: Flow<Boolean>
    val skipPlaylistIntro: Flow<Boolean>
    val lastPlaylistId: Flow<String?>
    val bluetoothAutoLaunch: Flow<Boolean>
    val shuffleEnabled: Flow<Boolean>

    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setUseDynamicColor(useDynamic: Boolean)
    suspend fun setSkipPlaylistIntro(skip: Boolean)
    suspend fun setLastPlaylistId(id: String)
    suspend fun getLastTrack(playlistId: String): LastTrack
    suspend fun getLastPlaybackPositionMs(playlistId: String): Long

    /** Where a playlist was left. All of it at once, so a position never belongs to another track. */
    suspend fun setLastPlayed(playlistId: String, track: LastTrack, positionMs: Long)
    suspend fun setBluetoothAutoLaunch(enabled: Boolean)
    suspend fun setShuffleEnabled(enabled: Boolean)
}