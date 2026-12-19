package tachiyomi.source.local

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import mihon.core.archive.EpubBookParser
import mihon.core.archive.epubReader
import tachiyomi.core.common.storage.extension
import tachiyomi.core.common.storage.nameWithoutExtension
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.service.ChapterRecognition
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.image.findLocalCover
import tachiyomi.source.local.image.writeLocalCover
import java.io.IOException
import java.io.InputStream
import java.util.Locale

/** A novel source backed by manual imports and downloaded chapters. */
class LocalNovelSource(
    private val context: Context,
    private val storageManager: StorageManager,
) : INovelSource {

    override val id: Long = ID
    override val name: String = "Novels Local"
    override val lang: String = "other"
    override val supportsLatest: Boolean = true

    override fun toString() = name

    override suspend fun getPopularManga(page: Int): MangasPage = getSearchManga(page, "", FilterList())

    override suspend fun getLatestUpdates(page: Int): MangasPage = withIOContext {
        val mangas = findWorkDirectories()
            .sortedByDescending { it.directory.lastModified() }
            .map(::toSManga)
        MangasPage(mangas, false)
    }

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage = withIOContext {
        val mangas = findWorkDirectories()
            .map(::toSManga)
            .filter { query.isBlank() || it.title.contains(query, ignoreCase = true) }
            .sortedWith { first, second -> first.title.compareToCaseInsensitiveNaturalOrder(second.title) }
        MangasPage(mangas, false)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = withIOContext {
        val work = if (fetchDetails) findWorkDirectory(manga.url) else null
        val updatedManga = work?.let(::toSManga) ?: manga
        val updatedChapters = if (fetchChapters) getChapterList(updatedManga) else chapters
        SMangaUpdate(updatedManga, updatedChapters)
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = emptyList()

    override suspend fun getChapterText(mangaUrl: String, chapterUrl: String): String = withContext(Dispatchers.IO) {
        val epubIndex = chapterUrl.substringAfter(EPUB_CHAPTER_ANCHOR, "").toIntOrNull()
        val relativePath = chapterUrl.substringBefore(EPUB_CHAPTER_ANCHOR)
        val file = resolvePath(relativePath)?.takeIf { it.isFile }
            ?: throw IOException("Capítulo local não encontrado: ${chapterUrl.substringBefore(EPUB_CHAPTER_ANCHOR)}")

        if (file.extension.equals("epub", ignoreCase = true)) {
            val book = file.epubReader(context).use { EpubBookParser.parse(it, file.nameWithoutExtension) }
            if (epubIndex != null) {
                book.chapters.firstOrNull { it.spineIndex == epubIndex }?.text
                    ?: throw IOException("Capítulo EPUB não encontrado")
            } else {
                book.chapters.joinToString("\n\n") { it.text }
            }
        } else {
            file.openInputStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    /**
     * Deletes a text chapter from its backing local profile so it cannot reappear on refresh.
     */
    fun deleteChapter(mangaUrl: String, chapterUrl: String) {
        if (EPUB_CHAPTER_ANCHOR in chapterUrl) {
            throw IOException("An individual EPUB chapter cannot be deleted from the source file")
        }

        val mangaPath = mangaUrl.trimEnd('/')
        val mangaPrefix = "$mangaPath/"
        if (!chapterUrl.startsWith(mangaPrefix)) {
            throw IOException("Chapter is outside the local novel directory")
        }

        val chapterSegments = chapterUrl.removePrefix(mangaPrefix).split('/').filter { it.isNotBlank() }
        val targetPath = when (chapterSegments.size) {
            1 -> chapterUrl
            2 -> "$mangaPath/${chapterSegments.first()}"
            else -> throw IOException("Invalid local novel chapter path")
        }
        val target = resolvePath(targetPath) ?: return

        if (chapterSegments.size == 2) {
            val chapterFile = resolvePath(chapterUrl) ?: return
            if (!chapterFile.isFile || chapterFile.extension.orEmpty().lowercase(Locale.ROOT) !in TEXT_EXTENSIONS) {
                throw IOException("Local novel chapter file is invalid")
            }
            if (!target.isDirectory) throw IOException("Local novel chapter directory is invalid")
        } else if (!target.isFile || target.extension.orEmpty().lowercase(Locale.ROOT) !in TEXT_EXTENSIONS) {
            throw IOException("Local novel chapter file is invalid")
        }

        if (!deleteRecursively(target)) {
            throw IOException("Unable to delete local novel chapter")
        }
    }

    private fun deleteRecursively(file: UniFile): Boolean {
        if (file.isDirectory && file.listFiles().orEmpty().any { !deleteRecursively(it) }) return false
        return file.delete()
    }

    private suspend fun getChapterList(manga: SManga): List<SChapter> = withIOContext {
        val work = findWorkDirectory(manga.url) ?: return@withIOContext emptyList()
        findChapterFiles(work.directory, work.relativePath).sortedWith { first, second ->
            second.name.compareToCaseInsensitiveNaturalOrder(first.name)
        }.map { chapter ->
            SChapter.create().apply {
                name = chapter.name
                url = encodePath(chapter.relativePath) + (chapter.epubIndex?.let { "$EPUB_CHAPTER_ANCHOR$it" } ?: "")
                date_upload = chapter.lastModified
                chapter_number = ChapterRecognition
                    .parseChapterNumber(manga.title, name, 0.0)
                    .toFloat()
            }
        }
    }

    private fun toSManga(work: WorkDirectory): SManga = SManga.create().apply {
        title = work.directory.name.orEmpty()
        url = encodePath(work.relativePath)
        thumbnail_url = work.directory.findLocalCover()?.uri?.toString()
        initialized = true
    }

    fun updateCover(url: String, stream: InputStream): UniFile {
        val work = findWorkDirectory(url) ?: throw IOException("Novel directory not found")
        return work.directory.writeLocalCover(context, stream)
    }

    private fun findWorkDirectories(): List<WorkDirectory> {
        // Each visible folder in localnovel is a work, including folders awaiting chapters.
        val local = storageManager.getLocalNovelSourceDirectory()?.listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.isNullOrBlank() && !it.name.orEmpty().startsWith('.') }
            .map { WorkDirectory(LOCAL_PREFIX + it.name.orEmpty(), it) }
        val downloads = storageManager.getNovelDownloadsDirectory()?.let(::scanDownloads).orEmpty()
        return local + downloads
    }

    private fun scanDownloads(root: UniFile): List<WorkDirectory> {
        val rootDirectories = root.listFiles().orEmpty().filter { it.isDirectory && !it.name.orEmpty().startsWith('.') }
        val works = rootDirectories.flatMap { sourceDirectory ->
            val sourcePath = sourceDirectory.name.orEmpty()
            val children = sourceDirectory.listFiles().orEmpty()
                .filter { !it.name.orEmpty().startsWith('.') }
            val childDirectories = children.filter { it.isDirectory }
            val directChapters = findChapterFiles(sourceDirectory, sourcePath)
            val hasChapterDirectories = childDirectories.any(::isChapterDirectory)

            // A manually added work can store each chapter in its own folder directly below
            // the work directory. Recognize that shape before interpreting those chapter
            // folders as separate works.
            if (directChapters.isNotEmpty() && hasChapterDirectories) {
                return@flatMap listOf(WorkDirectory(sourcePath, sourceDirectory))
            }

            val nestedWorks = childDirectories
                .mapNotNull { workDirectory ->
                    val relativePath = "$sourcePath/${workDirectory.name.orEmpty()}"
                    if (findChapterFiles(workDirectory, relativePath).isNotEmpty()) {
                        WorkDirectory(relativePath, workDirectory)
                    } else {
                        null
                    }
                }
            when {
                nestedWorks.isNotEmpty() -> nestedWorks
                findChapterFiles(sourceDirectory, sourcePath).isNotEmpty() -> listOf(WorkDirectory(sourcePath, sourceDirectory))
                else -> emptyList()
            }
        }
        return works.distinctBy { it.relativePath }
    }

    private fun isChapterDirectory(directory: UniFile): Boolean {
        val canonicalChapterFile = sequenceOf("chapter.txt", "chapter.html", "chapter.htm")
            .mapNotNull(directory::findFile)
            .firstOrNull { it.isFile }
        if (canonicalChapterFile != null) return true

        val chapterName = directory.name.orEmpty()
        if (!CHAPTER_DIRECTORY_NAME.matches(chapterName)) return false
        return directory.listFiles().orEmpty().any { file ->
            file.isFile && file.extension.orEmpty().lowercase(Locale.ROOT) in TEXT_EXTENSIONS &&
                !file.name.orEmpty().contains("traduzido", ignoreCase = true) &&
                !file.nameWithoutExtension.orEmpty().equals("details", ignoreCase = true)
        }
    }

    private fun findWorkDirectory(encodedPath: String): WorkDirectory? {
        val directory = resolvePath(encodedPath)?.takeIf { it.isDirectory } ?: return null
        val relativePath = decodePath(encodedPath) ?: return null
        return WorkDirectory(relativePath, directory)
    }

    private fun findChapterFiles(work: UniFile, workRelativePath: String): List<ChapterFile> {
        val files = work.listFiles().orEmpty().filter { !it.name.orEmpty().startsWith('.') }
        val textChapters = mutableListOf<ChapterFile>()

        files.filter { it.isFile && it.extension.orEmpty().lowercase(Locale.ROOT) in TEXT_EXTENSIONS }.forEach { file ->
            if (file.nameWithoutExtension.orEmpty().equals("details", ignoreCase = true)) return@forEach
            textChapters += ChapterFile(
                name = file.nameWithoutExtension.orEmpty().ifBlank { file.name.orEmpty() },
                relativePath = "$workRelativePath/${file.name.orEmpty()}",
                lastModified = file.lastModified(),
            )
        }

        files.filter { it.isDirectory }.forEach { chapterDirectory ->
            val chapterFile = chapterDirectory.findFile("chapter.txt")
                ?: chapterDirectory.findFile("chapter.html")
                ?: chapterDirectory.listFiles().orEmpty().firstOrNull {
                    it.isFile && it.extension.orEmpty().lowercase(Locale.ROOT) in TEXT_EXTENSIONS &&
                        !it.name.orEmpty().contains("traduzido", ignoreCase = true)
                }
                ?: return@forEach
            textChapters += ChapterFile(
                name = chapterDirectory.name.orEmpty(),
                relativePath = "$workRelativePath/${chapterDirectory.name.orEmpty()}/${chapterFile.name.orEmpty()}",
                lastModified = chapterFile.lastModified(),
            )
        }

        // Prefer individual downloaded chapter files over an exported copy of the whole book.
        if (textChapters.isNotEmpty()) return textChapters

        return files.filter { it.isFile && it.extension.equals("epub", ignoreCase = true) }
            .flatMap { epub ->
                val epubName = epub.nameWithoutExtension.orEmpty().ifBlank { epub.name.orEmpty() }
                val epubChapters = runCatching {
                    epub.epubReader(context).use { EpubBookParser.parse(it, epubName).chapters }
                }.onFailure { error ->
                    logcat(LogPriority.WARN, error) { "Could not read local novel EPUB ${epub.name}" }
                }.getOrDefault(emptyList())
                val relativePath = "$workRelativePath/${epub.name.orEmpty()}"
                epubChapters.mapIndexed { index, chapter ->
                    ChapterFile(
                        name = chapter.title.ifBlank { "$epubName (${index + 1})" },
                        relativePath = relativePath,
                        lastModified = epub.lastModified(),
                        epubIndex = chapter.spineIndex,
                    )
                }
            }
    }

    private fun resolvePath(encodedPath: String): UniFile? {
        val local = encodedPath.startsWith(LOCAL_PREFIX)
        val root = if (local) storageManager.getLocalNovelSourceDirectory() else storageManager.getNovelDownloadsDirectory()
        var current = root ?: return null
        val segments = encodedPath.removePrefix(LOCAL_PREFIX).split('/').filter { it.isNotBlank() }.map { Uri.decode(it) }
        if (segments.isEmpty() || segments.any { it == "." || it == ".." || '/' in it }) return null
        for (segment in segments) {
            current = current.findFile(segment) ?: return null
        }
        return current
    }

    private fun decodePath(encodedPath: String): String? {
        val segments = encodedPath.split('/').filter { it.isNotBlank() }
        if (segments.isEmpty()) return null
        val decoded = segments.map { Uri.decode(it) }
        if (decoded.any { it == "." || it == ".." }) return null
        return decoded.joinToString("/")
    }

    private fun encodePath(path: String): String = path
        .split('/')
        .filter { it.isNotBlank() }
        .joinToString("/") { Uri.encode(it) }

    private data class WorkDirectory(val relativePath: String, val directory: UniFile)

    private data class ChapterFile(
        val name: String,
        val relativePath: String,
        val lastModified: Long,
        val epubIndex: Int? = null,
    )

    companion object {
        const val ID = 9876543212L
        // Hidden directories are excluded from scanning, so this cannot shadow an existing download.
        private const val LOCAL_PREFIX = ".localnovel/"
        private const val EPUB_CHAPTER_ANCHOR = "#epub_ch="
        private val TEXT_EXTENSIONS = setOf("txt", "html", "htm")
        private val CHAPTER_DIRECTORY_NAME = Regex(
            "(?i)^(?:(?:chapter|cap[ií]tulo|cap|ch)\\s*[-_. #]*\\d+(?:\\.\\d+)?(?:.*)?|\\d+(?:\\.\\d+)?)$",
        )
    }
}
