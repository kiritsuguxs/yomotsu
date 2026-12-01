---
name: yomotsu-app
description: Change app-wide Android behavior in Yomotsu, including startup, navigation, shared settings, dependency initialization, and background jobs.
---

- Start with `app/src/main/AndroidManifest.xml` for Android entry points. Trace process initialization in `App.kt` and app navigation from `MainActivity.kt` under `app/src/main/java/eu/kanade/tachiyomi`.
- For dependency or settings changes, check how `App.kt` registers the Injekt modules. Find the preference owner and its consumers before changing a key or default. For settings that must carry forward after an upgrade, inspect the existing app migrations under `app/src/main/java/mihon/core/migration`.
- For background work, start from the relevant job's scheduling and cancellation callers. Check work identity and retry behavior when changes affect library updates, downloads, or backups.
- Validate affected startup and navigation paths on Android when available. Include an upgraded install if the change touches startup migrations or existing preferences.

For feature work, start with these app integration points and follow the feature into its shared modules:

| Area | Starting points |
| --- | --- |
| Manga and comics, anime playback, novels, OCR | Use the corresponding Yomotsu skill. |
| Browse, sources, extensions | Use the Yomotsu sources skill. |
| Library, categories, history, updates, profiles | Start in the matching UI package under `app/src/main/java/eu/kanade/tachiyomi/ui`. Check filters and the affected media types when changing shared behavior. |
| Downloads, tracking, backups, updater | Inspect the matching implementation under `app/src/main/java/eu/kanade/tachiyomi/data` and trace its caller. For backup or restore changes, check older backups and partial failures. |
| Shared UI and translations | Check `presentation-core`, `presentation-widget`, and the applicable `i18n`, `i18n-aniyomi`, or `i18n-at` resources. |
| Queries, schema, saved data | Use the Yomotsu storage skill. |
| Bugs with an unclear origin | Use the Yomotsu bug diagnosis skill to identify the failing path. |

For shared changes outside these areas, use `settings.gradle.kts` to locate the owning module and trace its app callers.
