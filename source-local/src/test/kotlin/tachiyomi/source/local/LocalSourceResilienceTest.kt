package tachiyomi.source.local

import android.content.Context
import android.net.Uri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.storage.DiskUtil
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import mihon.core.archive.ArchiveReader
import mihon.core.archive.archiveReader
import nl.adaptivity.xmlutil.serialization.XML
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.image.LocalEpisodeThumbnailManager
import tachiyomi.source.local.io.LocalAnimeSourceFileSystem
import tachiyomi.source.local.io.LocalSourceFileSystem
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingletonFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalSourceResilienceTest {

    @TempDir
    lateinit var tempDir: File

    @BeforeEach
    fun setUp() {
        mockkStatic("tachiyomi.core.common.i18n.LocalizeKt")
        every { any<Context>().stringResource(any()) } returns "Local source"
        mockkObject(DiskUtil)
        every { DiskUtil.createNoMediaFile(any(), any()) } returns Unit
        Injekt.addSingletonFactory<Json> { Json }
        Injekt.addSingletonFactory<XML> { mockk(relaxed = true) }
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun `LocalEpisodeThumbnailManager reads input bytes before truncating target output stream`() {
        val backingBuffer = "EXISTING_THUMBNAIL_BYTES".toByteArray().toMutableList()
        val fakeUri = mockk<Uri> {
            every { this@mockk.toString() } returns "file:///ep1-thumbnail.jpg"
        }
        val targetFile = mockk<UniFile>(relaxed = true) {
            every { name } returns "Episode 1-thumbnail.jpg"
            every { uri } returns fakeUri
            every { isFile } returns true
            // Opening output truncates the backing storage, just like a real filesystem/ContentResolver
            every { openOutputStream() } answers {
                backingBuffer.clear()
                object : ByteArrayOutputStream() {
                    override fun close() {
                        backingBuffer.addAll(toByteArray().toList())
                        super.close()
                    }
                }
            }
            every { openInputStream() } answers {
                ByteArrayInputStream(backingBuffer.toByteArray())
            }
        }
        val directory = mockk<UniFile>(relaxed = true) {
            every { listFiles() } returns arrayOf(targetFile)
            every { createFile("Episode 1-thumbnail.jpg") } returns targetFile
        }
        val fileSystem = mockk<LocalAnimeSourceFileSystem> {
            every { getAnimeDirectory("anime") } returns directory
            every { getFilesInAnimeDirectory("anime") } returns listOf(targetFile)
        }
        val context = mockk<Context>(relaxed = true)
        val manager = LocalEpisodeThumbnailManager(context, fileSystem)

        // Stream reads live backingBuffer on demand, proving update reads it all before openOutputStream clears it
        var index = 0
        val selfInput = object : InputStream() {
            override fun read(): Int = if (index < backingBuffer.size) backingBuffer[index++].toInt() and 0xFF else -1
        }
        val episode = SEpisode.create().apply { name = "Episode 1" }
        val result = manager.update(SAnime.create().apply { url = "anime" }, episode, selfInput)

        result shouldBe targetFile
        backingBuffer.toByteArray().decodeToString() shouldBe "EXISTING_THUMBNAIL_BYTES"
        episode.preview_url shouldBe "file:///ep1-thumbnail.jpg"
    }

    @Test
    fun `LocalSource getChapterList skips unreadable archive metadata without failing the list`(): Unit = runBlocking {
        val mangaDir = File(tempDir, "TestManga").apply { mkdirs() }
        val corruptCbz = File(mangaDir, "01_corrupt.cbz").apply { writeText("not a zip archive") }
        val validCbz = File(mangaDir, "02_valid.cbz")
        ZipOutputStream(validCbz.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("001.jpg"))
            zip.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
            zip.closeEntry()
        }

        val corruptUni = uniFile(corruptCbz)
        val validUni = uniFile(validCbz)
        val mangaDirUni = mockk<UniFile>(relaxed = true) {
            every { name } returns "TestManga"
            every { listFiles() } returns arrayOf(corruptUni, validUni)
        }
        val fileSystem = mockk<LocalSourceFileSystem> {
            every { getMangaDirectory("TestManga") } returns mangaDirUni
            every { getFilesInMangaDirectory("TestManga") } returns listOf(corruptUni, validUni)
        }
        val coverManager = mockk<LocalCoverManager>(relaxed = true) {
            every { find(any()) } returns null
            every { update(any(), any()) } returns null
        }

        val source = LocalSource(mockk(relaxed = true), fileSystem, coverManager)
        val update = source.getMangaUpdate(
            manga = SManga.create().apply {
                url = "TestManga"
                title = "TestManga"
                thumbnail_url = "existing"
            },
            chapters = emptyList(),
            fetchDetails = false,
            fetchChapters = true,
        )

        update.chapters shouldHaveSize 2
        update.chapters.map { it.name }.sorted() shouldBe listOf("01_corrupt", "02_valid")
    }

    @Test
    fun `LocalSource tracks unreadable archives in noxml and retries only those on next refresh`(): Unit = runBlocking {
        mockkStatic("mihon.core.archive.UniFileExtensionsKt")

        val mangaDir = File(tempDir, "MetaManga").apply { mkdirs() }
        val corruptCbz = File(mangaDir, "01_corrupt.cbz").apply { writeText("broken") }
        val emptyCbz = File(mangaDir, "02_empty.cbz").apply { writeText("ok") }

        val corruptUni = uniFile(corruptCbz)
        val emptyUni = uniFile(emptyCbz)
        val emptyReader = mockk<ArchiveReader>(relaxed = true) {
            every { getInputStream(any()) } returns null
        }
        every { corruptUni.archiveReader(any()) } throws IOException("corrupt zip")
        every { emptyUni.archiveReader(any()) } returns emptyReader

        val noXmlOut = ByteArrayOutputStream()
        val noXmlUri = mockk<Uri> {
            every { this@mockk.toString() } returns "file:///.noxml"
        }
        val noXmlUni = mockk<UniFile>(relaxed = true) {
            every { name } returns ".noxml"
            every { uri } returns noXmlUri
            every { openOutputStream() } answers {
                noXmlOut.reset()
                noXmlOut
            }
            every { openInputStream() } answers { ByteArrayInputStream(noXmlOut.toByteArray()) }
            every { length() } answers { noXmlOut.size().toLong() }
        }
        val mangaFiles = mutableListOf(corruptUni, emptyUni)
        val mangaDirUni = mockk<UniFile>(relaxed = true) {
            every { name } returns "MetaManga"
            every { listFiles() } answers { mangaFiles.toTypedArray() }
            every { findFile(".noxml") } answers { mangaFiles.firstOrNull { it.name == ".noxml" } }
            every { createFile(".noxml") } returns noXmlUni
        }
        val fileSystem = mockk<LocalSourceFileSystem> {
            every { getMangaDirectory("MetaManga") } returns mangaDirUni
            every { getFilesInMangaDirectory("MetaManga") } returns listOf(corruptUni, emptyUni)
        }
        val coverManager = mockk<LocalCoverManager>(relaxed = true) {
            every { find(any()) } returns null
        }
        val context = mockk<android.content.Context>(relaxed = true) {
            every { contentResolver.openOutputStream(noXmlUri, "wt") } answers {
                noXmlOut.reset()
                noXmlOut
            }
        }

        val source = LocalSource(context, fileSystem, coverManager)
        val target = SManga.create().apply {
            url = "MetaManga"
            title = "MetaManga"
        }
        source.getMangaUpdate(
            manga = target,
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = false,
        )

        noXmlOut.toByteArray().decodeToString() shouldBe "01_corrupt.cbz"

        // Second refresh sees existing .noxml and only retries 01_corrupt.cbz, skipping 02_empty.cbz
        mangaFiles += noXmlUni
        source.getMangaUpdate(
            manga = target,
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = false,
        )

        verify(exactly = 2) { corruptUni.archiveReader(any()) }
        verify(exactly = 1) { emptyUni.archiveReader(any()) }
    }

    private fun uniFile(file: File): UniFile {
        val uriMock = mockk<Uri> {
            every { this@mockk.toString() } returns file.toURI().toString()
        }
        return mockk(relaxed = true) {
            every { name } returns file.name
            every { uri } returns uriMock
            every { isDirectory } returns file.isDirectory
            every { isFile } returns file.isFile
            every { length() } returns file.length()
            every { lastModified() } returns file.lastModified()
            every { openInputStream() } answers { file.inputStream() }
        }
    }
}
