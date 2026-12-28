package eu.kanade.tachiyomi.extension.novel.epub

import tachiyomi.core.common.i18n.stringResource

import android.content.Context
import android.content.Intent
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.extension.novel.download.NovelDownloadManager
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslator
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class NovelEpubExportOptions(
    val preferTranslated: Boolean,
    val allowPartialExport: Boolean = true,
)

data class NovelEpubReadiness(
    val totalChapters: Int,
    val readyChapters: Int,
    val missingChapters: Int,
    val missingSampleNames: List<String>,
    val staleCacheOnlyCount: Int,
    val languageTag: String,
)

data class NovelEpubExportResult(
    val file: File,
    val savedToFolder: Boolean,
    val folderSaveError: String? = null,
    val includedChapters: Int = 0,
    val missingChapters: Int = 0,
    val languageTag: String = "und",
)

internal interface EpubFileHandle {
    fun length(): Long
    fun openInputStream(): InputStream?
    fun openOutputStream(): OutputStream?
    fun renameTo(newName: String): Boolean
    fun delete(): Boolean
}

internal interface EpubDirAdapter {
    fun findFile(name: String): EpubFileHandle?
    fun createFile(name: String): EpubFileHandle?
}

object NovelEpubExporter {

    private val translationPreferences: TranslationPreferences by lazy { Injekt.get() }
    private val downloadProvider: DownloadProvider by lazy { Injekt.get() }
    private val sourceManager: SourceManager by lazy { Injekt.get() }

    private const val EXPORT_CACHE_TTL_MS = 24 * 60 * 60 * 1000L

    internal fun resolveEpubLanguageTag(
        preferTranslated: Boolean,
        targetLanguageCode: String,
        sourceLang: String?,
    ): String {
        val raw = if (preferTranslated) targetLanguageCode else sourceLang.orEmpty()
        val normalized = raw.trim().lowercase().replace('_', '-')
        if (normalized.isEmpty() || normalized == "all" || normalized == "multi" || normalized == "other") {
            return if (preferTranslated) "pt" else "und"
        }
        return when {
            normalized == "pt-br" -> "pt-BR"
            normalized == "pt-pt" -> "pt-PT"
            normalized.startsWith("pt") || normalized == "portuguese" -> "pt"
            normalized.startsWith("en") || normalized == "english" -> "en"
            normalized.startsWith("es") || normalized == "spanish" -> "es"
            normalized.startsWith("ja") || normalized == "jp" || normalized == "japanese" -> "ja"
            normalized.startsWith("ko") || normalized == "kr" || normalized == "korean" -> "ko"
            normalized.startsWith("zh") || normalized == "chinese" -> "zh"
            normalized.startsWith("fr") || normalized == "french" -> "fr"
            normalized.startsWith("de") || normalized == "german" -> "de"
            normalized.startsWith("it") || normalized == "italian" -> "it"
            normalized.startsWith("ru") || normalized == "russian" -> "ru"
            normalized.startsWith("id") || normalized == "indonesian" -> "id"
            normalized.startsWith("vi") || normalized == "vietnamese" -> "vi"
            normalized.startsWith("th") || normalized == "thai" -> "th"
            else -> normalized.substringBefore('-')
        }
    }

    suspend fun inspectReadiness(
        manga: Manga,
        chapters: List<Chapter>,
        preferTranslated: Boolean,
        fallbackChaptersContent: Map<Long, String> = emptyMap(),
    ): NovelEpubReadiness = withContext(Dispatchers.IO) {
        val sortedChapters = chapters.sortedBy {
            if (it.chapterNumber >= 0) it.chapterNumber else it.sourceOrder.toDouble()
        }
        val workKey = eu.kanade.translation.translator.ComicTranslationContext.workKeyFor(manga.source, manga.id)
        val sourceLang = runCatching { sourceManager.get(manga.source)?.lang }.getOrNull()
        val langTag = resolveEpubLanguageTag(
            preferTranslated = preferTranslated,
            targetLanguageCode = NovelTranslator.currentTargetLanguageCode(),
            sourceLang = sourceLang,
        )
        var readyCount = 0
        var staleCacheOnly = 0
        val missingNames = mutableListOf<String>()
        sortedChapters.forEach { chapter ->
            val rawDownloaded = NovelDownloadManager.getDownloadedChapterText(chapter.mangaId, chapter.id)
                ?: fallbackChaptersContent[chapter.id]
            val cleanPlain = rawDownloaded?.let(NovelDownloadManager::cleanHtmlToPlainText).orEmpty()
            if (cleanPlain.isNotBlank()) {
                readyCount++
            } else {
                missingNames += chapter.name.ifBlank { "#${chapter.id}" }
                if (preferTranslated) {
                    val hasUnverifiedCache = runCatching {
                        NovelTranslator.getCached(
                            chapterId = chapter.id,
                            seriesTitle = manga.title,
                            workKey = workKey,
                        )
                    }.getOrNull().isNullOrBlank().not()
                    if (hasUnverifiedCache) staleCacheOnly++
                }
            }
        }
        NovelEpubReadiness(
            totalChapters = sortedChapters.size,
            readyChapters = readyCount,
            missingChapters = sortedChapters.size - readyCount,
            missingSampleNames = missingNames.take(3),
            staleCacheOnlyCount = staleCacheOnly,
            languageTag = langTag,
        )
    }

    private fun cleanupExportCache(exportDir: File) {
        val cutoff = System.currentTimeMillis() - EXPORT_CACHE_TTL_MS
        runCatching {
            exportDir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) file.delete()
            }
        }
    }

    private suspend fun warnMissing(context: Context, requested: List<Chapter>, available: List<Pair<Chapter,List<String>>>) {
        if (available.size >= requested.size) return
        val included = available.mapTo(hashSetOf()) { it.first.id }
        val missing = requested.filterNot { it.id in included }
        withContext(Dispatchers.Main) {
            val names = missing.take(3).joinToString { it.name }
            context.toast(context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_partial_toast, missing.size, names))
        }
    }

    private suspend fun collectAvailableChapters(
        manga: Manga,
        chapters: List<Chapter>,
        preferTranslated: Boolean,
        fallbackChaptersContent: Map<Long, String>,
    ): List<Pair<Chapter, List<String>>> {
        val sortedChapters = chapters.sortedBy {
            if (it.chapterNumber >= 0) it.chapterNumber else it.sourceOrder.toDouble()
        }
        val workKey = eu.kanade.translation.translator.ComicTranslationContext.workKeyFor(manga.source, manga.id)

        val availableChapters = mutableListOf<Pair<Chapter, List<String>>>()
        for (chapter in sortedChapters) {
            // Always resolve the downloaded/in-memory original FIRST so cached translations
            // are verified against the current source text instead of mixing stale cache entries.
            val rawDownloaded = NovelDownloadManager.getDownloadedChapterText(chapter.mangaId, chapter.id)
                ?: fallbackChaptersContent[chapter.id]

            if (rawDownloaded.isNullOrBlank()) continue

            val cleanPlain = NovelDownloadManager.cleanHtmlToPlainText(rawDownloaded)
            if (cleanPlain.isBlank()) continue

            val finalText = if (preferTranslated) {
                NovelTranslator.getCached(
                    chapterId = chapter.id,
                    seriesTitle = manga.title,
                    originalText = cleanPlain,
                    workKey = workKey,
                    requireSourceMatch = true,
                ) ?: NovelTranslator.translate(
                    chapterId = chapter.id,
                    text = cleanPlain,
                    seriesTitle = manga.title,
                    workKey = workKey,
                )
            } else {
                cleanPlain
            }

            val paragraphs = cleanTextToParagraphs(finalText)
            if (paragraphs.isNotEmpty()) {
                availableChapters.add(chapter to paragraphs)
            }
        }
        return availableChapters
    }

    /**
     * Generates a standard EPUB file from all downloaded (and/or reader-loaded) chapters of a Light Novel,
     * and saves the validated `.epub` atomically into the Yomotsu downloads folder.
     */
    suspend fun exportNovelToEpub(
        context: Context,
        manga: Manga,
        chapters: List<Chapter>,
        preferTranslated: Boolean = translationPreferences.autoTranslateNovels().get(),
        fallbackChaptersContent: Map<Long, String> = emptyMap(),
    ): Result<NovelEpubExportResult> = withContext(Dispatchers.IO) {
        runCatching {
            val availableChapters = collectAvailableChapters(
                manga = manga,
                chapters = chapters,
                preferTranslated = preferTranslated,
                fallbackChaptersContent = fallbackChaptersContent,
            )

            if (availableChapters.isEmpty()) {
                throw IllegalStateException(context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_no_chapters))
            }

            val sourceLang = runCatching { sourceManager.get(manga.source)?.lang }.getOrNull()
            val languageTag = resolveEpubLanguageTag(
                preferTranslated = preferTranslated,
                targetLanguageCode = NovelTranslator.currentTargetLanguageCode(),
                sourceLang = sourceLang,
            )

            warnMissing(context, chapters, availableChapters)
            val safeTitle = manga.title
                .replace(Regex("[^a-zA-Z0-9À-ÿ _.-]"), "")
                .trim()
                .ifBlank { "novel_${manga.id}" }

            val exportDir = File(context.cacheDir, "epub_exports").apply { mkdirs() }
            cleanupExportCache(exportDir)
            val epubFile = File(exportDir, "$safeTitle.epub")
            if (epubFile.exists()) epubFile.delete()

            val bookUuid = UUID.nameUUIDFromBytes("yomotsu-novel-${manga.id}".toByteArray()).toString()
            val bookTitle = escapeXml(manga.title.ifBlank { "Novel" })
            val bookAuthor = escapeXml(manga.author ?: "Desconhecido")
            val bookDesc = escapeXml(manga.description ?: "")

            ZipOutputStream(FileOutputStream(epubFile)).use { zos ->
                // 1. mimetype (must be first, uncompressed, and without extra fields per EPUB spec)
                val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
                val mimeEntry = ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimeBytes.size.toLong()
                    compressedSize = mimeBytes.size.toLong()
                    crc = CRC32().apply { update(mimeBytes) }.value
                    extra = null
                }
                zos.putNextEntry(mimeEntry)
                zos.write(mimeBytes)
                zos.closeEntry()

                // 2. META-INF/container.xml
                writeTextEntry(
                    zos,
                    "META-INF/container.xml",
                    """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>""",
                )

                // 3. OEBPS/style.css
                writeTextEntry(
                    zos,
                    "OEBPS/style.css",
                    """body {
  font-family: serif;
  line-height: 1.65;
  margin: 5%;
  text-align: justify;
}
h1, h2 {
  text-align: center;
  margin-bottom: 1.5em;
  line-height: 1.3;
}
p {
  text-indent: 1.5em;
  margin-top: 0.4em;
  margin-bottom: 0.4em;
}""",
                )

                // 4. Write each chapter XHTML
                availableChapters.forEachIndexed { index, (chapter, paragraphs) ->
                    val chapterFileName = "chapter_${index + 1}.xhtml"
                    val chapterTitle = escapeXml(chapter.name.ifBlank { context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_chapter_fallback, index + 1) })
                    val bodyHtml = paragraphs.joinToString("\n") { line ->
                        "  <p>${escapeXml(line)}</p>"
                    }

                    val xhtml = """<?xml version="1.0" encoding="utf-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="$languageTag">
<head>
  <meta http-equiv="Content-Type" content="application/xhtml+xml; charset=utf-8" />
  <title>$chapterTitle</title>
  <link rel="stylesheet" type="text/css" href="style.css" />
</head>
<body>
  <h2>$chapterTitle</h2>
$bodyHtml
</body>
</html>"""
                    writeTextEntry(zos, "OEBPS/$chapterFileName", xhtml)
                }

                // 5. OEBPS/toc.ncx
                val navPoints = availableChapters.mapIndexed { index, (chapter, _) ->
                    val num = index + 1
                    val title = escapeXml(chapter.name.ifBlank { context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_chapter_fallback, num) })
                    """    <navPoint id="navPoint-$num" playOrder="$num">
      <navLabel><text>$title</text></navLabel>
      <content src="chapter_$num.xhtml"/>
    </navPoint>"""
                }.joinToString("\n")

                val tocNcx = """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head>
    <meta name="dtb:uid" content="urn:uuid:$bookUuid"/>
    <meta name="dtb:depth" content="1"/>
    <meta name="dtb:totalPageCount" content="0"/>
    <meta name="dtb:maxPageNumber" content="0"/>
  </head>
  <docTitle><text>$bookTitle</text></docTitle>
  <navMap>
$navPoints
  </navMap>
</ncx>"""
                writeTextEntry(zos, "OEBPS/toc.ncx", tocNcx)

                // 6. OEBPS/content.opf
                val manifestItems = availableChapters.indices.joinToString("\n") { index ->
                    val num = index + 1
                    """    <item id="chap$num" href="chapter_$num.xhtml" media-type="application/xhtml+xml"/>"""
                }
                val spineItems = availableChapters.indices.joinToString("\n") { index ->
                    val num = index + 1
                    """    <itemref idref="chap$num"/>"""
                }

                val contentOpf = """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" unique-identifier="BookId" version="2.0">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf">
    <dc:title>$bookTitle</dc:title>
    <dc:creator opf:role="aut">$bookAuthor</dc:creator>
    <dc:language>$languageTag</dc:language>
    <dc:description>$bookDesc</dc:description>
    <dc:identifier id="BookId" opf:scheme="UUID">urn:uuid:$bookUuid</dc:identifier>
  </metadata>
  <manifest>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
    <item id="style" href="style.css" media-type="text/css"/>
$manifestItems
  </manifest>
  <spine toc="ncx">
$spineItems
  </spine>
</package>"""
                writeTextEntry(zos, "OEBPS/content.opf", contentOpf)
            }

            if (!epubFile.inputStream().use { validateEpubZip(it, availableChapters.size) }) {
                throw IOException(context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_invalid_output))
            }

            // Save only the validated .epub atomically; keep independent .html/.txt files untouched.
            val folderSaveResult = runCatching {
                val source = sourceManager.get(manga.source)
                    ?: throw IOException(context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_source_unavailable))
                val mangaDir = NovelDownloadManager.getNovelDir(source, manga.title)
                    ?: throw IOException(context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_folder_unavailable))
                saveValidatedEpubAtomically(
                    dir = uniFileDirAdapter(context, mangaDir),
                    targetName = "$safeTitle.epub",
                    stagedEpub = epubFile,
                    expectedChapters = availableChapters.size,
                ).getOrThrow()
            }.onFailure { error ->
                logcat(LogPriority.WARN, error) {
                    "EPUB generated in cache but could not be saved to the Yomotsu Novels folder"
                }
            }

            NovelEpubExportResult(
                file = epubFile,
                savedToFolder = folderSaveResult.isSuccess,
                folderSaveError = folderSaveResult.exceptionOrNull()?.message,
                includedChapters = availableChapters.size,
                missingChapters = (chapters.size - availableChapters.size).coerceAtLeast(0),
                languageTag = languageTag,
            )
        }
    }

    internal fun validateEpubZip(inputStream: InputStream?, expectedChapters: Int): Boolean {
        if (inputStream == null || expectedChapters <= 0) return false
        return runCatching {
            val foundEntries = HashSet<String>()
            val buffer = ByteArray(8192)
            ZipInputStream(inputStream.buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) {
                        foundEntries.add(entry.name)
                        while (zis.read(buffer) >= 0) {
                            // Drain entry to verify ZIP integrity
                        }
                    }
                    zis.closeEntry()
                }
            }
            val required = mutableSetOf(
                "mimetype",
                "META-INF/container.xml",
                "OEBPS/content.opf",
                "OEBPS/toc.ncx",
            )
            for (index in 1..expectedChapters) {
                required.add("OEBPS/chapter_$index.xhtml")
            }
            foundEntries.containsAll(required)
        }.getOrDefault(false)
    }

    internal fun saveValidatedEpubAtomically(
        dir: EpubDirAdapter,
        targetName: String,
        stagedEpub: File,
        expectedChapters: Int,
    ): Result<Unit> = runCatching {
        val expectedLength = stagedEpub.length()
        if (expectedLength <= 0L || !stagedEpub.inputStream().use { validateEpubZip(it, expectedChapters) }) {
            throw IOException("Staged EPUB failed validation")
        }

        val suffix = System.nanoTime().toString()
        val tempName = "$targetName.$suffix.tmp"
        val backupName = "$targetName.$suffix.bak"
        val tempFile = dir.createFile(tempName)
            ?: throw IOException("Could not create temporary EPUB file")

        var backupFile: EpubFileHandle? = null
        var backupCreated = false
        var newTargetCreated = false
        var tempRenamed = false
        try {
            copyFileToHandle(stagedEpub, tempFile)
            if (tempFile.length() != expectedLength || !validateEpubZip(tempFile.openInputStream(), expectedChapters)) {
                throw IOException("Temporary EPUB copy was incomplete or invalid")
            }

            val existing = dir.findFile(targetName)
            if (existing != null) {
                if (!existing.renameTo(backupName)) {
                    throw IOException("Could not preserve previous EPUB")
                }
                backupCreated = true
                backupFile = dir.findFile(backupName)
                    ?: throw IOException("Previous EPUB backup could not be found")
            }

            tempRenamed = tempFile.renameTo(targetName)
            val savedFile = if (tempRenamed) {
                newTargetCreated = true
                dir.findFile(targetName) ?: throw IOException("Saved EPUB could not be found")
            } else {
                val created = dir.createFile(targetName)
                    ?: throw IOException("Could not create final EPUB")
                newTargetCreated = true
                copyFileToHandle(stagedEpub, created)
                created
            }

            if (savedFile.length() != expectedLength || !validateEpubZip(savedFile.openInputStream(), expectedChapters)) {
                throw IOException("Saved EPUB failed validation")
            }

            backupFile?.delete()
        } catch (error: Exception) {
            if (newTargetCreated) dir.findFile(targetName)?.delete()
            if (backupCreated) {
                val backup = backupFile ?: dir.findFile(backupName)
                if (backup?.renameTo(targetName) != true) {
                    logcat(LogPriority.ERROR, error) { "Could not restore previous EPUB $targetName" }
                }
            }
            throw error
        } finally {
            if (!tempRenamed) tempFile.delete()
        }
    }

    private fun copyFileToHandle(source: File, target: EpubFileHandle) {
        val output = target.openOutputStream()
            ?: throw IOException("Could not open EPUB output stream")
        output.buffered().use { out ->
            source.inputStream().buffered().use { input -> input.copyTo(out) }
            out.flush()
        }
    }

    private fun uniFileDirAdapter(context: Context, dir: UniFile): EpubDirAdapter {
        fun wrap(file: UniFile): EpubFileHandle = object : EpubFileHandle {
            override fun length(): Long = file.length()
            override fun openInputStream(): InputStream? = runCatching {
                context.contentResolver.openInputStream(file.uri)
            }.getOrNull() ?: runCatching { file.openInputStream() }.getOrNull()

            override fun openOutputStream(): OutputStream? = runCatching {
                context.contentResolver.openOutputStream(file.uri, "wt")
            }.getOrNull() ?: runCatching { file.openOutputStream() }.getOrNull()

            override fun renameTo(newName: String): Boolean = file.renameTo(newName)
            override fun delete(): Boolean = file.delete()
        }

        return object : EpubDirAdapter {
            override fun findFile(name: String): EpubFileHandle? = dir.findFile(name)?.let(::wrap)
            override fun createFile(name: String): EpubFileHandle? = dir.createFile(name)?.let(::wrap)
        }
    }

    /**
     * Generates a single self-contained `.html` E-Book that opens cleanly in any phone's built-in
     * HTML Viewer or Browser without requiring ReadEra or an external EPUB reader.
     */
    suspend fun exportNovelToHtml(
        context: Context,
        manga: Manga,
        chapters: List<Chapter>,
        preferTranslated: Boolean = translationPreferences.autoTranslateNovels().get(),
        fallbackChaptersContent: Map<Long, String> = emptyMap(),
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val availableChapters = collectAvailableChapters(
                manga = manga,
                chapters = chapters,
                preferTranslated = preferTranslated,
                fallbackChaptersContent = fallbackChaptersContent,
            )

            if (availableChapters.isEmpty()) {
                throw IllegalStateException(context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_no_chapters_generic))
            }

            warnMissing(context, chapters, availableChapters)
            val safeTitle = manga.title
                .replace(Regex("[^a-zA-Z0-9À-ÿ _.-]"), "")
                .trim()
                .ifBlank { "novel_${manga.id}" }

            val exportDir = File(context.cacheDir, "epub_exports").apply { mkdirs() }
            cleanupExportCache(exportDir)
            val htmlFile = File(exportDir, "$safeTitle.html")
            val bookTitle = escapeXml(manga.title.ifBlank { "Novel" })
            val bookAuthor = escapeXml(manga.author ?: "Desconhecido")
            val sourceLang = runCatching { sourceManager.get(manga.source)?.lang }.getOrNull()
            val languageTag = resolveEpubLanguageTag(
                preferTranslated = preferTranslated,
                targetLanguageCode = NovelTranslator.currentTargetLanguageCode(),
                sourceLang = sourceLang,
            )
            val htmlContent = buildStandaloneHtmlBook(bookTitle, bookAuthor, availableChapters, languageTag) { num -> context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_chapter_fallback, num) }
            htmlFile.writeText(htmlContent, Charsets.UTF_8)
            htmlFile
        }
    }

    private fun buildStandaloneHtmlBook(
        bookTitle: String,
        bookAuthor: String,
        availableChapters: List<Pair<Chapter, List<String>>>,
        languageTag: String = "und",
        chapterLabel: (Int) -> String = { "Chapter $it" },
    ): String {
        val tocLinks = availableChapters.mapIndexed { idx, (chap, _) ->
            val num = idx + 1
            "<li><a href=\"#chap-$num\">${escapeXml(chap.name.ifBlank { chapterLabel(num) })}</a></li>"
        }.joinToString("\n")

        val chaptersHtml = availableChapters.mapIndexed { idx, (chap, paragraphs) ->
            val num = idx + 1
            val pTags = paragraphs.joinToString("\n") { "<p>${escapeXml(it)}</p>" }
            """<section id="chap-$num">
<h2>${escapeXml(chap.name.ifBlank { chapterLabel(num) })}</h2>
$pTags
</section><hr/>"""
        }.joinToString("\n")

        return """<!DOCTYPE html>
<html lang="$languageTag">
<head>
<meta charset="UTF-8">
<meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>$bookTitle</title>
<style>
  body { font-family: Georgia, serif; line-height: 1.75; margin: 0; padding: 20px; background: #141414; color: #e6e6e6; max-width: 760px; margin-left: auto; margin-right: auto; }
  h1, h2 { text-align: center; color: #ffffff; }
  p { text-indent: 1.4em; margin: 0.6em 0; text-align: justify; }
  a { color: #90caf9; text-decoration: none; }
  hr { border: 0; border-top: 1px solid #333; margin: 2em 0; }
  ul { line-height: 1.9; }
</style>
</head>
<body>
<h1>$bookTitle</h1>
<p style="text-align:center;text-indent:0;opacity:0.75;">$bookAuthor</p>
<hr/>
<h2>Sumário</h2>
<ul>
$tocLinks
</ul>
<hr/>
$chaptersHtml
</body>
</html>"""
    }

    private fun buildStandaloneTxtBook(
        title: String,
        availableChapters: List<Pair<Chapter, List<String>>>,
        chapterLabel: (Int) -> String = { "Chapter $it" },
    ): String {
        return buildString {
            append("\uFEFF") // UTF-8 BOM so built-in Android/Xiaomi text viewers never misdetect encoding
            appendLine(title)
            appendLine("=".repeat(title.length.coerceAtLeast(10)))
            appendLine()
            availableChapters.forEachIndexed { idx, (chap, paragraphs) ->
                appendLine("## ${chap.name.ifBlank { chapterLabel(idx + 1) }}")
                appendLine()
                paragraphs.forEach { p ->
                    appendLine(p)
                    appendLine()
                }
                appendLine("----------------------------------------")
                appendLine()
            }
        }
    }

    fun shareEpub(context: Context, epubFile: File) {
        shareFile(context, epubFile, "application/epub+zip")
    }

    fun shareHtml(context: Context, htmlFile: File) {
        shareFile(context, htmlFile, "text/html")
    }

    private fun shareFile(context: Context, file: File, mimeType: String) {
        try {
            val uri = file.getUriCompat(context)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(shareIntent, file.name))
        } catch (e: Exception) {
            context.toast(e.message ?: context.stringResource(tachiyomi.i18n.at.ATMR.strings.novel_epub_share_error))
        }
    }

    private fun writeTextEntry(zos: ZipOutputStream, path: String, content: String) {
        val entry = ZipEntry(path)
        zos.putNextEntry(entry)
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun cleanTextToParagraphs(rawContent: String): List<String> {
        val cleaned = NovelDownloadManager.cleanHtmlToPlainText(rawContent)
        return cleaned.lines()
            .map { line ->
                line.trim()
                    .replace(Regex("\\[\\[IMG:[^]]*]]"), "")
                    .replace(Regex("\\[\\[YOMOTSU_TERM_\\d+]]"), "")
                    .trim()
            }
            .filter { it.isNotEmpty() }
    }

    private fun escapeXml(input: String): String {
        return buildString(input.length) {
            for (ch in input) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&apos;")
                    else -> if (ch.code >= 0x20) {
                        append(ch)
                    }
                }
            }
        }
    }
}
