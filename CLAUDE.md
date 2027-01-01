# Aersia VIPVGM Player — Android

A native Android companion to the self-hosted web player (`aersia-vip-player-self-hosted-fork`):
background playback of the VIPVGM playlists with lock-screen and media-button controls. A fork
of VidyaMusic (MateusRodCosta), AGPLv3-or-later, for personal use; not on Google Play. Working
means: playback keeps going with the screen off, every playlist loads, and the position is
restored after a restart.

This repo is **public**. Nothing personal goes in code, comments, docs, commits or PR text.
This file is current state and standing rules only; features and the fork's changes are in
`README.md`. Point to the file that owns a fact instead of copying it here.

## How it fits together

| Part | Where | Notes |
|---|---|---|
| Modules `app/ core/ data/ domain/ features/` | Kotlin, Compose (Material 3), Media3, Koin, DataStore | Upstream's Clean Architecture layout; package names stay upstream's |
| Playlists | `app/src/main/assets/config.json` | The source of truth for ids, URLs and formats (JSON, or XML/XSPF for WAP). Omni is a composite of the others |
| CI (`.github/workflows/ci.yml`) | Every PR and push to `main` | `./gradlew assembleDebug testDebugUnitTest lintDebug` |
| Release (`android-release.yml`) | `v*` tag | Builds a debug APK and attaches it to the GitHub Release |
| Updates | Renovate, weekly | Minor/patch merge themselves once CI passes; majors wait |

## Done means

- `./gradlew assembleDebug testDebugUnitTest lintDebug` passes locally or in CI.
- A playback, persistence or UI change has been installed on a real phone and played, including
  with the screen off: unit tests don't cover Media3 or the foreground service.
- `README.md` matches the change (playlists, settings, CI).

## Standing rules

- **Playlist parity with the web player.** A playlist added or removed there is added or removed
  here in `config.json`, and in both READMEs. Why: a dead source (CPP, NXDOMAIN, removed
  2026-06-29) broke Omni until it was taken out.
- **Omni skips a failing source rather than failing whole.** Keep that when touching
  `LoadOmniPlaylistUseCase`.
- **Keep upstream's attribution and the AGPL licence.** Changes stay under AGPLv3-or-later and the
  source stays public.
- **A migration deletes what it replaces, in the same change.** Why: two systems side by side go
  stale unnoticed.

## Open items

None.
