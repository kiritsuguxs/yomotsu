---
name: yomotsu-sources
description: Change source discovery, extension loading and installation, local sources, or the source contracts shared by manga, anime, and novels.
---

- Trace the affected browse flow under `app/src/main/java/eu/kanade/tachiyomi/ui/browse` to its source or extension implementation. Inspect `app/src/main/java/eu/kanade/tachiyomi/extension` for extension loading, registration, and novel adapters.
- Check `source-api` before changing a shared contract and `source-local` for local catalog behavior. Verify compatibility with installed extensions when changing IDs, registration, or interfaces.
- If saved entries are affected, trace how source IDs resolve after an extension update or removal. For extension installation changes, verify the relevant install, update, or removal path and preserve existing trust checks.
