package eu.kanade.translation.detection

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class DbnetModelStoreTest {
    @TempDir lateinit var directory: File
    private val bytes = ByteArray(150_000) { (it % 251).toByte() }
    private fun asset() = DbnetModelAsset(
        "dbnet_detect.ncnn.bin",
        "https://example.invalid/model",
        bytes.size.toLong(),
        hash(bytes),
    )
    private fun hash(
        data: ByteArray,
    ) = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    @Test fun `downloads exact verified bytes using bounded reads`() {
        var largestRead = 0
        val source = object : ByteArrayInputStream(bytes) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                largestRead = maxOf(largestRead, len)
                return super.read(b, off, len)
            }
        }
        val result = DbnetModelStore(directory, listOf(asset())) { source }.ensureAvailable()
        assertArrayEquals(bytes, File(result, asset().name).readBytes())
        assertTrue(largestRead in 1..65536)
        assertFalse(directory.listFiles()!!.any { it.name.endsWith(".part") })
    }

    @Test fun `valid existing model causes no network access`() {
        File(directory, asset().name).writeBytes(bytes)
        var downloadNotices = 0
        DbnetModelStore(directory, listOf(asset())) { error("network must not run") }.ensureAvailable(
            onDownloadRequired = { downloadNotices++ },
        )
        assertEquals(0, downloadNotices, "A valid installed model must be checked silently")
    }

    @Test fun `corrupt existing model is replaced after verification`() {
        File(directory, asset().name).writeBytes(ByteArray(bytes.size))
        var opened = 0
        var downloadNotices = 0
        DbnetModelStore(directory, listOf(asset())) {
            opened++
            ByteArrayInputStream(bytes)
        }.ensureAvailable(onDownloadRequired = { downloadNotices++ })
        assertEquals(1, opened)
        assertEquals(1, downloadNotices)
        assertArrayEquals(bytes, File(directory, asset().name).readBytes())
    }

    @Test fun `first installation reports one download even when both assets are absent`() {
        val secondBytes = byteArrayOf(1, 3, 3, 7)
        val secondAsset = DbnetModelAsset(
            "dbnet_detect.ncnn.param",
            "https://example.invalid/param",
            secondBytes.size.toLong(),
            hash(secondBytes),
        )
        var downloadNotices = 0

        DbnetModelStore(directory, listOf(asset(), secondAsset)) { url ->
            ByteArrayInputStream(if (url == secondAsset.url) secondBytes else bytes)
        }.ensureAvailable(onDownloadRequired = { downloadNotices++ })

        assertEquals(1, downloadNotices)
        assertArrayEquals(bytes, File(directory, asset().name).readBytes())
        assertArrayEquals(secondBytes, File(directory, secondAsset.name).readBytes())
    }

    @Test fun `truncated oversized and wrong hash downloads never become model`() {
        for (bad in listOf(bytes.copyOf(bytes.size - 1), bytes + byteArrayOf(1), ByteArray(bytes.size))) {
            val sub = File(directory, "case${bad.size}-${bad[0]}")
            assertThrows(IOException::class.java) {
                DbnetModelStore(sub, listOf(asset())) { ByteArrayInputStream(bad) }.ensureAvailable()
            }
            assertFalse(File(sub, asset().name).exists())
            val partial = File(sub, "${asset().name}.part")
            if (bad.size < bytes.size) {
                assertEquals(bad.size.toLong(), partial.length())
            } else {
                assertFalse(partial.exists())
            }
        }
    }

    @Test fun `interrupted download keeps partial and preserves cancellation`() {
        val interrupted = object : InputStream() {
            var emitted = 0

            override fun read(): Int {
                if (emitted >= 40_000) throw CancellationException("cancelled")
                return bytes[emitted++].toInt() and 0xff
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (emitted >= 40_000) throw CancellationException("cancelled")
                val count = minOf(len, 40_000 - emitted)
                System.arraycopy(bytes, emitted, b, off, count)
                emitted += count
                return count
            }
        }
        assertThrows(CancellationException::class.java) {
            DbnetModelStore(directory, listOf(asset())) { interrupted }.ensureAvailable()
        }
        assertEquals(40_000L, File(directory, "${asset().name}.part").length())
        assertFalse(File(directory, asset().name).exists())
    }

    @Test fun `resumes from the shared partial file using a byte range`() {
        val start = 41_237
        File(directory, "${asset().name}.part").writeBytes(bytes.copyOfRange(0, start))
        var requestedOffset = 0L

        DbnetModelStore(
            directory = directory,
            assets = listOf(asset()),
            openRangeStream = { url, offset ->
                assertEquals(asset().url, url)
                requestedOffset = offset
                DbnetModelDownloadResponse(
                    input = ByteArrayInputStream(bytes.copyOfRange(offset.toInt(), bytes.size)),
                    rangeAccepted = true,
                )
            },
            openStream = { error("The existing partial must be resumed") },
        ).ensureAvailable()

        assertEquals(start.toLong(), requestedOffset)
        assertArrayEquals(bytes, File(directory, asset().name).readBytes())
        assertFalse(File(directory, "${asset().name}.part").exists())
    }

    @Test fun `unsafe filenames are rejected before opening stream`() {
        assertThrows(IllegalArgumentException::class.java) {
            DbnetModelStore(directory, listOf(asset().copy(name = "../outside"))) {
                error("must not open")
            }.ensureAvailable()
        }
    }

    @Test fun `pinned detector pair matches reviewed manifest`() {
        assertEquals(153_023_948L, DbnetModelStore.ASSETS.sumOf { it.size })
        assertEquals(2, DbnetModelStore.ASSETS.size)
        assertEquals(
            "f57bdbede7764a534c56e88be0269602259a7fcd47e54e8b7d954fd0fcc55c3d",
            DbnetModelStore.ASSETS.last().sha256,
        )
    }

    @Test fun `pinned inpainter pair matches reviewed manifest`() {
        assertEquals(2, DbnetModelStore.INPAINTER_ASSETS.size)
        assertEquals(33_810L + 11_366_088L, DbnetModelStore.INPAINTER_ASSETS.sumOf { it.size })
        assertEquals("mit_aot_fixed512.ncnn.param", DbnetModelStore.INPAINTER_ASSETS.first().name)
        assertEquals(
            "f21ef860d21a6cdf60dfb1742c08d1c0d98837bceeb2ee3fe9c2dbbeee7d32b5",
            DbnetModelStore.INPAINTER_ASSETS.first().sha256,
        )
        assertEquals("mit_aot_fixed512.ncnn.bin", DbnetModelStore.INPAINTER_ASSETS.last().name)
        assertEquals(
            "a52db45eafc1dd2aa4ce9a339c711917fa98fefb31ce4506d4c95e8b5e3560b6",
            DbnetModelStore.INPAINTER_ASSETS.last().sha256,
        )
    }
}
