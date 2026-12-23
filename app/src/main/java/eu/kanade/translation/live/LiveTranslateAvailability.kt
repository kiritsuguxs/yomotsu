package eu.kanade.translation.live

import eu.kanade.tachiyomi.novelsource.NovelSource
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.TextTranslatorLanguage
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

object LiveTranslateAvailability {
    fun canLiveTranslate(manga: Manga): Boolean = runCatching {
        val source = Injekt.get<SourceManager>().getOrStub(manga.source)
        if (source is INovelSource || source is NovelSource) return@runCatching false
        val preferences = Injekt.get<TranslationPreferences>()
        val from = TextRecognizerLanguage.fromPref(preferences.translateFromLanguage(), source.lang).code
        val to = TextTranslatorLanguage.fromPref(preferences.translateToLanguage()).code
        !from.equals(to, ignoreCase = true)
    }.getOrDefault(false)
}
