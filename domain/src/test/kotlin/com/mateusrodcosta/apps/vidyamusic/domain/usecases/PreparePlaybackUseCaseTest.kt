package com.mateusrodcosta.apps.vidyamusic.domain.usecases

import com.mateusrodcosta.apps.vidyamusic.domain.entity.ConfigFileEntity
import com.mateusrodcosta.apps.vidyamusic.domain.entity.PlaylistConfigEntity
import com.mateusrodcosta.apps.vidyamusic.domain.entity.PlaylistEntity
import com.mateusrodcosta.apps.vidyamusic.domain.entity.TrackEntity
import com.mateusrodcosta.apps.vidyamusic.domain.repository.ConfigRepository
import com.mateusrodcosta.apps.vidyamusic.domain.repository.PlaylistRepository
import com.mateusrodcosta.apps.vidyamusic.domain.repository.PreferencesRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreparePlaybackUseCaseTest {
    private fun track(name: String) = TrackEntity(game = name, title = name, comp = "", file = name, url = "https://x/$name")
    private fun config(id: String, intro: Boolean = false, of: List<String> = emptyList()) =
        PlaylistConfigEntity(id = id, order = 1, name = id, description = "", isComposite = of.isNotEmpty(), constituentIds = of, hasIntro = intro)

    private val playlists = listOf(config("omni", of = listOf("vip", "source")), config("vip", intro = true), config("source"))
    private val preferences = mockk<PreferencesRepository>()
    private val repository = mockk<PlaylistRepository>()

    private fun prepare(last: LastTrack, positionMs: Long = 5000, skipIntro: Boolean = false): PreparePlaybackUseCase {
        every { preferences.lastPlaylistId } returns flowOf("vip")
        every { preferences.skipPlaylistIntro } returns flowOf(skipIntro)
        every { preferences.shuffleEnabled } returns flowOf(true)
        coEvery { preferences.getLastTrack(any()) } returns last
        coEvery { preferences.getLastPlaybackPositionMs(any()) } returns positionMs
        val configs = object : ConfigRepository {
            override suspend fun loadConfig() = Result.success(ConfigFileEntity("vip", playlists))
            override suspend fun getAvailablePlaylists() = Result.success(playlists)
        }
        return PreparePlaybackUseCase(
            GetAvailablePlaylistsUseCase(configs), LoadPlaylistUseCase(configs, repository), LoadOmniPlaylistUseCase(configs, repository), preferences
        )
    }

    private fun serves(vararg names: String) = coEvery { repository.fetchPlaylist(any()) } answers {
        val c = firstArg<PlaylistConfigEntity>()
        Result.success(PlaylistEntity(id = c.id, name = c.name, description = "", tracks = names.map(::track)))
    }

    @Test
    fun `a playlist update that moves the tracks still resumes the same song`() = runTest {
        serves("intro", "new", "a", "b")
        val plan = prepare(LastTrack(1, "https://x/a"))().getOrThrow()
        assertEquals("a", plan.tracks[plan.startIndex].title)
        assertEquals(5000L, plan.startPositionMs)
        assertTrue(plan.shuffle)
    }

    @Test
    fun `a song that has gone, or a place saved by an older build, goes by its number`() = runTest {
        serves("intro", "a", "b")
        assertEquals(2, prepare(LastTrack(2, "https://x/gone"))().getOrThrow().startIndex)
        assertEquals(1, prepare(LastTrack(1, null))().getOrThrow().startIndex)
        assertEquals(2, prepare(LastTrack(99, null))().getOrThrow().startIndex)
    }

    @Test
    fun `skipping the intro leaves out an intro and never a song`() = runTest {
        serves("first", "a", "b")
        val vip = prepare(LastTrack(2, "https://x/b"), skipIntro = true)("vip").getOrThrow()
        assertEquals(listOf("a", "b"), vip.tracks.map { it.title })
        assertEquals("b", vip.tracks[vip.startIndex].title)
        assertEquals(3, prepare(LastTrack(0, null), skipIntro = true)("source").getOrThrow().tracks.size)
        assertEquals(6, prepare(LastTrack(0, null), skipIntro = true)("omni").getOrThrow().tracks.size)
        // Left inside the intro, which is now skipped: its position doesn't carry over to the first song.
        assertEquals(0L, prepare(LastTrack(0, "https://x/first"), skipIntro = true)("vip").getOrThrow().startPositionMs)
    }

    @Test
    fun `omni carries on without one source, and fails when none load`() = runTest {
        coEvery { repository.fetchPlaylist(any()) } answers {
            if (firstArg<PlaylistConfigEntity>().id == "vip") Result.failure(Exception("down"))
            else Result.success(PlaylistEntity(id = "source", name = "", description = "", tracks = listOf(track("s"))))
        }
        assertEquals(1, prepare(LastTrack(0, null))("omni").getOrThrow().tracks.size)
        coEvery { repository.fetchPlaylist(any()) } returns Result.failure(Exception("offline"))
        assertEquals("offline", prepare(LastTrack(0, null))("omni").exceptionOrNull()?.message)
    }
}
