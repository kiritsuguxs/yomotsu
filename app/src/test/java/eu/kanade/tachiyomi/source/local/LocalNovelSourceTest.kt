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

    @Test
    fun `popular and latest open New from localnovel even with an identical download path`() = runBlocking {
        fun rootWithBook(text: String): UniFile {
            val root = directory("root")
            val work = directory("New")
            val file = textFile("001.txt")
            every { root.listFiles() } returns arrayOf(work)
            every { root.findFile("New") } returns work
            every { work.lastModified() } returns 1L
            every { work.listFiles() } returns arrayOf(file)
            every { work.findFile("001.txt") } returns file
            every { file.openInputStream() } answers { text.byteInputStream() }
            return root
        }
        val source = localSource(rootWithBook("download"), rootWithBook("manual"))
        for (page in listOf(source.getPopularManga(1), source.getLatestUpdates(1))) {
            assertEquals(listOf("New", "New"), page.mangas.map { it.title })
            val texts = page.mangas.associate { book ->
                val update = source.getMangaUpdate(book, emptyList(), true, true)
                book.url to source.getChapterText(book.url, update.chapters.single().url)
            }
            assertEquals(mapOf("New" to "download", ".localnovel/New" to "manual"), texts)
        }
    }

    @Test
    fun `empty local work appears in both tabs and search while hidden folders stay hidden`() = runBlocking {
        val local = directory("localnovel")
        val work = directory("New")
        val hidden = directory(".hidden")
        every { work.lastModified() } returns 1L
        every { local.listFiles() } returns arrayOf(work, hidden)
        every { local.findFile("New") } returns work
        val source = localSource(directory("novels"), local)
        val popular = source.getPopularManga(1).mangas
        assertEquals(listOf("New"), popular.map { it.title })
        assertEquals(listOf("New"), source.getLatestUpdates(1).mangas.map { it.title })
        assertEquals(listOf("New"), source.getSearchManga(1, "new", FilterList()).mangas.map { it.title })
        assertEquals(0, source.getMangaUpdate(popular.single(), emptyList(), true, true).chapters.size)
    }

    @Test
    fun `source label displays only the local novel name`() {
        assertEquals("Novels Local", localSource(directory("novels")).toString())
    }

    @Test
    fun `local novel discovers covers by name and keeps chapter files separate`() = runBlocking {
        val local = directory("localnovel")
        val work = directory("Example")
        every { local.listFiles() } returns arrayOf(work)
        every { local.findFile("Example") } returns work
        val source = localSource(directory("novels"), local)
        val chapter = textFile("Chapter 1.txt")
        val other = textFile("illustration.png")
        for (name in listOf("cover.png", "Cover.JPG", "COVER.webp")) {
            val cover = textFile(name)
            val uri = mockk<Uri>()
            every { uri.toString() } returns "content://novels/Example/$name"
            every { cover.uri } returns uri
            every { work.listFiles() } returns arrayOf(other, chapter, cover)
            val manga = source.getPopularManga(1).mangas.single()
            assertEquals("content://novels/Example/$name", manga.thumbnail_url)
            val update = source.getMangaUpdate(manga, emptyList(), true, true)
            assertEquals(1, update.chapters.size)
        }
    }

    private fun localSource(root: UniFile, local: UniFile? = null): LocalNovelSource {
        val storageManager = mockk<StorageManager>()
        every { storageManager.getLocalNovelSourceDirectory() } returns local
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
