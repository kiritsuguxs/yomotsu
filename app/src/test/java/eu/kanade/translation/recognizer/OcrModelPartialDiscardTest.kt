package eu.kanade.translation.recognizer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class OcrModelPartialDiscardTest {

    @TempDir
    lateinit var tempDir: File

    @Test
    fun `resolvePackState marks partially installed multi-asset pack as PAUSED`() {
        assertEquals(
            ModelPackState.PAUSED,
            resolvePackState(isDownloading = false, allPresent = false, localBytes = 5_000_000L),
        )
        assertEquals(
            ModelPackState.NOT_INSTALLED,
            resolvePackState(isDownloading = false, allPresent = false, localBytes = 0L),
        )
        assertEquals(
            ModelPackState.INSTALLED,
            resolvePackState(isDownloading = false, allPresent = true, localBytes = 10_000_000L),
        )
        assertEquals(
            ModelPackState.DOWNLOADING,
            resolvePackState(isDownloading = true, allPresent = false, localBytes = 5_000_000L),
        )
    }

    @Test
    fun `deleteFilesInDirectory deletes only files inside target pack folder`() {
        val packDir = File(tempDir, "pack_a").apply { mkdirs() }
        val otherDir = File(tempDir, "pack_b").apply { mkdirs() }
        val assetA = File(packDir, "model.onnx").apply { writeText("data") }
        val partA = File(packDir, "weights.onnx.part").apply { writeText("part") }
        val assetB = File(otherDir, "other.onnx").apply { writeText("keep") }

        deleteFilesInDirectory(packDir)

        assertFalse(assetA.exists())
        assertFalse(partA.exists())
        assertTrue(assetB.exists())
    }
}
