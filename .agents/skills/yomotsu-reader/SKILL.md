---
name: yomotsu-reader
description: Change manga or comic reading behavior in Yomotsu, including navigation, progress, gestures, layout, and reader settings.
---

- Start in `app/src/main/java/eu/kanade/tachiyomi/ui/reader`. Trace manga behavior from `ReaderActivity` and `ReaderViewModel` to the active implementation under `viewer/`.
- For navigation and progress fixes, trace the displayed page through chapter transitions and saved progress. Check each viewer mode that shares the changed code, including right-to-left paging and vertical scrolling where applicable.
- For reader settings, trace the preference from its UI to its consumers. Check existing saved values and defaults plus chapter reopening if the change affects persisted state.
- Use the relevant app unit tests. For layout or gestures, reproduce the affected behavior on Android when a device is available.
