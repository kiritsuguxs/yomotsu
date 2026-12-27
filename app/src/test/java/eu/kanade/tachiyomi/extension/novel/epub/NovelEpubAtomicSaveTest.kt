package eu.kanade.tachiyomi.extension.novel.epub

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NovelEpubAtomicSaveTest {

    @TempDir
    lateinit var tempDir: Path

    private fun createValidEpub(file: File, markerText: String, chapterCount: Int = 1) {
        ZipOutputStream(file.outputStream()).use { zos ->
            fun add(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            add("mimetype", "application/epub+zip")
            add("META-INF/container.xml", "<container/>")
            add("OEBPS/content.opf", "<package>$markerText</package>")
            add("OEBPS/toc.ncx", "<ncx/>")
            for (i in 1..chapterCount) {
                add("OEBPS/chapter_$i.xhtml", "<html><body>$markerText $i</body></html>")
            }
        }
    }

    private fun fileDirAdapter(
        root: File,
        failCreateTemp: Boolean = false,
        corruptWrites: Boolean = false,
    ): EpubDirAdapter {
        fun wrap(file: File): EpubFileHandle = object : EpubFileHandle {
            override fun length(): Long = file.length()
            override fun openInputStream(): InputStream? = if (file.exists()) file.inputStream() else null
            override fun openOutputStream(): OutputStream? {
                if (corruptWrites) {
                    return object : OutputStream() {
                        override fun write(b: Int) {
                            throw IOException("Simulated write failure")
                        }
                    }
                }
                return file.outputStream()
            }

            override fun renameTo(newName: String): Boolean = file.renameTo(File(root, newName))
            override fun delete(): Boolean = file.delete()
        }

        return object : EpubDirAdapter {
            override fun findFile(name: String): EpubFileHandle? {
                val f = File(root, name)
                return if (f.exists()) wrap(f) else null
            }

            override fun createFile(name: String): EpubFileHandle? {
                if (failCreateTemp) return null
                val f = File(root, name)
                f.createNewFile()
                return wrap(f)
            }
        }
    }

    @Test
    fun `replaces previous EPUB atomically and preserves independent TXT and HTML siblings`() {
        val folder = tempDir.resolve("novel").toFile().apply { mkdirs() }
        val existingEpub = File(folder, "My Novel.epub").also { createValidEpub(it, "OLD") }
        val siblingTxt = File(folder, "My Novel.txt").apply { writeText("keep txt") }
        val siblingHtml = File(folder, "My Novel.html").apply { writeText("keep html") }
        val stagedNew = tempDir.resolve("new.epub").toFile().also { createValidEpub(it, "NEW", chapterCount = 2) }

        val res = NovelEpubExporter.saveValidatedEpubAtomically(
            dir = fileDirAdapter(folder),
            targetName = "My Novel.epub",
            stagedEpub = stagedNew,
            expectedChapters = 2,
        )

        assertTrue(res.isSuccess)
        assertArrayEquals(stagedNew.readBytes(), existingEpub.readBytes())
        assertEquals("keep txt", siblingTxt.readText())
        assertEquals("keep html", siblingHtml.readText())
        assertTrue(folder.listFiles().orEmpty().none { it.name.endsWith(".tmp") || it.name.endsWith(".bak") })
    }

    @Test
    fun `failed write preserves previous EPUB byte-for-byte and returns failure`() {
        val folder = tempDir.resolve("fail-write").toFile().apply { mkdirs() }
        val existingEpub = File(folder, "My Novel.epub").also { createValidEpub(it, "ORIGINAL") }
        val originalBytes = existingEpub.readBytes()
        val stagedNew = tempDir.resolve("new2.epub").toFile().also { createValidEpub(it, "UPDATED") }

        val res = NovelEpubExporter.saveValidatedEpubAtomically(
            dir = fileDirAdapter(folder, corruptWrites = true),
            targetName = "My Novel.epub",
            stagedEpub = stagedNew,
            expectedChapters = 1,
        )

        assertFalse(res.isSuccess)
        assertArrayEquals(originalBytes, existingEpub.readBytes())
        assertTrue(folder.listFiles().orEmpty().none { it.name.endsWith(".tmp") || it.name.endsWith(".bak") })
    }

    @Test
    fun `unavailable directory createFile failure preserves previous EPUB`() {
        val folder = tempDir.resolve("fail-create").toFile().apply { mkdirs() }
        val existingEpub = File(folder, "My Novel.epub").also { createValidEpub(it, "ORIGINAL") }
        val originalBytes = existingEpub.readBytes()
        val stagedNew = tempDir.resolve("new3.epub").toFile().also { createValidEpub(it, "UPDATED") }

        val res = NovelEpubExporter.saveValidatedEpubAtomically(
            dir = fileDirAdapter(folder, failCreateTemp = true),
            targetName = "My Novel.epub",
            stagedEpub = stagedNew,
            expectedChapters = 1,
        )

        assertFalse(res.isSuccess)
        assertArrayEquals(originalBytes, existingEpub.readBytes())
    }
}
