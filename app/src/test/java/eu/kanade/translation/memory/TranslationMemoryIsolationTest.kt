package eu.kanade.translation.memory

import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.TextTranslatorLanguage
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

class TranslationMemoryIsolationTest {

    private class LocalMapStore {
        private val values = mutableMapOf<String, Any>()
        val store: PreferenceStore = mockk {
            every { getStringSet(any(), any()) } answers { pref(firstArg(), secondArg()) }
            every { getLong(any(), any()) } answers { pref(firstArg(), secondArg()) }
        }

        private fun <T : Any> pref(key: String, defaultValue: T): Preference<T> = object : Preference<T> {
            override fun key(): String = key
            @Suppress("UNCHECKED_CAST")
            override fun get(): T = values[key] as? T ?: defaultValue
            override fun set(value: T) {
                values[key] = value
            }
            override fun isSet(): Boolean = key in values
            override fun delete() {
                values.remove(key)
            }
            override fun defaultValue(): T = defaultValue
            override fun changes(): Flow<T> = flowOf(get())
            override fun stateIn(scope: CoroutineScope): StateFlow<T> = MutableStateFlow(get())
        }
    }

    @BeforeEach
    fun clearCaches() {
        TranslationMemory.clearInMemoryCache()
        TranslationCache.clearInMemoryCache()
    }

    @Test
    fun `homonymous works with distinct workKeys remain isolated`() {
        val prefs = LocalMapStore().store
        val workA = ComicTranslationContext(
            mangaTitle = "Same Title",
            chapterName = "Ch 1",
            targetLanguage = "pt",
            workKey = ComicTranslationContext.workKeyFor(sourceId = 1L, mangaId = 10L),
        )
        val workB = ComicTranslationContext(
            mangaTitle = "Same Title",
            chapterName = "Ch 1",
            targetLanguage = "pt",
            workKey = ComicTranslationContext.workKeyFor(sourceId = 2L, mangaId = 20L),
        )

        TranslationMemory.remember(workA, "Mana", "Energia A", preferenceStore = prefs)
        TranslationMemory.remember(workB, "Mana", "Energia B", preferenceStore = prefs)

        assertEquals("Energia A", TranslationMemory.glossaryEntries(workA, prefs).single().target)
        assertEquals("Energia B", TranslationMemory.glossaryEntries(workB, prefs).single().target)
    }

    @Test
    fun `same workKey with different target languages remains isolated`() {
        val prefs = LocalMapStore().store
        val pt = ComicTranslationContext(
            mangaTitle = "Hero",
            chapterName = "Ch 1",
            targetLanguage = "pt",
            workKey = ComicTranslationContext.workKeyFor(1L, 99L),
        )
        val es = pt.copy(targetLanguage = "es")

        TranslationMemory.remember(pt, "Sword", "Espada", preferenceStore = prefs)
        TranslationMemory.remember(es, "Sword", "Espada ES", preferenceStore = prefs)

        assertEquals("Espada", TranslationMemory.glossaryEntries(pt, prefs).single().target)
        assertEquals("Espada ES", TranslationMemory.glossaryEntries(es, prefs).single().target)

        TranslationCache.put(pt, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE, "Hello", "Olá", prefs)
        assertEquals("Olá", TranslationCache.get(pt, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE, "Hello", prefs))
        assertNull(TranslationCache.get(es, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE, "Hello", prefs))
    }

    @Test
    fun `copyEntriesToScope copies glossary terms between merged sources`() {
        val prefs = LocalMapStore().store
        val from = ComicTranslationContext("Work", "", targetLanguage = "pt", workKey = "s1_m1")
        val to = ComicTranslationContext("Work", "", targetLanguage = "pt", workKey = "s2_m2")

        TranslationMemory.remember(from, "Guild", "Guilda", preferenceStore = prefs)
        TranslationMemory.rememberCorrection(from, "Raw line", "Linha corrigida", preferenceStore = prefs)

        val copied = TranslationMemory.copyEntriesToScope(from, to, merge = true, preferenceStore = prefs)
        assertEquals(1, copied)
        assertEquals("Guilda", TranslationMemory.glossaryEntries(to, prefs).single().target)
        assertTrue(TranslationMemory.correctionEntries(to, prefs).isEmpty())
    }
}
