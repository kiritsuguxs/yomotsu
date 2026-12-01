# Yomotsu agent instructions

Yomotsu is an Android app for manga, anime, and novels based on Mihon. Preserve existing behavior and architecture.

## Workflow
- Follow .agents/rules/yomotsu_workflow.md for Git and releases. Use temp/... branches; no PRs. Never merge, delete branches, publish or change CI without explicit authorization and verified prerequisites.
- Inspect git status and current branch before changes; preserve existing user edits.
- Search symbols and call sites before reading large files or creating new implementations. Read only relevant ranges. Avoid generated files, binaries, build outputs and unrelated modules.
- Keep changes focused; reuse existing abstractions. No speculative refactors, new dependencies or changes to public contracts without justification.
- Use specialist skills in .agents/skills only when relevant. Do not spawn agents for trivial tasks; parallelize independent read-only investigations only when useful.

## Module map
- app: Android application and feature integration.
- domain, data: business logic and persistence; preserve existing dependency direction and contracts.
- core/common, core/archive, core/viewmodel, core-metadata: shared components.
- presentation-core, presentation-widget: shared UI.
- source-api, source-local: source contracts and local sources.
- ppocr-sdk, dbnet-native: OCR/native integration; inspect existing native and model documentation before changes.
- i18n, i18n-aniyomi, i18n-at: localized resources; preserve keys and placeholders.
- settings.gradle.kts and gradle version catalogs define modules and dependencies.

## Validation
- Use the JDK specified in .github/.java-version and Gradle wrapper; inspect build.yml for current CI commands.
- Relevant tests first; full CI uses `./gradlew :core:common:testDebugUnitTest :domain:testDebugUnitTest :app:testDebugUnitTest`, `./gradlew verifySqlDelightMigration`, and `./gradlew assembleRelease -Penable-updater`.
- Markdown-only changes do not trigger Build & Test under current path filters. Do not alter CI merely to force a run.
- Review diff for duplicated logic, broken contracts, migration issues, resource leaks and unintended changes. Report actual test results and blockers; never claim unrun tests passed.
- Record only durable, verified architectural decisions in relevant existing docs; do not create repetitive session logs or store credentials.

Respond concisely in the user's language. State changed files, validation and remaining risks.
