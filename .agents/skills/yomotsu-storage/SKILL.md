---
name: yomotsu-storage
description: Change Yomotsu's SQLDelight queries, database schema, migrations, or persistence contracts shared by data and domain.
---

- Find query definitions in `data/src/main/sqldelight/tachiyomi/data` and dependent views in `data/src/main/sqldelight/tachiyomi/view`. Trace generated query calls through the data implementation to the domain contract and its app callers.
- For schema changes, keep the fresh-install schema and the next numbered migration under `data/src/main/sqldelight/tachiyomi/migrations` consistent. Check existing rows, defaults, foreign keys, and dependent views when their inputs change.
- Check library, updates, or history queries when a shared table changes. Inspect backup and restore consumers if persisted fields or identifiers change.
- Run `./gradlew verifySqlDelightMigration` when changing the schema or migrations, along with focused tests for affected consumers.
