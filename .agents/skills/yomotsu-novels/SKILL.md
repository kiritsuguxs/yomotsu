---
name: yomotsu-novels
description: Change novel browsing, chapter loading, reading, saved position, offline downloads, or EPUB import and export in Yomotsu.
---

- Start at `app/src/main/java/eu/kanade/tachiyomi/ui/browse/novel` for discovery and at NovelReaderActivity in `app/src/main/java/eu/kanade/tachiyomi/ui/reader` for reading. Trace chapter selection and saved position through the actual reader path.
- For source content and offline changes, inspect NovelSourceWrapper and the download implementation under `app/src/main/java/eu/kanade/tachiyomi/extension/novel`. Compare remote and downloaded chapters when they share a code path.
- For EPUB changes, inspect EpubPageLoader and NovelEpubExporter. Check chapter order, text encoding, and relative links or images when the change touches those paths. For layout or progress changes, verify that reopening the chapter restores the intended position.
