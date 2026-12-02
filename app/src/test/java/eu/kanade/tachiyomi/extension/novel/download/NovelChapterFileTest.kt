package eu.kanade.tachiyomi.extension.novel.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class NovelChapterFileTest {
    @TempDir
    lateinit var directory: File

    @Test
    fun `replacement preserves UTF-8 and leaves no temporary file`() {
        val chapter = File(directory, "1.txt").apply { writeText("original") }
        NovelChapterFile.writeAtomic(chapter, "Tradução completa 日本語")
        assertEquals("Tradução completa 日本語", chapter.readText())
        assertEquals(listOf("1.txt"), directory.list()!!.toList())
    }

    @Test
    fun `failed replacement preserves existing target and removes temporary file`() {
        val target = File(directory, "1.txt").apply { mkdir() }
        val original = File(target, "original.txt").apply { writeText("original") }
        assertThrows(Exception::class.java) { NovelChapterFile.writeAtomic(target, "replacement") }
        assertEquals("original", original.readText())
        assertEquals(listOf("1.txt"), directory.list()!!.toList())
    }
}
