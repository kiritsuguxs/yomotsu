package eu.kanade.domain.manga

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.merge.model.ContentType

class EntryContentTypeTest {
    @Test
    fun `uninstalled extension preserves each stored media type`() {
        for (type in listOf(ContentType.MANGA, ContentType.NOVEL, ContentType.ANIME)) {
            assertEquals(type, resolveEntryContentType(source = null, storedType = type))
        }
    }

    @Test
    fun `old entries without a stored type keep the manga fallback`() {
        assertEquals(ContentType.MANGA, resolveEntryContentType(source = null, storedType = null))
        assertEquals(ContentType.MANGA, resolveEntryContentType(source = null, storedType = ContentType.ALL))
    }
}
