package eu.kanade.tachiyomi.data.export

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okio.buffer
import okio.source
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.model.Manga
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

object LibraryExporter {

    data class ExportOptions(
        val includeTitle: Boolean,
        val includeAuthor: Boolean,
        val includeArtist: Boolean,
    )

    suspend fun exportToCsv(
        context: Context,
        uri: Uri,
        favorites: List<Manga>,
        options: ExportOptions,
        onExportComplete: () -> Unit,
    ) {
        withContext(Dispatchers.IO) {
            val csvData = generateCsvData(favorites, options).toByteArray()
            val resolver = context.contentResolver
            replaceContent(
                openInput = { resolver.openInputStream(uri) },
                openTruncatedOutput = {
                    resolver.openOutputStream(uri, "wt")
                        ?: throw IOException("Can't write to $uri")
                },
                content = csvData,
            )
            onExportComplete()
        }
    }

    /** Kept in memory while exporting, since the storage may be full. */
    private const val MAX_RESTORABLE_SIZE = 8L * 1024 * 1024

    internal fun replaceContent(
        openInput: () -> InputStream?,
        openTruncatedOutput: () -> OutputStream,
        content: ByteArray,
    ) {
        val previousContent = try {
            openInput()?.source()?.buffer()?.use {
                if (it.request(MAX_RESTORABLE_SIZE + 1)) null else it.readByteArray()
            }
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Can't read existing export; it won't be restored if writing fails" }
            null
        }

        var opened = false
        try {
            openTruncatedOutput().use {
                opened = true
                it.write(content)
            }
        } catch (e: Exception) {
            if (previousContent != null) {
                try {
                    val isIntact = !opened &&
                        runCatching { openInput()?.use { it.read() != -1 } ?: false }.getOrDefault(false)
                    if (!isIntact) {
                        openTruncatedOutput().use { it.write(previousContent) }
                    }
                } catch (restoreError: Exception) {
                    e.addSuppressed(restoreError)
                }
            }
            throw e
        }
    }

    private val escapeRequired = listOf("\r", "\n", "\"", ",")

    private fun generateCsvData(favorites: List<Manga>, options: ExportOptions): String {
        val columnSize = listOf(
            options.includeTitle,
            options.includeAuthor,
            options.includeArtist,
        )
            .count { it }

        val rows = buildList(favorites.size) {
            favorites.forEach { manga ->
                buildList(columnSize) {
                    if (options.includeTitle) add(manga.title)
                    if (options.includeAuthor) add(manga.author)
                    if (options.includeArtist) add(manga.artist)
                }
                    .let(::add)
            }
        }
        return rows.joinToString("\r\n") { columns ->
            columns.joinToString(",") columns@{ column ->
                if (column.isNullOrBlank()) return@columns ""
                if (escapeRequired.any { column.contains(it) }) {
                    column.replace("\"", "\"\"").let { "\"$it\"" }
                } else {
                    column
                }
            }
        }
    }
}
