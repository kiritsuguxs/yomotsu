package eu.kanade.tachiyomi.data.telegram

internal object TelegramChapterIdentity {
    private val titleField = Regex("""(?im)^[ \t]*(?:📖[ \t]*)?(?:Obra|Title):[ \t]*(.*?)[ \t]*$""")
    private val chapterField = Regex("""(?im)^[ \t]*(?:📄[ \t]*)?(?:Cap[íi]tulo|Chapter):[ \t]*(.*?)[ \t]*$""")
    private val chapterPrefix = Regex("""(?i)^(?:cap[íi]tulo|chapter|cap\.?|ch\.?)\s*""")
    private val chapterNumber = Regex("""\d+(?:\.\d+)?""")
    private val extension = Regex("""(?i)\.(?:cbz|zip|txt)$""")

    fun matches(caption: String, filename: String, title: String, chapter: String, isNovel: Boolean): Boolean {
        val novelDocument = caption.contains("#YomotsuNovel", ignoreCase = true) || filename.endsWith(".txt", ignoreCase = true)
        if (novelDocument != isNovel) return false

        val savedTitle = titleField.find(caption)?.groupValues?.get(1)?.trim()
        val savedChapter = chapterField.find(caption)?.groupValues?.get(1)?.trim()
        if (savedTitle != null || savedChapter != null) {
            return savedTitle.equals(title.trim(), ignoreCase = true) &&
                savedChapter != null && sameChapter(savedChapter, chapter)
        }

        // Older uploads used two unlabeled lines. Match whole values, never substrings
        // in the synopsis or chapter prefixes such as 1 / 10 / 1.5.
        val lines = caption.lineSequence().map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
        if (lines.size >= 2 && lines[0].removePrefix("📖").trim().equals(title.trim(), ignoreCase = true)) {
            return sameChapter(lines[1].removePrefix("📄").trim(), chapter)
        }
        val stem = filename.replace(extension, "")
        val prefix = "${title.trim()} - "
        return stem.startsWith(prefix, ignoreCase = true) && sameChapter(stem.substring(prefix.length), chapter)
    }

    private fun sameChapter(left: String, right: String): Boolean {
        fun normalize(value: String): String {
            val clean = value.replace(extension, "").trim().replace(chapterPrefix, "").trim()
            if (!chapterNumber.matches(clean)) return clean
            val withoutZeros = clean.trimStart('0')
            return when {
                withoutZeros.isEmpty() -> "0"
                withoutZeros.startsWith('.') -> "0$withoutZeros"
                else -> withoutZeros
            }
        }
        val normalized = normalize(left)
        return normalized.isNotBlank() && normalized.equals(normalize(right), ignoreCase = true)
    }
}
