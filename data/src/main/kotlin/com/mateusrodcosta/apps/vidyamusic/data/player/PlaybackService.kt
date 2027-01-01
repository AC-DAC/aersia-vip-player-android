package com.mateusrodcosta.apps.vidyamusic.data.player

import android.app.PendingIntent
import android.content.Intent
import android.widget.Toast
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.mateusrodcosta.apps.vidyamusic.domain.repository.PreferencesRepository
import com.mateusrodcosta.apps.vidyamusic.domain.usecases.PreparePlaybackUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.inject

class PlaybackService : MediaLibraryService() {
    private var mediaSession: MediaLibrarySession? = null
    private val preparePlayback: PreparePlaybackUseCase by inject()
    private val trackMapper: TrackMapper by inject()
    private val preferences: PreferencesRepository by inject()
    private var placeKeeper: PlaceKeeper? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate() {
        super.onCreate()

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        val player = ExoPlayer.Builder(this)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build().apply {
                playWhenReady = true
                repeatMode = Player.REPEAT_MODE_ALL
            }
        placeKeeper = PlaceKeeper(player, preferences, scope).also(player::addListener)
        player.addListener(UnplayableTrackHandler(player) {
            Toast.makeText(applicationContext, it, Toast.LENGTH_LONG).show()
        })

        val intent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = intent?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        val callback = object : MediaLibrarySession.Callback {
            @UnstableApi
            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                isForPlayback: Boolean
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                // Play on a headset after the app was closed: carry on with the playlist played last.
                val answer = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
                scope.launch {
                    preparePlayback().mapCatching { plan ->
                        require(plan.tracks.isNotEmpty()) { "The playlist is empty" }
                        mediaSession.player.shuffleModeEnabled = plan.shuffle
                        MediaSession.MediaItemsWithStartPosition(
                            plan.tracks.mapIndexed { i, track -> trackMapper.mapToMediaItem(track, plan.playlist.id, i + plan.offset) },
                            plan.startIndex, plan.startPositionMs
                        )
                    }.onSuccess(answer::set).onFailure(answer::setException)
                }
                return answer
            }

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: MediaLibraryService.LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val root = MediaItem.Builder()
                    .setMediaId("root")
                    // Required: without it this throws, and Android's own media controls ask for the root
                    // (after a restart, for one), which crashed the app.
                    .setMediaMetadata(
                        MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build()
                    )
                    .build()
                return Futures.immediateFuture(LibraryResult.ofItem(root, params))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: MediaLibraryService.LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
            }
        }

        val builder = MediaLibrarySession.Builder(this, player, callback)
        if (pendingIntent != null) {
            builder.setSessionActivity(pendingIntent)
        }
        mediaSession = builder.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaSession
    }

    override fun onDestroy() {
        runBlocking { placeKeeper?.save() }
        scope.cancel()
        mediaSession?.player?.release()
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}