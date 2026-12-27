package eu.kanade.tachiyomi.extension.novel.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable
data class NovelQueuePendingItem(
    val chapterId: Long,
    val mangaId: Long,
    val enqueuedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class NovelQueueFailure(
    val chapterId: Long,
    val mangaId: Long,
    val failedStep: String,
    val reason: String,
    val failedAtMs: Long = System.currentTimeMillis(),
)

@Serializable
data class NovelQueueSnapshot(
    val pausedAll: Boolean = false,
    val pausedMangaIds: Set<Long> = emptySet(),
    val pending: List<NovelQueuePendingItem> = emptyList(),
    val failures: List<NovelQueueFailure> = emptyList(),
    val legacyMigrated: Boolean = false,
)

/**
 * Atomic JSON-backed queue for novel downloads so pending items, per-work pause flags,
 * and download failures survive process restarts without losing failed chapters.
 */
class NovelQueueStore(private val queueFile: File) {

    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private var cachedSnapshot: NovelQueueSnapshot? = null
    private val _snapshot = MutableStateFlow(load())
    val snapshot: StateFlow<NovelQueueSnapshot> = _snapshot.asStateFlow()

    private fun ensureLoadedLocked(): NovelQueueSnapshot {
        cachedSnapshot?.let { return it }
        val loaded = if (!queueFile.isFile) {
            NovelQueueSnapshot()
        } else {
            runCatching {
                val raw = queueFile.readText()
                if (raw.isBlank()) {
                    NovelQueueSnapshot()
                } else {
                    json.decodeFromString<NovelQueueSnapshot>(raw)
                }
            }.getOrDefault(NovelQueueSnapshot())
        }
        cachedSnapshot = loaded
        return loaded
    }

    private fun persistLocked(next: NovelQueueSnapshot) {
        writeAtomic(next)
        cachedSnapshot = next
        _snapshot.value = next
    }

    fun load(): NovelQueueSnapshot = synchronized(lock) {
        ensureLoadedLocked()
    }

    fun isPending(chapterId: Long): Boolean = synchronized(lock) {
        ensureLoadedLocked().pending.any { it.chapterId == chapterId }
    }

    fun isWorkPaused(mangaId: Long): Boolean = synchronized(lock) {
        val current = ensureLoadedLocked()
        current.pausedAll || mangaId in current.pausedMangaIds
    }

    fun migrateLegacyIfNeeded(
        paused: Boolean,
        entries: List<Pair<Long, Long>>,
    ): Boolean = synchronized(lock) {
        val current = ensureLoadedLocked()
        if (current.legacyMigrated) return false
        val existingIds = current.pending.mapTo(mutableSetOf()) { it.chapterId }
        val now = System.currentTimeMillis()
        val migratedPending = current.pending + entries
            .filter { (chapterId, _) -> existingIds.add(chapterId) }
            .map { (chapterId, mangaId) ->
                NovelQueuePendingItem(
                    chapterId = chapterId,
                    mangaId = mangaId,
                    enqueuedAtMs = now,
                )
            }
        val next = current.copy(
            pausedAll = current.pausedAll || paused,
            pending = migratedPending,
            legacyMigrated = true,
        )
        persistLocked(next)
        true
    }

    fun setPausedAll(paused: Boolean) = synchronized(lock) {
        val current = ensureLoadedLocked()
        if (current.pausedAll == paused) return@synchronized
        persistLocked(current.copy(pausedAll = paused))
    }

    fun setMangaPaused(mangaId: Long, paused: Boolean) = synchronized(lock) {
        val current = ensureLoadedLocked()
        val nextSet = if (paused) {
            current.pausedMangaIds + mangaId
        } else {
            current.pausedMangaIds - mangaId
        }
        if (nextSet == current.pausedMangaIds) return@synchronized
        persistLocked(current.copy(pausedMangaIds = nextSet))
    }

    fun enqueue(mangaId: Long, chapterIds: Collection<Long>) = synchronized(lock) {
        if (chapterIds.isEmpty()) return@synchronized
        val current = ensureLoadedLocked()
        val now = System.currentTimeMillis()
        val idSet = chapterIds.toSet()
        val existingPendingIds = current.pending.mapTo(mutableSetOf()) { it.chapterId }
        val added = chapterIds
            .distinct()
            .filter { it !in existingPendingIds }
            .map { chapterId ->
                NovelQueuePendingItem(
                    chapterId = chapterId,
                    mangaId = mangaId,
                    enqueuedAtMs = now,
                )
            }
        val nextPending = current.pending.map { item ->
            if (item.chapterId in idSet && item.mangaId != mangaId) {
                item.copy(mangaId = mangaId, enqueuedAtMs = now)
            } else {
                item
            }
        } + added
        val nextFailures = current.failures.filterNot { it.chapterId in idSet }
        if (nextPending == current.pending && nextFailures == current.failures) return@synchronized
        persistLocked(current.copy(pending = nextPending, failures = nextFailures))
    }

    fun markSuccess(chapterId: Long) = synchronized(lock) {
        val current = ensureLoadedLocked()
        val nextPending = current.pending.filterNot { it.chapterId == chapterId }
        val nextFailures = current.failures.filterNot { it.chapterId == chapterId }
        if (nextPending.size == current.pending.size && nextFailures.size == current.failures.size) {
            return@synchronized
        }
        persistLocked(current.copy(pending = nextPending, failures = nextFailures))
    }

    fun markFailure(
        chapterId: Long,
        mangaId: Long,
        failedStep: String,
        reason: String,
    ) = synchronized(lock) {
        val current = ensureLoadedLocked()
        val nextPending = current.pending.filterNot { it.chapterId == chapterId }
        val failure = NovelQueueFailure(
            chapterId = chapterId,
            mangaId = mangaId,
            failedStep = failedStep,
            reason = reason,
            failedAtMs = System.currentTimeMillis(),
        )
        val nextFailures = current.failures.filterNot { it.chapterId == chapterId } + failure
        persistLocked(current.copy(pending = nextPending, failures = nextFailures))
    }

    fun cancel(chapterId: Long) = synchronized(lock) {
        val current = ensureLoadedLocked()
        val nextPending = current.pending.filterNot { it.chapterId == chapterId }
        val nextFailures = current.failures.filterNot { it.chapterId == chapterId }
        if (nextPending.size == current.pending.size && nextFailures.size == current.failures.size) {
            return@synchronized
        }
        persistLocked(current.copy(pending = nextPending, failures = nextFailures))
    }

    fun cancelManga(mangaId: Long): Set<Long> = synchronized(lock) {
        val current = ensureLoadedLocked()
        val removedIds = buildSet {
            current.pending.filter { it.mangaId == mangaId }.forEach { add(it.chapterId) }
            current.failures.filter { it.mangaId == mangaId }.forEach { add(it.chapterId) }
        }
        val nextPending = current.pending.filterNot { it.mangaId == mangaId }
        val nextFailures = current.failures.filterNot { it.mangaId == mangaId }
        val nextPaused = current.pausedMangaIds - mangaId
        if (nextPending.size == current.pending.size &&
            nextFailures.size == current.failures.size &&
            nextPaused.size == current.pausedMangaIds.size
        ) {
            return@synchronized removedIds
        }
        persistLocked(
            current.copy(
                pending = nextPending,
                failures = nextFailures,
                pausedMangaIds = nextPaused,
            ),
        )
        removedIds
    }

    fun removePending(chapterId: Long) = synchronized(lock) {
        val current = ensureLoadedLocked()
        val nextPending = current.pending.filterNot { it.chapterId == chapterId }
        if (nextPending.size == current.pending.size) return@synchronized
        persistLocked(current.copy(pending = nextPending))
    }

    fun clearFailure(chapterId: Long) = synchronized(lock) {
        val current = ensureLoadedLocked()
        val nextFailures = current.failures.filterNot { it.chapterId == chapterId }
        if (nextFailures.size == current.failures.size) return@synchronized
        persistLocked(current.copy(failures = nextFailures))
    }

    fun retryFailures(chapterIds: Collection<Long>): List<NovelQueuePendingItem> = synchronized(lock) {
        if (chapterIds.isEmpty()) return@synchronized emptyList()
        val current = ensureLoadedLocked()
        val idSet = chapterIds.toSet()
        val toRetry = current.failures.filter { it.chapterId in idSet }
        if (toRetry.isEmpty()) return@synchronized emptyList()
        val now = System.currentTimeMillis()
        val existingPendingIds = current.pending.mapTo(mutableSetOf()) { it.chapterId }
        val reAdded = toRetry
            .filter { it.chapterId !in existingPendingIds }
            .map { failure ->
                NovelQueuePendingItem(
                    chapterId = failure.chapterId,
                    mangaId = failure.mangaId,
                    enqueuedAtMs = now,
                )
            }
        val nextFailures = current.failures.filterNot { it.chapterId in idSet }
        val nextPending = current.pending + reAdded
        persistLocked(current.copy(pending = nextPending, failures = nextFailures))
        reAdded
    }

    private fun writeAtomic(snapshot: NovelQueueSnapshot) {
        queueFile.parentFile?.mkdirs()
        val tmp = File(queueFile.parentFile, "${queueFile.name}.tmp")
        tmp.writeText(json.encodeToString(snapshot))
        try {
            Files.move(
                tmp.toPath(),
                queueFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: Exception) {
            Files.move(
                tmp.toPath(),
                queueFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
