package eu.kanade.translation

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
enum class PersistedTranslationState {
    PENDING,
    EXTRACTING_OCR,
    TRANSLATING,
    RENDERING,
    FINALIZING,
    WAITING_NETWORK,
    WAITING_TRANSLATOR,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

@Serializable
data class PersistedTranslationJob(
    val chapterId: Long,
    val mangaId: Long,
    val mangaTitle: String,
    val chapterName: String,
    val scanlator: String?,
    val sourceId: Long,
    val fromLangName: String,
    val toLangName: String,
    val origin: String = "USER_ACTION",
    val state: PersistedTranslationState = PersistedTranslationState.PENDING,
    val completedPages: Set<Int> = emptySet(),
    val totalPages: Int = 0,
    val progressPercent: Int? = null,
    val resumeAtMs: Long? = null,
    val completedStagePages: Int = 0,
    val errorMessage: String? = null,
    val cbzExported: Boolean = false,
    val cbzExportFailed: Boolean = false,
    val cbzExportError: String? = null,
    val telegramUploaded: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Atomic JSON-backed persistent translation queue storing granular chapter job states and per-page
 * checkpoints so restarts can resume without redoing already-finished pages.
 */
class TranslationQueueStore(private val queueFile: File) {

    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private var cachedJobs: MutableList<PersistedTranslationJob>? = null
    private val _jobsFlow = MutableStateFlow(loadAll())
    val jobsFlow: StateFlow<List<PersistedTranslationJob>> = _jobsFlow.asStateFlow()

    private fun ensureLoadedLocked(): MutableList<PersistedTranslationJob> {
        cachedJobs?.let { return it }
        val loaded = if (!queueFile.isFile) {
            mutableListOf()
        } else {
            runCatching {
                val raw = queueFile.readText()
                if (raw.isBlank()) mutableListOf() else json.decodeFromString<List<PersistedTranslationJob>>(raw).toMutableList()
            }.onFailure { err ->
                logcat.logcat(tag = "TranslationQueueStore", priority = logcat.LogPriority.ERROR) {
                    "Failed to load translation queue store: ${err.message}"
                }
            }.getOrDefault(mutableListOf())
        }
        cachedJobs = loaded
        return loaded
    }

    fun loadAll(): List<PersistedTranslationJob> = synchronized(lock) {
        ensureLoadedLocked().toList()
    }

    fun findJob(chapterId: Long): PersistedTranslationJob? = synchronized(lock) {
        ensureLoadedLocked().firstOrNull { it.chapterId == chapterId }
    }

    fun upsert(job: PersistedTranslationJob) = synchronized(lock) {
        val list = ensureLoadedLocked()
        val idx = list.indexOfFirst { it.chapterId == job.chapterId }
        val stamped = job.copy(updatedAtMs = System.currentTimeMillis())
        if (idx >= 0) list[idx] = stamped else list.add(stamped)
        writeAtomic(list)
    }

    fun updateState(
        chapterId: Long,
        state: PersistedTranslationState,
        errorMessage: String? = null,
    ) = updateProgress(
        chapterId = chapterId,
        state = state,
        errorMessage = errorMessage,
        forceFlush = true,
    )

    fun updateProgress(
        chapterId: Long,
        state: PersistedTranslationState,
        completedStagePages: Int? = null,
        totalPages: Int? = null,
        progressPercent: Int? = null,
        resumeAtMs: Long? = null,
        errorMessage: String? = null,
        forceFlush: Boolean = true,
    ) = synchronized(lock) {
        val list = ensureLoadedLocked()
        val idx = list.indexOfFirst { it.chapterId == chapterId }
        if (idx >= 0) {
            val current = list[idx]
            val resolvedTotal = totalPages?.let { maxOf(current.totalPages, it) } ?: current.totalPages
            val resolvedStagePages = completedStagePages ?: current.completedStagePages
            val resolvedPercent = progressPercent ?: current.progressPercent
            if (current.state == state &&
                current.totalPages == resolvedTotal &&
                current.completedStagePages == resolvedStagePages &&
                current.progressPercent == resolvedPercent &&
                current.resumeAtMs == resumeAtMs &&
                current.errorMessage == errorMessage
            ) {
                return@synchronized
            }
            list[idx] = current.copy(
                state = state,
                totalPages = resolvedTotal,
                completedStagePages = resolvedStagePages,
                progressPercent = resolvedPercent,
                resumeAtMs = resumeAtMs,
                errorMessage = errorMessage,
                updatedAtMs = System.currentTimeMillis(),
            )
            if (forceFlush || current.state != state || (resolvedStagePages % PAGE_CHECKPOINT_BATCH_SIZE == 0)) {
                writeAtomic(list)
            }
        }
    }

    fun updateExportStatus(
        chapterId: Long,
        cbzExported: Boolean? = null,
        cbzExportFailed: Boolean? = null,
        cbzExportError: String? = null,
        clearCbzError: Boolean = false,
        telegramUploaded: Boolean? = null,
    ) = synchronized(lock) {
        val list = ensureLoadedLocked()
        val idx = list.indexOfFirst { it.chapterId == chapterId }
        if (idx < 0) return@synchronized
        val current = list[idx]
        val nextExported = cbzExported ?: current.cbzExported
        val nextFailed = cbzExportFailed ?: current.cbzExportFailed
        val nextError = when {
            clearCbzError -> null
            cbzExportError != null -> cbzExportError
            else -> current.cbzExportError
        }
        val nextTelegram = telegramUploaded ?: current.telegramUploaded
        if (nextExported == current.cbzExported &&
            nextFailed == current.cbzExportFailed &&
            nextError == current.cbzExportError &&
            nextTelegram == current.telegramUploaded
        ) {
            return@synchronized
        }
        list[idx] = current.copy(
            cbzExported = nextExported,
            cbzExportFailed = nextFailed,
            cbzExportError = nextError,
            telegramUploaded = nextTelegram,
            updatedAtMs = System.currentTimeMillis(),
        )
        writeAtomic(list)
    }

    fun markPageCompleted(chapterId: Long, pageIndex: Int, totalPages: Int) = synchronized(lock) {
        val list = ensureLoadedLocked()
        val idx = list.indexOfFirst { it.chapterId == chapterId }
        if (idx >= 0) {
            val existing = list[idx]
            val updatedTotal = maxOf(existing.totalPages, totalPages)
            list[idx] = existing.copy(
                completedPages = existing.completedPages + pageIndex,
                totalPages = updatedTotal,
                updatedAtMs = System.currentTimeMillis(),
            )
            val shouldFlush = pageIndex == 0 ||
                (updatedTotal > 0 && pageIndex + 1 >= updatedTotal) ||
                ((pageIndex + 1) % PAGE_CHECKPOINT_BATCH_SIZE == 0)
            if (shouldFlush) {
                writeAtomic(list)
            }
        }
    }

    fun remove(chapterId: Long) = synchronized(lock) {
        val list = ensureLoadedLocked()
        if (list.removeAll { it.chapterId == chapterId }) {
            writeAtomic(list)
        }
    }

    fun clearPendingAndPaused() = synchronized(lock) {
        val list = ensureLoadedLocked()
        val keep = setOf(
            PersistedTranslationState.COMPLETED,
            PersistedTranslationState.FAILED,
            PersistedTranslationState.CANCELLED,
        )
        if (list.removeAll { it.state !in keep }) {
            writeAtomic(list)
        }
    }

    fun clearCompletedAndFailed() = synchronized(lock) {
        val list = ensureLoadedLocked()
        val finished = setOf(
            PersistedTranslationState.COMPLETED,
            PersistedTranslationState.FAILED,
            PersistedTranslationState.CANCELLED,
        )
        if (list.removeAll { it.state in finished }) {
            writeAtomic(list)
        }
    }

    private companion object {
        const val PAGE_CHECKPOINT_BATCH_SIZE = 4
    }

    fun resumableJobs(): List<PersistedTranslationJob> = loadAll().filter {
        it.state == PersistedTranslationState.PENDING ||
            it.state == PersistedTranslationState.EXTRACTING_OCR ||
            it.state == PersistedTranslationState.TRANSLATING ||
            it.state == PersistedTranslationState.RENDERING ||
            it.state == PersistedTranslationState.FINALIZING ||
            it.state == PersistedTranslationState.WAITING_NETWORK ||
            it.state == PersistedTranslationState.WAITING_TRANSLATOR ||
            it.state == PersistedTranslationState.PAUSED
    }

    private fun writeAtomic(list: List<PersistedTranslationJob>) {
        queueFile.parentFile?.mkdirs()
        val tmp = File(queueFile.parentFile, "${queueFile.name}.tmp")
        tmp.writeText(json.encodeToString(list))
        try {
            Files.move(
                tmp.toPath(),
                queueFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (e: java.nio.file.AtomicMoveNotSupportedException) {
            logcat.logcat(tag = "TranslationQueueStore", priority = logcat.LogPriority.WARN) {
                "Atomic move unsupported for queue store, falling back to REPLACE_EXISTING: ${e.message}"
            }
            Files.move(
                tmp.toPath(),
                queueFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
        _jobsFlow.value = list.toList()
    }
}
