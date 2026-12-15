package tachiyomi.source.local.image

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.storage.DiskUtil
import tachiyomi.core.common.storage.nameWithoutExtension
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.File
import java.io.IOException
import java.io.InputStream

class LocalCoverManager(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
) {

    fun find(mangaUrl: String): UniFile? {
        return fileSystem.getMangaDirectory(mangaUrl)?.findLocalCover()
    }

    fun update(
        manga: SManga,
        inputStream: InputStream,
    ): UniFile? {
        val directory = fileSystem.getMangaDirectory(manga.url)
        if (directory == null) {
            inputStream.close()
            return null
        }

        val targetFile = directory.writeLocalCover(context, inputStream)
        manga.thumbnail_url = targetFile.uri.toString()
        return targetFile
    }
}

internal fun UniFile.findLocalCover(): UniFile? = listFiles().orEmpty().firstOrNull { it.isCoverImage() }

internal fun UniFile.isCoverImage(): Boolean =
    isFile && nameWithoutExtension.equals("cover", ignoreCase = true) &&
        ImageUtil.isImage(name) { openInputStream() }

internal fun UniFile.writeLocalCover(context: Context, input: InputStream): UniFile {
    // Stage the selection first, since the user can pick the existing cover itself.
    val staged = File.createTempFile("local-cover-", ".tmp", context.cacheDir)
    try {
        input.use { source -> staged.outputStream().use { source.copyTo(it) } }
        val type = staged.inputStream().buffered().use { ImageUtil.findImageType(it) }
            ?: throw IOException("Unsupported cover image")
        val filename = "cover.${type.extension}"
        val previous = listFiles().orEmpty().filter { it.isCoverImage() }
        val existing = previous.firstOrNull { it.name.equals(filename, ignoreCase = true) }
        val target = existing ?: createFile(filename) ?: throw IOException("Cannot create cover")
        try {
            staged.inputStream().use { source -> target.openOutputStream().use { source.copyTo(it) } }
        } catch (e: IOException) {
            if (existing == null) target.delete()
            throw e
        }
        previous.filter { it.uri != target.uri }.forEach { it.delete() }
        DiskUtil.createNoMediaFile(this, context)
        return target
    } finally {
        staged.delete()
    }
}
