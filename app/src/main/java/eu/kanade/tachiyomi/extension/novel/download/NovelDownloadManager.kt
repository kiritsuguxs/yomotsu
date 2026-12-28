package eu.kanade.tachiyomi.extension.novel.download

import android.app.Application
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslator
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.source.Source
import tachiyomi.source.local.LocalNovelSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import logcat.LogPriority
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object NovelDownloadManager {

    private const val MAX_CONCURRENT_DOWNLOADS = 3
    private val HTML_TAG_REGEX = Regex(
        "(?i)<\\s*/?\\s*(p|div|br|span|img|a|b|strong|i|em|u|s|hr|h[1-6]|ul|ol|li|blockquote|" +
            "table|thead|tbody|tr|td|th|section|article|main|figure|figcaption|script|style|" +
            "noscript|iframe|nav|header|footer|aside|ruby|rt|rp|sup|sub|font|center|pre|code|" +
            "small|big|dl|dt|dd)\\b[^>]*>",
    )
    private val app: Application by lazy { Injekt.get() }
    private val sourceManager: SourceManager by lazy { Injekt.get() }
    private val storageManager: StorageManager by lazy { Injekt.get() }
    private val translationPreferences: TranslationPreferences by lazy { Injekt.get() }
    private val downloadProvider: DownloadProvider by lazy { Injekt.get() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lowMemoryDevice by lazy {
        val manager = app.getSystemService(android.app.ActivityManager::class.java)
        manager?.isLowRamDevice == true || Runtime.getRuntime().maxMemory() <= 192L * 1024 * 1024
    }
    private val downloadSemaphore by lazy { Semaphore(if (lowMemoryDevice) 2 else MAX_CONCURRENT_DOWNLOADS) }
    private val translationSemaphore by lazy { Semaphore(if (lowMemoryDevice) 1 else MAX_CONCURRENT_DOWNLOADS) }
    private val baseDir by lazy { File(app.filesDir, "novel_downloads").apply { mkdirs() } }
    private val queueStore by lazy {
        val store = NovelQueueStore(File(app.filesDir, "novel_queue.json"))
        val legacyPrefs = app.getSharedPreferences("novel-pending", 0)
        val legacyEntries = legacyPrefs.all.mapNotNull { (key, value) ->
            val chapterId = key.toLongOrNull() ?: return@mapNotNull null
            val mangaId = (value as? Long) ?: return@mapNotNull null
            chapterId to mangaId
        }
        val legacyPaused = legacyPrefs.getBoolean("paused", false)
        val migrated = store.migrateLegacyIfNeeded(paused = legacyPaused, entries = legacyEntries)
        if (migrated && legacyPrefs.all.isNotEmpty()) {
            legacyPrefs.edit().clear().apply()
        }
        store
    }
    val queueSnapshot: StateFlow<NovelQueueSnapshot> get() = queueStore.snapshot
    private val _pendingDownloads = MutableStateFlow<Map<Long, Long>>(emptyMap())
    val pendingDownloads: StateFlow<Map<Long, Long>> = _pendingDownloads.asStateFlow()
    private val _pausedMangaIds = MutableStateFlow<Set<Long>>(emptySet())
    val pausedMangaIds: StateFlow<Set<Long>> = _pausedMangaIds.asStateFlow()
    private val _persistedFailures = MutableStateFlow<Map<Long, NovelQueueFailure>>(emptyMap())
    val persistedFailures: StateFlow<Map<Long, NovelQueueFailure>> = _persistedFailures.asStateFlow()
    private val failures = MutableStateFlow<Map<Long, String>>(emptyMap())
    val failedDownloads = failures.asStateFlow()
    private val warnings = MutableStateFlow<Map<Long, String>>(emptyMap())
    val chapterWarnings = warnings.asStateFlow()

    private fun setWarning(id: Long, message: String?) {
        warnings.update { current ->
            if (message == null) current - id else current + (id to message)
        }
    }

    private val paused = MutableStateFlow(false)
    val downloadsPaused = paused.asStateFlow()
    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val activeJobMangaIds = ConcurrentHashMap<Long, Long>()
    private val backgroundTranslationJobs = ConcurrentHashMap<Long, Job>()
    private val fileStateLock = Any()

    private val _downloadedChapters = MutableStateFlow<Set<Long>>(emptySet())
    val downloadedChapters: StateFlow<Set<Long>> = _downloadedChapters.asStateFlow()

    private val _downloadingChapters = MutableStateFlow<Set<Long>>(emptySet())
    val downloadingChapters: StateFlow<Set<Long>> = _downloadingChapters.asStateFlow()

    private fun syncQueueFlows() {
        val snap = queueStore.load()
        paused.value = snap.pausedAll
        _pausedMangaIds.value = snap.pausedMangaIds
        _pendingDownloads.value = snap.pending.associate { it.chapterId to it.mangaId }
        val failureMap = snap.failures.associateBy { it.chapterId }
        _persistedFailures.value = failureMap
        failures.value = failureMap.mapValues { it.value.reason }
    }

    fun isWorkPaused(mangaId: Long): Boolean = paused.value || mangaId in _pausedMangaIds.value

    init {
        syncQueueFlows()
        scope.launch {
            synchronized(fileStateLock) {
                cleanupStaleTempFiles()
                refreshDownloadedCacheNow()
            }
            restorePending()
        }
    }

    private suspend fun restorePending(
        onlyMangaId: Long? = null,
        onlyChapterIds: Set<Long>? = null,
    ) {
        if (paused.value) return
        val getManga = Injekt.get<GetManga>()
        val getChapter = Injekt.get<GetChapter>()
        val pendingItems = queueStore.load().pending.filter { item ->
            (onlyMangaId == null || item.mangaId == onlyMangaId) &&
                (onlyChapterIds == null || item.chapterId in onlyChapterIds)
        }
        pendingItems.forEach { item ->
            if (paused.value) return
            val id = item.chapterId
            val mangaId = item.mangaId
            if (isWorkPaused(mangaId)) return@forEach
            try {
                val manga = getManga.await(mangaId)
                val chapter = getChapter.await(id)
                if (!queueStore.isPending(id) || isWorkPaused(mangaId) || activeJobs.containsKey(id)) return@forEach
                if (manga == null || chapter == null || chapter.mangaId != mangaId || isChapterDownloaded(mangaId, id)) {
                    queueStore.removePending(id)
                    syncQueueFlows()
                } else if (!isWorkPaused(mangaId)) {
                    // Never reinsert a pending item removed by cancelDownload during recovery.
                    scheduleDownloads(manga, listOf(chapter))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!queueStore.isPending(id)) return@forEach
                queueStore.markFailure(id, mangaId, failedStep = "restore", reason = app.getString(R.string.novel_dl_restore))
                syncQueueFlows()
            }
        }
    }

    fun setPaused(value: Boolean) {
        if (paused.value == value) return
        queueStore.setPausedAll(value)
        syncQueueFlows()
        if (value) {
            activeJobs.values.forEach { it.cancel() }
        } else {
            scope.launch {
                activeJobs.values.toList().forEach { it.join() }
                restorePending()
            }
        }
    }

    fun setMangaPaused(mangaId: Long, value: Boolean) {
        if ((mangaId in _pausedMangaIds.value) == value) return
        queueStore.setMangaPaused(mangaId, value)
        syncQueueFlows()
        if (value) {
            activeJobMangaIds.entries
                .filter { it.value == mangaId }
                .map { it.key }
                .forEach { chapterId -> activeJobs[chapterId]?.cancel() }
        } else if (!paused.value) {
            scope.launch {
                val workJobs = activeJobMangaIds.entries
                    .filter { it.value == mangaId }
                    .mapNotNull { activeJobs[it.key] }
                workJobs.forEach { it.join() }
                restorePending(onlyMangaId = mangaId)
            }
        }
    }

    fun retryFailedChapters(chapterIds: Collection<Long>) {
        if (chapterIds.isEmpty()) return
        val moved = queueStore.retryFailures(chapterIds)
        syncQueueFlows()
        if (moved.isEmpty()) return
        val movedIds = moved.mapTo(mutableSetOf()) { it.chapterId }
        scope.launch {
            restorePending(onlyChapterIds = movedIds)
        }
    }

    fun clearFailed(chapterId: Long) {
        queueStore.clearFailure(chapterId)
        syncQueueFlows()
    }

    fun cancelMangaDownloads(mangaId: Long) {
        val removed = queueStore.cancelManga(mangaId)
        val activeForManga = activeJobMangaIds.entries
            .filter { it.value == mangaId }
            .map { it.key }
            .toSet()
        val allIds = removed + activeForManga
        allIds.forEach { chapterId ->
            setWarning(chapterId, null)
            activeJobs.remove(chapterId)?.cancel()
            activeJobMangaIds.remove(chapterId)
        }
        _downloadingChapters.update { it - allIds }
        syncQueueFlows()
    }

    private fun forget(id: Long) {
        queueStore.cancel(id)
        syncQueueFlows()
        setWarning(id, null)
    }

    private fun cleanupStaleTempFiles() {
        runCatching {
            // Novel downloads use a flat manga/chapter layout. Avoid a recursive walk over
            // every downloaded file during startup.
            baseDir.listFiles()?.forEach { mangaFolder ->
                if (!mangaFolder.isDirectory) return@forEach
                mangaFolder.listFiles()
                    ?.filter { it.isFile && it.name.endsWith(".tmp") }
                    ?.forEach { it.delete() }
            }
        }.onFailure { e ->
            logcat(LogPriority.WARN, e) { "Failed to clean stale novel temp files" }
        }
    }

    private fun writeAtomic(target: File, content: String) = synchronized(fileStateLock) {
        NovelChapterFile.writeAtomic(target, content)
    }

    fun isChapterDownloading(chapterId: Long): Boolean = _downloadingChapters.value.contains(chapterId)

    private fun getMangaDir(mangaId: Long): File = File(baseDir, mangaId.toString()).apply { mkdirs() }
    private fun getChapterFile(mangaId: Long, chapterId: Long): File = File(getMangaDir(mangaId), "$chapterId.txt")

    fun getDownloadCount(mangaId: Long): Int {
        val dir = File(baseDir, mangaId.toString())
        if (!dir.exists() || !dir.isDirectory) return 0
        return dir.listFiles()?.count { it.extension == "txt" && it.length() > 0 } ?: 0
    }

    fun refreshDownloadedCache() {
        scope.launch {
            synchronized(fileStateLock) { refreshDownloadedCacheNow() }
        }
    }

    private fun refreshDownloadedCacheNow() {
        val ids = mutableSetOf<Long>()
        baseDir.listFiles()?.forEach { mangaFolder ->
            if (mangaFolder.isDirectory) {
                mangaFolder.listFiles()?.forEach { file ->
                    if (file.extension == "txt" && file.length() > 0) {
                        file.nameWithoutExtension.toLongOrNull()?.let { ids.add(it) }
                    }
                }
            }
        }
        _downloadedChapters.value = ids
    }

    fun isChapterDownloaded(mangaId: Long, chapterId: Long): Boolean {
        val file = getChapterFile(mangaId, chapterId)
        return file.exists() && file.length() > 0
    }

    fun getDownloadedChapterText(mangaId: Long, chapterId: Long): String? {
        val file = getChapterFile(mangaId, chapterId)
        return if (file.exists() && file.length() > 0) file.readText() else null
    }

    /**
     * Strips scripts, styles, ads, and HTML tags from raw novel plugin output,
     * returning clean paragraphs ready for reading, translation, or EPUB export.
     */
    fun cleanHtmlToPlainText(raw: String): String {
        if (raw.isBlank()) return ""
        val withBreaks = if (HTML_TAG_REGEX.containsMatchIn(raw)) {
            val stripped = runCatching {
                val doc = Jsoup.parse(raw)
                doc.outputSettings().prettyPrint(false)
                doc.select(
                    "script, style, noscript, iframe, nav, header, footer, svg, canvas, " +
                        "form, button, input, select, textarea, aside, .ads, .ad, .advertisement, " +
                        "[style*='display:none'], [style*='display: none'], [hidden]",
                ).remove()
                doc.select("img").remove()
                doc.body().html()
            }.getOrDefault(raw)

            stripped
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("(?i)</(p|div|h[1-6]|li|blockquote|tr|section|article|pre|figure|figcaption)>"), "\n\n")
                .replace(Regex("(?i)<hr\\s*/?>"), "\n\n* * *\n\n")
                .replace(Regex("(?i)<(p|div)[^>]*>"), "")
                .replace(Regex("<[^>]+>"), "")
        } else {
            raw
        }

        val unescaped = runCatching {
            Parser.unescapeEntities(withBreaks, false)
        }.getOrElse {
            withBreaks
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }

        return unescaped
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ')
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[[IMG:") }
            .joinToString("\n\n")
            .trim()
    }

    fun getNovelDir(source: Source, mangaTitle: String): UniFile? {
        val novelsRoot = storageManager.getNovelDownloadsDirectory() ?: return null
        val sourceDirName = downloadProvider.getSourceDirName(source)
        val sourceDir = novelsRoot.createDirectory(sourceDirName) ?: return null
        val mangaDirName = downloadProvider.getMangaDirName(mangaTitle)
        return sourceDir.createDirectory(mangaDirName)
    }

    private fun saveToYomotsuFolder(
        source: Source,
        manga: Manga,
        chapter: Chapter,
        cleanText: String,
        translatedText: String? = null,
    ): Boolean {
        return runCatching {
            val mangaDir = getNovelDir(source, manga.title)
                ?: error("Pasta de novels do Yomotsu indisponível")
            val chapterDirName = downloadProvider.getChapterDirName(
                chapter.name,
                chapter.scanlator,
                chapter.url,
            )
            val chapterDir = mangaDir.findFile(chapterDirName)
                ?: mangaDir.createDirectory(chapterDirName)
                ?: error("Não foi possível criar a pasta do capítulo")

            val finalContent = "\uFEFF" + (translatedText?.takeIf { it.isNotBlank() } ?: cleanText)
            val txtFile = chapterDir.findFile("chapter.txt") ?: chapterDir.createFile("chapter.txt")
                ?: error("Não foi possível criar o arquivo do capítulo")
            val output = txtFile.openOutputStream()
                ?: error("Não foi possível gravar na pasta de novels do Yomotsu")
            output.use { out ->
                out.write(finalContent.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            check(txtFile.exists() && txtFile.length() > 0L) { "O arquivo salvo ficou vazio" }
            // Keep legacy copies until the replacement has been written and verified.
            runCatching { chapterDir.findFile("chapter.html")?.delete() }
            runCatching { chapterDir.findFile("chapter_traduzido.txt")?.delete() }

            true
        }.onFailure { e ->
            logcat(LogPriority.WARN, e) { "Failed to mirror novel chapter into Yomotsu novels folder" }
        }.getOrDefault(false)
    }

    private fun translateNovelInBackground(
        manga: Manga,
        chapter: Chapter,
        source: Source,
        file: File,
        cleanText: String,
    ) {
        val translationJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val translatedText = translationSemaphore.withPermit {
                    NovelTranslator.translate(
                        chapterId = chapter.id,
                        text = cleanText,
                        seriesTitle = manga.title,
                        workKey = eu.kanade.translation.translator.ComicTranslationContext.workKeyFor(manga.source, manga.id),
                    )
                }
                currentCoroutineContext().ensureActive()
                if (translatedText.isNotBlank()) {
                    synchronized(fileStateLock) {
                        if (isChapterDownloaded(manga.id, chapter.id)) {
                            val saved = saveToYomotsuFolder(
                                source = source,
                                manga = manga,
                                chapter = chapter,
                                cleanText = cleanText,
                                translatedText = translatedText,
                            )
                            setWarning(chapter.id, if (saved) null else app.getString(R.string.novel_dl_mirror))
                        }
                    }
                    uploadNovelChapterInBackground(manga, chapter, file, translatedText)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                setWarning(chapter.id, app.getString(R.string.novel_dl_translation))
                logcat(LogPriority.WARN, e) { "Novel chapter is downloaded, but background translation failed" }
            }
        }
        translationJob.invokeOnCompletion { backgroundTranslationJobs.remove(chapter.id, translationJob) }
        backgroundTranslationJobs.put(chapter.id, translationJob)?.cancel()
        translationJob.start()
    }

    private fun uploadNovelChapterInBackground(
        manga: Manga,
        chapter: Chapter,
        file: File,
        translatedText: String? = null,
    ) {
        scope.launch {
            runCatching {
                Injekt.get<eu.kanade.tachiyomi.data.telegram.TelegramCloudManager>()
                    .uploadNovelChapter(manga, chapter, file, translatedText)
            }.onFailure { error ->
                logcat(LogPriority.WARN, error) { "Novel chapter is saved locally, but Telegram upload failed" }
            }
        }
    }

    suspend fun downloadChapter(manga: Manga, chapter: Chapter): Boolean = withContext(Dispatchers.IO) {
        val owner = currentCoroutineContext()[Job]
        val registeredOwner = owner != null && activeJobs.putIfAbsent(chapter.id, owner) == null
        activeJobMangaIds.putIfAbsent(chapter.id, manga.id)
        _downloadingChapters.update { it + chapter.id }
        try {
            val source = sourceManager.get(manga.source) as? INovelSource
                ?: throw Exception("Fonte não fornece conteúdo de novel")

            val file = getChapterFile(manga.id, chapter.id)

            val rawContent = withTimeoutOrNull(90_000L) {
                source.getChapterText(manga.url, chapter.url)
            } ?: throw java.net.SocketTimeoutException()
            currentCoroutineContext().ensureActive()
            check(rawContent.isNotBlank()) { app.getString(R.string.novel_dl_blank) }
            val cleanText = cleanHtmlToPlainText(rawContent)
            check(cleanText.isNotBlank()) { app.getString(R.string.novel_dl_unreadable) }
            writeAtomic(file, rawContent)

            val translatedText = runCatching {
                NovelTranslator.getCached(
                    chapterId = chapter.id,
                    seriesTitle = manga.title,
                    originalText = cleanText,
                    workKey = eu.kanade.translation.translator.ComicTranslationContext.workKeyFor(manga.source, manga.id),
                )
            }.getOrNull()

            // Save the chapter locally before translation so network latency cannot block the
            // novel folder copy or keep its download indicator spinning.
            val mirroredToYomotsu = saveToYomotsuFolder(
                source = source,
                manga = manga,
                chapter = chapter,
                cleanText = cleanText,
                translatedText = translatedText,
            )
            setWarning(chapter.id, if (mirroredToYomotsu) null else app.getString(R.string.novel_dl_internal))
            if (!mirroredToYomotsu) {
                logcat(LogPriority.WARN) { "Novel chapter downloaded to app storage but not mirrored to the Yomotsu novels folder" }
            }

            // Mark the chapter as downloaded as soon as its local copy is ready. Telegram upload
            // is a separate operation and must not keep the reader's download indicator spinning.
            synchronized(fileStateLock) {
                check(file.exists() && file.length() > 0L) { app.getString(R.string.novel_dl_unsaved) }
                _downloadedChapters.update { it + chapter.id }
            }

            val autoTranslate = runCatching {
                translationPreferences.autoTranslateNovels().get()
            }.getOrDefault(false)
            if (autoTranslate && translatedText.isNullOrBlank()) {
                translateNovelInBackground(
                    manga = manga,
                    chapter = chapter,
                    source = source,
                    file = file,
                    cleanText = cleanText,
                )
            } else {
                uploadNovelChapterInBackground(manga, chapter, file, translatedText)
            }

            queueStore.markSuccess(chapter.id)
            syncQueueFlows()
            scope.launch {
                runCatching {
                    uy.kohesive.injekt.Injekt.get<eu.kanade.tachiyomi.data.profile.ProfilePreferences>()
                        .recordDownloadAward(
                            eu.kanade.tachiyomi.data.profile.ProfilePreferences.MEDIA_NOVEL,
                            "${manga.id}:${chapter.id}",
                        )
                    eu.kanade.tachiyomi.data.profile.ProfileChecker.checkAchievements(app)
                }
            }
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = when (e) {
                is java.net.SocketTimeoutException -> app.getString(R.string.novel_dl_timeout)
                is java.io.IOException -> app.getString(R.string.novel_dl_io)
                is IllegalStateException -> e.message?.take(100) ?: app.getString(R.string.novel_dl_unavailable)
                else -> app.getString(R.string.novel_dl_extension, e.javaClass.simpleName)
            }
            queueStore.markFailure(
                chapterId = chapter.id,
                mangaId = manga.id,
                failedStep = "download",
                reason = reason,
            )
            syncQueueFlows()
            logcat(LogPriority.ERROR, e) { "Failed to download novel chapter ${chapter.name}" }
            false
        } finally {
            if (registeredOwner && owner != null && activeJobs.remove(chapter.id, owner)) {
                activeJobMangaIds.remove(chapter.id)
                _downloadingChapters.update { it - chapter.id }
            }
        }
    }

    fun downloadChapters(manga: Manga, chapters: List<Chapter>) {
        queueStore.enqueue(manga.id, chapters.map { it.id })
        syncQueueFlows()
        scheduleDownloads(manga, chapters)
    }

    private fun scheduleDownloads(manga: Manga, chapters: List<Chapter>) {
        if (isWorkPaused(manga.id)) return
        chapters.forEach { chapter ->
            val id = chapter.id
            val job = scope.launch(start = CoroutineStart.LAZY) {
                downloadSemaphore.withPermit {
                    currentCoroutineContext().ensureActive()
                    if (isWorkPaused(manga.id) || !queueStore.isPending(id)) return@withPermit
                    val success = downloadChapter(manga, chapter)
                    currentCoroutineContext().ensureActive()
                    if (success) {
                        queueStore.markSuccess(id)
                        syncQueueFlows()
                    }
                }
            }
            if (activeJobs.putIfAbsent(id, job) != null) {
                job.cancel()
                return@forEach
            }
            activeJobMangaIds[id] = manga.id
            queueStore.clearFailure(id)
            syncQueueFlows()
            _downloadingChapters.update { it + id }
            job.invokeOnCompletion {
                if (activeJobs.remove(id, job)) {
                    activeJobMangaIds.remove(id)
                    _downloadingChapters.update { it - id }
                }
            }
            job.start()
        }
    }

    fun cancelDownload(chapterId: Long) {
        forget(chapterId)
        activeJobMangaIds.remove(chapterId)
        activeJobs.remove(chapterId)?.cancel()
        _downloadingChapters.update { it - chapterId }
    }

    suspend fun deleteChapter(mangaId: Long, chapterId: Long) = withContext(Dispatchers.IO) {
        forget(chapterId)
        activeJobs.remove(chapterId)?.let {
            it.cancel()
            it.join()
        }
        backgroundTranslationJobs.remove(chapterId)?.let {
            it.cancel()
            it.join()
        }
        removeLocalChapter(mangaId, chapterId)
        NovelTranslator.clearCached(chapterId)
        _downloadingChapters.update { it - chapterId }
    }

    /** Auto-cleanup after reading must never delete LocalNovelSource originals or crash reader scroll. */
    suspend fun deleteAutoReadChapter(manga: Manga, chapter: Chapter): Boolean {
        if (manga.source == LocalNovelSource.ID) return false
        if (!isChapterDownloaded(manga.id, chapter.id)) return false
        return runCatching {
            deleteChapter(manga.id, chapter.id)
            true
        }.onFailure { error ->
            logcat(LogPriority.WARN, error) {
                "Skipping failed auto-delete for novel chapter ${chapter.id}"
            }
        }.getOrDefault(false)
    }

    /** Keep translation cache available for export after a confirmed cloud upload. */
    suspend fun removeLocalChapter(mangaId: Long, chapterId: Long) = withContext(Dispatchers.IO) {
        val manga = Injekt.get<GetManga>().await(mangaId)
        val chapter = Injekt.get<GetChapter>().await(chapterId)
        synchronized(fileStateLock) {
            if (manga != null && chapter != null) {
                if (manga.source == LocalNovelSource.ID) {
                    val localSource = sourceManager.get(manga.source) as? LocalNovelSource
                        ?: throw IllegalStateException("Local novel source is unavailable")
                    localSource.deleteChapter(manga.url, chapter.url)
                } else {
                    findNovelDir(manga)?.findFile(
                        downloadProvider.getChapterDirName(chapter.name, chapter.scanlator, chapter.url),
                    )?.let { check(it.delete()) { "Unable to delete mirrored novel chapter" } }
                }
            }
            val file = File(baseDir, "$mangaId/$chapterId.txt")
            check(!file.exists() || file.delete()) { "Unable to delete novel chapter" }
            _downloadedChapters.update { it - chapterId }
        }
    }

    private fun findNovelDir(manga: Manga): UniFile? {
        if (manga.source == LocalNovelSource.ID) return null
        val source = sourceManager.getOrStub(manga.source)
        return storageManager.getNovelDownloadsDirectory()
            ?.findFile(downloadProvider.getSourceDirName(source))
            ?.findFile(downloadProvider.getMangaDirName(manga.title))
    }

    suspend fun deleteManga(mangaId: Long) = withContext(Dispatchers.IO) {
        val manga = Injekt.get<GetManga>().await(mangaId)
        val databaseIds = Injekt.get<tachiyomi.domain.chapter.interactor.GetChaptersByMangaId>()
            .await(mangaId).map { it.id }.toSet()
        val dir = File(baseDir, mangaId.toString())
        val fileIds = synchronized(fileStateLock) {
            dir.listFiles()?.mapNotNull { it.nameWithoutExtension.toLongOrNull() }?.toSet().orEmpty()
        }
        val chapterIds = databaseIds + fileIds
        chapterIds.forEach { id ->
            forget(id)
            activeJobs.remove(id)?.let {
                it.cancel()
                it.join()
            }
            backgroundTranslationJobs.remove(id)?.let {
                it.cancel()
                it.join()
            }
        }
        manga?.let { findNovelDir(it) }?.let {
            check(it.delete()) { "Unable to delete mirrored novel downloads" }
        }
        synchronized(fileStateLock) {
            check(!dir.exists() || dir.deleteRecursively()) { "Unable to delete novel downloads" }
            chapterIds.forEach { NovelTranslator.clearCached(it) }
            _downloadingChapters.update { it - chapterIds }
            _downloadedChapters.update { it - chapterIds }
        }
    }
}
