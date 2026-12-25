package eu.kanade.tachiyomi.extension.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExtensionLoaderTest {

    @Test
    fun `startup parses each private archive once and retains version candidates`() {
        var reads = 0
        val shared = sequenceOf("a:1", "b:2", "c:3")
        val local = sequenceOf("a:2", "d:1", "b:1").onEach { reads++ }
        val candidates = ExtensionLoader.extensionCandidates(shared, local) { it.substringBefore(':') }
        assertEquals(3, reads)
        assertEquals(listOf("a:1" to "a:2", "b:2" to "b:1", "c:3" to null, "d:1" to "d:1"), candidates)
    }

    @Test
    fun `ambiguous private copies keep the first candidate without overriding a shared one`() {
        val candidates = ExtensionLoader.extensionCandidates(
            sequenceOf("a:1"),
            sequenceOf("a:2", "a:3", "b:1", "b:2"),
        ) { it.substringBefore(':') }
        assertEquals(listOf("a:1" to null, "b:1" to null), candidates)
    }

    @Test
    fun `isContentWarningNsfw treats unspecified and safe content warnings as non-nsfw`() {
        assertFalse(ExtensionLoader.isContentWarningNsfw(contentWarning = 0, legacyNsfw = 0))
        assertFalse(ExtensionLoader.isContentWarningNsfw(contentWarning = 1, legacyNsfw = 0))
    }

    @Test
    fun `isContentWarningNsfw treats mixed, nsfw, and legacy nsfw flags as nsfw`() {
        assertTrue(ExtensionLoader.isContentWarningNsfw(contentWarning = 2, legacyNsfw = 0))
        assertTrue(ExtensionLoader.isContentWarningNsfw(contentWarning = 3, legacyNsfw = 0))
        assertTrue(ExtensionLoader.isContentWarningNsfw(contentWarning = 0, legacyNsfw = 1))
        assertTrue(ExtensionLoader.isContentWarningNsfw(contentWarning = 1, legacyNsfw = 1))
    }
}
