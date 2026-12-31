package eu.kanade.tachiyomi.data.export

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class LibraryExporterTest {

    @TempDir
    lateinit var folder: File

    private val csv get() = File(folder, "yomotsu_library.csv")

    @Test
    fun `replaces existing export cleanly`() {
        csv.writeText("old,export,data")

        LibraryExporter.replaceContent(
            openInput = { csv.inputStream() },
            openTruncatedOutput = { csv.outputStream() },
            content = "new,export".toByteArray(),
        )

        csv.readText() shouldBe "new,export"
    }

    @Test
    fun `restores previous export when writing fails mid-stream`() {
        csv.writeText("an earlier, longer export")

        val error = shouldThrow<IOException> {
            LibraryExporter.replaceContent(
                openInput = { csv.inputStream() },
                openTruncatedOutput = failAfterFirstCall(),
                content = "new export".toByteArray(),
            )
        }

        error.message shouldBe "No space left"
        csv.readText() shouldBe "an earlier, longer export"
    }

    @Test
    fun `keeps untouched export when opening output throws`() {
        csv.writeText("an earlier, longer export")
        var writeAttempts = 0

        shouldThrow<IOException> {
            LibraryExporter.replaceContent(
                openInput = { csv.inputStream() },
                openTruncatedOutput = {
                    writeAttempts++
                    throw IOException("Provider died")
                },
                content = "new export".toByteArray(),
            )
        }

        writeAttempts shouldBe 1
        csv.readText() shouldBe "an earlier, longer export"
    }

    @Test
    fun `skips backup restore for streams larger than 8 MB`() {
        csv.writeText("target")
        val endless = object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int = len
        }

        LibraryExporter.replaceContent(
            openInput = { endless },
            openTruncatedOutput = { csv.outputStream() },
            content = "new export".toByteArray(),
        )

        csv.readText() shouldBe "new export"
    }

    private fun failAfterFirstCall(): () -> OutputStream {
        var first = true
        return {
            if (first) {
                first = false
                object : FilterOutputStream(csv.outputStream()) {
                    override fun write(b: ByteArray) {
                        out.write(b, 0, b.size / 2)
                        throw IOException("No space left")
                    }
                }
            } else {
                csv.outputStream()
            }
        }
    }
}
