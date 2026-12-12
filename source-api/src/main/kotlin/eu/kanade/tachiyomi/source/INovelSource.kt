package eu.kanade.tachiyomi.source

/**
 * Marker interface for Novel sources.
 * Any source implementing this will be treated as a Novel source by the UI
 * (e.g., hidden from Manga source lists, opens NovelReader instead of MangaReader).
 */
interface INovelSource : Source {
    /** Returns the text content of a chapter without routing it through image pages. */
    suspend fun getChapterText(mangaUrl: String, chapterUrl: String): String =
        throw UnsupportedOperationException("This novel source does not provide chapter text")
}
