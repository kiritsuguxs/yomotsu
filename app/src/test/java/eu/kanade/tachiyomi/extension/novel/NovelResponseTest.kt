package eu.kanade.tachiyomi.extension.novel

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NovelResponseTest {
    @Test
    fun `supports plain and wrapped chapters without converting metadata to text`() {
        assertEquals("a", novelChapterContent(Json.parseToJsonElement("\"a\"")))
        assertEquals("b", novelChapterContent(Json.parseToJsonElement("""{"content":null,"html":"b"}""")))
        assertEquals("", novelChapterContent(Json.parseToJsonElement("""{"error":"offline"}""")))
    }

    @Test
    fun `supports lists and paginated results`() {
        val expected = Json.parseToJsonElement("""[{"path":"/one"}]""")
        assertEquals(expected, novelResults(expected))
        assertEquals(expected, novelResults(Json.parseToJsonElement("""{"results":$expected,"hasNextPage":false}""")))
        assertEquals(0, novelResults(Json.parseToJsonElement("null")).size)
    }
}
