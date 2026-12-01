---
name: yomotsu-anime
description: Change anime episode playback, stream selection, subtitles, casting, picture-in-picture, progress, or offline downloads in Yomotsu.
---

- Start in `app/src/main/java/eu/kanade/tachiyomi/ui/player`. Trace episode and stream selection through the loader and PlayerViewModel to PlayerActivity and AniyomiMPVView. Check PlayerObserver when callbacks drive UI or saved progress.
- For playback changes, compare the affected paths for streaming and downloaded episodes. Check resume and episode transitions when changing position or duration handling. For subtitles or audio, follow track selection through the player settings and check that switching episodes applies the intended defaults.
- For offline behavior, trace the queue and workers under `app/src/main/java/eu/kanade/tachiyomi/data/animedownload`. Check cancellation, retry, and cleanup of partial downloads when changing the download lifecycle.
- Verify lifecycle changes on Android with the affected mode, such as local playback, casting, or picture-in-picture.
