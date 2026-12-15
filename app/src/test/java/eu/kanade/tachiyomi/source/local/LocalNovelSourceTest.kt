package eu.kanade.tachiyomi.source.local

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.FilterList
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.LocalNovelSource

class LocalNovelSourceTest {

    @BeforeEach
    fun mockUriPathEncoding() {
        mockkStatic(Uri::class)
        every { Uri.encode(any()) } answers { firstArg() }
        every { Uri.decode(any()) } answers { firstArg() }
    }

    @AfterEach
    fun unmockUriPathEncoding() {
        unmockkStatic(Uri::class)
    }

    @Test
    fun `work with chapter subfolders at novels root stays a single work`() = runBlocking {
        val root = mockk<UniFile>()
        val work = directory("Example Novel")
        val chapterOne = chapterDirectory("Chapter 1")
        val chapterTwo = chapterDirectory("Capítulo 2")
        every { root.listFiles() } returns arrayOf(work)
        every { work.listFiles() } returns arrayOf(chapterOne, chapterTwo)

        val source = localSource(root)

        val results = source.getSearchManga(1, "", FilterList()).mangas
        assertEquals(listOf("Example Novel"), results.map { it.title })
    }

    @Test
    fun `Yomotsu source and work folders still expose the work`() = runBlocking {
        val root = mockk<UniFile>()
        val sourceDirectory = directory("Source")
        val work = directory("Example Novel")
        val chapter = chapterDirectory("Chapter 1")
        every { root.listFiles() } returns arrayOf(sourceDirectory)
        every { sourceDirectory.listFiles() } returns arrayOf(work)
        every { work.listFiles() } returns arrayOf(chapter)

        val results = localSource(root).getSearchManga(1, "", FilterList()).mangas
        assertEquals(listOf("Example Novel"), results.map { it.title })
    }

    @Test
    fun `work with text files directly in its folder remains supported`() = runBlocking {
        val root = mockk<UniFile>()
        val work = directory("Example Novel")
        val chapter = textFile("001.txt")
        every { root.listFiles() } returns arrayOf(work)
        every { work.listFiles() } returns arrayOf(chapter)

        val results = localSource(root).getSearchManga(1, "", FilterList()).mangas
        assertEquals(listOf("Example Novel"), results.map { it.title })
    }

    private fun localSource(root: UniFile): LocalNovelSource {
        val storageManager = mockk<StorageManager>()
        every { storageManager.getNovelDownloadsDirectory() } returns root
        return LocalNovelSource(mockk<Context>(), storageManager)
    }

    private fun directory(name: String): UniFile {
        val directory = mockk<UniFile>()
        every { directory.name } returns name
        every { directory.isDirectory } returns true
        every { directory.isFile } returns false
        every { directory.listFiles() } returns emptyArray()
        every { directory.findFile(any()) } returns null
        return directory
    }

    private fun chapterDirectory(name: String): UniFile {
        val directory = directory(name)
        val chapter = textFile("chapter.txt")
        every { directory.listFiles() } returns arrayOf(chapter)
        every { directory.findFile("chapter.txt") } returns chapter
        return directory
    }

    private fun textFile(name: String): UniFile {
        val file = mockk<UniFile>()
        every { file.name } returns name
        every { file.isDirectory } returns false
        every { file.isFile } returns true
        every { file.lastModified() } returns 1L
        return file
    }
}
