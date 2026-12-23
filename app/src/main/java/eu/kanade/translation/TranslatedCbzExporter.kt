package eu.kanade.translation

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.storage.DiskUtil
import eu.kanade.tachiyomi.util.storage.getUriCompat
import eu.kanade.translation.data.RenderedPageState
import eu.kanade.translation.data.TranslatedChapterStore
import eu.kanade.translation.data.TranslationFont
import eu.kanade.translation.data.TranslationProvider
import eu.kanade.translation.model.PageTranslation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import logcat.LogPriority
import mihon.core.archive.archiveReader
import tachiyomi.core.common.storage.displayablePath
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.i18n.at.ATMR
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports maximum-quality translated `.cbz` archives by combining downloaded chapter
 * pages with saved [TranslatedChapterStore] bitmaps, on-demand Yomotsu rendering,
 * and untouched zero-text pages so exported archives always keep 100% of chapter pages in order.
 */
@OptIn(ExperimentalSerializationApi::class)
class TranslatedCbzExporter(
    private val context: Context,
    private val storageManager: StorageManager = Injekt.get(),
    private val downloadProvider: DownloadProvider = Injekt.get(),
    private val translationProvider: TranslationProvider = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val translationPreferences: TranslationPreferences = Injekt.get(),
) {

    data class ExportResult(
        val exportFile: UniFile,
        val displayPath: String,
        val pageCount: Int,
        val shareUri: Uri?,
    )

    private val renderedStore = TranslatedChapterStore(context)
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Generates a translated `.cbz` under `<base>/exports/<manga>/<chapter> [Traduzido].cbz`
     * without modifying the original downloaded RAW or `.json` translation data.
     */
    suspend fun exportTranslatedCbz(manga: Manga, chapter: Chapter): ExportResult = withContext(Dispatchers.IO) {
        val source = sourceManager.getOrStub(manga.source)
        val rawPath = resolveReadableChapterPath(manga, chapter, source)
            ?: throw TranslatedCbzExportException(
                context.stringResource(ATMR.strings.export_cbz_chapter_not_downloaded),
            )
        val tmpZip = createTempZipFile("export-${chapter.id}")
        try {
            val pageCount = buildTranslatedZip(manga, chapter, source, rawPath, tmpZip)
            if (pageCount <= 0) {
                throw TranslatedCbzExportException(
                    context.stringResource(ATMR.strings.export_cbz_no_pages),
                )
            }
            if (!validateZipArchive(tmpZip, pageCount)) {
                throw TranslatedCbzExportException(
                    context.stringResource(ATMR.strings.export_cbz_invalid),
                )
            }
            val exportsRoot = storageManager.getExportsDirectory()
                ?: throw TranslatedCbzExportException(
                    context.stringResource(ATMR.strings.export_cbz_storage_unavailable),
                )
            val mangaDir = exportsRoot.createDirectory(DiskUtil.buildValidFilename(manga.title))
                ?: throw TranslatedCbzExportException(
                    context.stringResource(ATMR.strings.export_cbz_storage_unavailable),
                )
            val targetName = "${DiskUtil.buildValidFilename(chapter.name)} [Traduzido].cbz"
            val destFile = writeUniFileFromTemp(mangaDir, targetName, tmpZip, pageCount)

            // Sharing is optional; failure to copy into the cache must not mark a saved export as failed.
            val shareUri = runCatching {
                val shareDir = File(context.cacheDir, "shared_cbz").apply { mkdirs() }
                val shareCopy = File(shareDir, targetName)
                tmpZip.copyTo(shareCopy, overwrite = true)
                shareCopy.getUriCompat(context)
            }.onFailure { error ->
                logcat(LogPriority.WARN, error) { "Translated CBZ saved, but share copy failed for ${chapter.name}" }
            }.getOrNull()

            ExportResult(
                exportFile = destFile,
                displayPath = destFile.displayablePath,
                pageCount = pageCount,
                shareUri = shareUri,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: TranslatedCbzExportException) {
            throw error
        } catch (error: Exception) {
            throw TranslatedCbzExportException(
                context.stringResource(ATMR.strings.export_cbz_write_failed),
                error,
            )
        } finally {
            tmpZip.delete()
        }
    }

    private fun buildTranslatedZip(
        manga: Manga,
        chapter: Chapter,
        source: Source,
        rawPath: UniFile,
        destZip: File,
    ): Int {
        val pagesMap = loadTranslationPagesMap(manga, chapter, source)
        val mangaTransDir = translationProvider.findMangaDir(manga.title, source)
        val renderedChapterDir = renderedStore.findChapterDir(mangaTransDir, chapter.name, chapter.scanlator)
        val manifest = renderedChapterDir?.let { renderedStore.readManifest(it) }
        val font = currentTranslationFont()
        val archiveReadLock = Any()

        return openOrderedSourcePages(rawPath).use { sourcePages ->
            if (sourcePages.entries.isEmpty()) return@use 0
            ZipOutputStream(destZip.outputStream().buffered()).use { zipOut ->
                sourcePages.entries.forEachIndexed { idx, (pageKey, openRaw) ->
                    val prefix = (idx + 1).toString().padStart(4, '0')
                    val preRenderedEntry = manifest?.pages?.get(pageKey)?.takeIf {
                        (it.state == RenderedPageState.COMPLETED || it.state == RenderedPageState.PARTIAL) &&
                            !it.renderedFileName.isNullOrBlank()
                    }
                    val preRenderedFile = preRenderedEntry?.renderedFileName?.let { renderedChapterDir?.findFile(it) }
                        ?.takeIf { it.isFile && it.length() > 0L }

                    if (preRenderedFile != null) {
                        val ext = preRenderedFile.name.orEmpty().substringAfterLast('.', "webp").ifBlank { "webp" }
                        zipOut.putNextEntry(ZipEntry("$prefix.$ext"))
                        preRenderedFile.openInputStream().use { it.copyTo(zipOut) }
                        zipOut.closeEntry()
                        return@forEachIndexed
                    }

                    val pageTranslation = pagesMap[pageKey]
                    val hasRenderable = pageTranslation != null && pageTranslation.blocks.any {
                        it.translation.isNotBlank()
                    }
                    if (hasRenderable && pageTranslation != null) {
                        val tmpSrc = File.createTempFile("cbz-src-$idx-", ".img", context.cacheDir)
                        try {
                            synchronized(archiveReadLock) {
                                openRaw().use { inp -> tmpSrc.outputStream().use { out -> inp.copyTo(out) } }
                            }
                            val rendered = TranslatedCbzPageRenderer.render(
                                context = context,
                                sourceFile = tmpSrc,
                                page = pageTranslation,
                                font = font,
                            )
                            if (rendered != null) {
                                try {
                                    zipOut.putNextEntry(ZipEntry("$prefix.webp"))
                                    check(rendered.compress(webpFormat(), 92, zipOut)) {
                                        "Failed to encode translated page $prefix"
                                    }
                                    zipOut.closeEntry()
                                    return@forEachIndexed
                                } finally {
                                    rendered.recycle()
                                }
                            }
                        } finally {
                            tmpSrc.delete()
                        }
                    }

                    val rawExt = pageKey.substringAfterLast('.', "jpg").lowercase().ifBlank { "jpg" }
                    zipOut.putNextEntry(ZipEntry("$prefix.$rawExt"))
                    synchronized(archiveReadLock) {
                        openRaw().use { it.copyTo(zipOut) }
                    }
                    zipOut.closeEntry()
                }
            }
            sourcePages.entries.size
        }
    }

    private fun currentTranslationFont(): TranslationFont =
        TranslationFont.fromPreferenceValue(
            runCatching { translationPreferences.translationFont().get() }.getOrDefault(3),
        )

    private fun loadTranslationPagesMap(
        manga: Manga,
        chapter: Chapter,
        source: Source,
    ): Map<String, PageTranslation> {
        val file = translationProvider.findTranslationFile(
            chapter.name,
            chapter.scanlator,
            manga.title,
            source,
        ) ?: return emptyMap()
        return runCatching {
            file.openInputStream().buffered().use { input ->
                json.decodeFromStream<Map<String, PageTranslation>>(input)
            }
        }.getOrElse { emptyMap() }
    }

    private fun resolveReadableChapterPath(
        manga: Manga,
        chapter: Chapter,
        source: Source,
    ): UniFile? {
        downloadProvider.findChapterDir(
            chapter.name,
            chapter.scanlator,
            chapter.url,
            manga.title,
            source,
        )?.let { return it }

        val localSource = source as? LocalSource ?: return null
        val sChapter = SChapter.create().apply {
            url = chapter.url
            name = chapter.name
        }
        return runCatching {
            when (val format = localSource.getFormat(sChapter)) {
                is Format.Directory -> format.file
                is Format.Archive -> format.file
                is Format.Epub -> null
            }
        }.getOrNull()
    }

    private class OrderedPages(
        val entries: List<Pair<String, () -> InputStream>>,
        private val closeable: Closeable? = null,
    ) : Closeable {
        override fun close() {
            closeable?.close()
        }
    }

    private fun openOrderedSourcePages(chapterPath: UniFile): OrderedPages {
        if (chapterPath.isFile) {
            val reader = chapterPath.archiveReader(context)
            try {
                val pages = reader.useEntries { entries ->
                    entries.filter { it.isFile && ImageUtil.isImage(it.name) { reader.getInputStream(it.name)!! } }
                        .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                        .map { entry -> Pair(entry.name) { reader.getInputStream(entry.name)!! } }
                        .toList()
                }
                return OrderedPages(pages, reader)
            } catch (t: Throwable) {
                reader.close()
                throw t
            }
        }
        val files = chapterPath.listFiles().orEmpty()
            .filter { ImageUtil.isImage(it.name) }
            .sortedWith { f1, f2 -> (f1.name.orEmpty()).compareToCaseInsensitiveNaturalOrder(f2.name.orEmpty()) }
            .map { entry -> Pair(entry.name.orEmpty()) { entry.openInputStream() } }
        return OrderedPages(files)
    }

    private fun createTempZipFile(prefix: String): File {
        val dir = File(context.cacheDir, "cbz_stage").apply { mkdirs() }
        return File(dir, "$prefix-${System.nanoTime()}.cbz.tmp")
    }

    @Suppress("DEPRECATION")
    private fun webpFormat(): Bitmap.CompressFormat =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }

    internal fun validateZipArchive(zipFile: File, expectedCount: Int): Boolean {
        if (!zipFile.isFile || zipFile.length() <= 0L || expectedCount <= 0) return false
        return runCatching {
            zipFile.inputStream().buffered().use { validateZipStream(it, expectedCount) }
        }.getOrDefault(false)
    }

    private fun validateZipArchive(zipFile: UniFile, expectedCount: Int): Boolean {
        if (!zipFile.isFile || zipFile.length() <= 0L || expectedCount <= 0) return false
        return runCatching { validateZipStream(zipFile.openInputStream(), expectedCount) }.getOrDefault(false)
    }

    private fun validateZipStream(input: InputStream, expectedCount: Int): Boolean {
        var count = 0
        val buffer = ByteArray(8192)
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory) continue
                var bytesRead = 0L
                while (true) {
                    val read = zip.read(buffer)
                    if (read <= 0) break
                    bytesRead += read
                }
                if (bytesRead <= 0L) return false
                count++
            }
        }
        return count == expectedCount
    }

    private fun writeUniFileFromTemp(
        dir: UniFile,
        targetName: String,
        stagedZip: File,
        expectedPages: Int,
    ): UniFile {
        val dirPath = dir.filePath?.let(::File)
        if (dirPath != null) {
            if (!dirPath.exists() && !dirPath.mkdirs()) {
                throw TranslatedCbzExportException(
                    context.stringResource(ATMR.strings.export_cbz_storage_unavailable),
                )
            }
            val dest = File(dirPath, targetName)
            val suffix = System.nanoTime().toString()
            val tmp = File(dirPath, "$targetName.$suffix.tmp")
            val backup = File(dirPath, "$targetName.$suffix.bak")
            val hadOriginal = dest.exists()
            var backupCreated = false
            var committed = false
            return try {
                stagedZip.copyTo(tmp, overwrite = true)
                if (tmp.length() != stagedZip.length() || !validateZipArchive(tmp, expectedPages)) {
                    throw IOException("Temporary CBZ failed validation")
                }
                if (hadOriginal) {
                    if (!dest.renameTo(backup)) throw IOException("Could not preserve the previous CBZ")
                    backupCreated = true
                }
                if (!tmp.renameTo(dest)) tmp.copyTo(dest, overwrite = true)
                if (dest.length() != stagedZip.length() || !validateZipArchive(dest, expectedPages)) {
                    throw IOException("Saved CBZ failed validation")
                }
                committed = true
                if (backupCreated) backup.delete()
                UniFile.fromFile(dest) ?: throw IOException("Saved CBZ could not be reopened")
            } catch (error: Exception) {
                if (!committed) {
                    if (backupCreated) {
                        if (dest.exists()) dest.delete()
                        if (!backup.renameTo(dest)) {
                            logcat(LogPriority.ERROR, error) { "Could not restore previous translated CBZ $targetName" }
                        }
                    } else if (!hadOriginal && dest.exists()) {
                        dest.delete()
                    }
                }
                throw TranslatedCbzExportException(
                    context.stringResource(ATMR.strings.export_cbz_write_failed),
                    error,
                )
            } finally {
                tmp.delete()
            }
        }

        val suffix = System.nanoTime().toString()
        val tempName = "$targetName.$suffix.tmp"
        val backupName = "$targetName.$suffix.bak"
        val tempFile = dir.createFile(tempName)
            ?: throw TranslatedCbzExportException(
                context.stringResource(ATMR.strings.export_cbz_storage_unavailable),
            )
        var backupFile: UniFile? = null
        var backupNameCreated = false
        var newTargetCreated = false
        var tempRenamed = false
        try {
            copyStagedZipToUniFile(tempFile, stagedZip)
            if (tempFile.length() != stagedZip.length()) throw IOException("Temporary CBZ copy was incomplete")

            val existing = dir.findFile(targetName)
            if (existing != null) {
                if (!existing.renameTo(backupName)) throw IOException("Could not preserve the previous CBZ")
                backupNameCreated = true
                backupFile = dir.findFile(backupName)
                    ?: throw IOException("Previous CBZ backup could not be found")
            }

            val renamed = tempFile.renameTo(targetName)
            tempRenamed = renamed
            var savedFile = if (renamed) {
                newTargetCreated = true
                dir.findFile(targetName) ?: throw IOException("Saved CBZ could not be found")
            } else {
                dir.createFile(targetName)
                    ?: throw IOException("Could not create the translated CBZ")
            }
            if (!renamed) {
                newTargetCreated = true
                copyStagedZipToUniFile(savedFile, stagedZip)
            }
            if (savedFile.length() != stagedZip.length() || !validateZipArchive(savedFile, expectedPages)) {
                throw IOException("Saved CBZ failed validation")
            }
            backupFile?.delete()
            return savedFile
        } catch (error: Exception) {
            if (newTargetCreated) dir.findFile(targetName)?.delete()
            if (backupNameCreated) {
                val backup = backupFile ?: dir.findFile(backupName)
                if (backup?.renameTo(targetName) != true) {
                    logcat(LogPriority.ERROR, error) { "Could not restore previous translated CBZ $targetName" }
                }
            }
            throw TranslatedCbzExportException(
                context.stringResource(ATMR.strings.export_cbz_write_failed),
                error,
            )
        } finally {
            if (!tempRenamed) tempFile.delete()
        }
    }

    private fun copyStagedZipToUniFile(target: UniFile, stagedZip: File) {
        val output = context.contentResolver.openOutputStream(target.uri, "wt")
            ?: target.openOutputStream()
            ?: throw IOException("Could not open the CBZ output stream")
        output.buffered().use { out ->
            stagedZip.inputStream().buffered().use { input -> input.copyTo(out) }
            out.flush()
        }
    }


}

class TranslatedCbzExportException(message: String, cause: Throwable? = null) : IOException(message, cause)
