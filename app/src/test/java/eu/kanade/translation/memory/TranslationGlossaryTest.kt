package eu.kanade.translation.memory

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TranslationGlossaryTest {

    @Test
    fun `protected names survive an engine changing token spacing`() {
        val entries = listOf(
            TranslationMemoryEntry(
                source = "Sung Jin-Woo",
                target = "Sung Jin-Woo",
                type = TranslationMemoryEntryType.NAME,
                isProtected = true,
            ),
        )
        val prepared = TranslationGlossary.prepare("Lord Sung Jin-Woo arrived.", entries)
        val spacedToken = prepared.protectedTerms.single().token.toCharArray().joinToString(" ")

        assertFalse(prepared.textForTranslation.contains("Sung Jin-Woo"))
        assertEquals(
            "O senhor Sung Jin-Woo chegou.",
            TranslationGlossary.resolve(prepared, "O senhor $spacedToken chegou.", entries),
        )
    }

    @Test
    fun `manga title is protected inside dialogue without a saved glossary entry`() {
        val title = "The Girl Who's Bad at Expressing Herself"
        val prepared = TranslationGlossary.prepare(
            sourceText = "$title is reading.",
            entries = emptyList(),
            mangaTitle = title,
        )
        val token = prepared.protectedTerms.single().token

        assertFalse(prepared.textForTranslation.contains(title))
        assertEquals(
            "$title está lendo.",
            TranslationGlossary.resolve(
                prepared,
                "$token está lendo.",
                emptyList(),
            ),
        )
        assertEquals(
            title,
            TranslationGlossary.exactTranslation(title, emptyList(), title),
        )
    }

    @Test
    fun `explicit exact glossary translation takes precedence over manga title`() {
        val title = "The Girl Who's Bad at Expressing Herself"
        val entries = listOf(
            TranslationMemoryEntry(
                source = title,
                target = "A Garota que Não Sabe se Expressar",
                type = TranslationMemoryEntryType.TITLE,
                isProtected = true,
            ),
        )

        assertEquals(
            "A Garota que Não Sabe se Expressar",
            TranslationGlossary.exactTranslation(title, entries, title),
        )
    }

    @Test
    fun `multiple protected titles and techniques are restored together`() {
        val entries = listOf(
            TranslationMemoryEntry(
                "Shadow Monarch",
                "Monarca das Sombras",
                TranslationMemoryEntryType.TITLE,
                isProtected = true,
            ),
            TranslationMemoryEntry(
                "Bloodlust",
                "Sede de Sangue",
                TranslationMemoryEntryType.TECHNIQUE,
                isProtected = true,
            ),
        )
        val prepared = TranslationGlossary.prepare("The Shadow Monarch used Bloodlust.", entries)
        val translated = "O ${prepared.protectedTerms[0].token} usou ${prepared.protectedTerms[1].token}."

        assertEquals(
            "O Monarca das Sombras usou Sede de Sangue.",
            TranslationGlossary.resolve(prepared, translated, entries),
        )
    }

    @Test
    fun `manual correction wins for the same complete speech even after punctuation changes`() {
        val correction = TranslationMemoryEntry(
            source = "I will protect you!",
            target = "Eu vou proteger você!",
            type = TranslationMemoryEntryType.MANUAL_CORRECTION,
            isProtected = true,
        )

        assertEquals(
            "Eu vou proteger você!",
            TranslationGlossary.apply("I WILL PROTECT YOU?", "", listOf(correction)),
        )
        assertEquals(
            "Ele prometeu proteger você.",
            TranslationGlossary.apply(
                "He said: I will protect you!",
                "Ele prometeu proteger você.",
                listOf(correction),
            ),
        )
    }

    @Test
    fun `prompt identifies entry types and excludes learned complete lines`() {
        val instructions = TranslationGlossary.instructions(
            listOf(
                TranslationMemoryEntry(
                    "Ashborn",
                    "Ashborn",
                    TranslationMemoryEntryType.NAME,
                    isProtected = true,
                ),
                TranslationMemoryEntry(
                    "Arise",
                    "Erga-se",
                    TranslationMemoryEntryType.TECHNIQUE,
                ),
                TranslationMemoryEntry(
                    "A full sentence",
                    "Uma frase completa",
                    TranslationMemoryEntryType.MANUAL_CORRECTION,
                    isProtected = true,
                ),
            ),
        )

        assertTrue(instructions.contains("[NOME PROTEGIDO] Ashborn => Ashborn"))
        assertTrue(instructions.contains("[TÉCNICA] Arise => Erga-se"))
        assertFalse(instructions.contains("A full sentence"))
    }

    @Test
    fun `prompt filters large glossary to entries relevant to current page text`() {
        val entries = GlossaryPresets.getEntries(GlossaryPresetType.MANHWA)
        val instructions = TranslationGlossary.instructions(
            entries = entries,
            relevantText = "The Grand Duke of the North met the Villainess at the Tea Party.",
        )

        assertTrue(instructions.contains("Grand Duke => Grão-Duque"))
        assertTrue(instructions.contains("Villainess => Vilã"))
        assertTrue(instructions.contains("Tea Party => Festa do Chá"))
        assertFalse(instructions.contains("Shadow Monarch"))
        assertFalse(instructions.contains("Mount Hua Sect"))
    }

    @Test
    fun `hangul and japanese protected names match even when attached to particles`() {
        val entries = listOf(
            TranslationMemoryEntry(
                source = "성진우",
                target = "Sung Jin-Woo",
                type = TranslationMemoryEntryType.NAME,
                isProtected = true,
            ),
            TranslationMemoryEntry(
                source = "ナルト",
                target = "Naruto",
                type = TranslationMemoryEntryType.NAME,
                isProtected = true,
            ),
        )
        val koreanPrepared = TranslationGlossary.prepare("성진우는 강하다.", entries)
        assertEquals(1, koreanPrepared.protectedTerms.size)
        assertEquals(
            "Sung Jin-Woo é forte.",
            TranslationGlossary.resolve(
                koreanPrepared,
                "${koreanPrepared.protectedTerms.single().token} é forte.",
                entries,
            ),
        )

        val japanesePrepared = TranslationGlossary.prepare("ナルトが来た！", entries)
        assertEquals(1, japanesePrepared.protectedTerms.size)
        assertEquals(
            "Naruto chegou!",
            TranslationGlossary.resolve(
                japanesePrepared,
                "${japanesePrepared.protectedTerms.single().token} chegou!",
                entries,
            ),
        )
    }
}
