package eu.kanade.tachiyomi.source

import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.novelsource.online.NovelHttpSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.online.HttpSource
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.source.model.StubSource
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

fun Source.getNameForMangaInfo(): String {
    val preferences = Injekt.get<SourcePreferences>()
    val enabledLanguages = preferences.enabledLanguages.get()
        .filterNot { it in listOf("all", "other") }
    val hasOneActiveLanguages = enabledLanguages.size == 1
    val isInEnabledLanguages = lang in enabledLanguages
    return when {
        // For edge cases where user disables a source they got manga of in their library.
        hasOneActiveLanguages && !isInEnabledLanguages -> toString()
        // Hide the language tag when only one language is used.
        hasOneActiveLanguages && isInEnabledLanguages -> name
        else -> toString()
    }
}

fun Source.isLocalOrStub(): Boolean = isLocal() || this is StubSource

/**
 * The source's filters, or none when the extension fails to build them, which would otherwise crash browsing the
 * source. Throwable, not Exception, so an Error (TODO(), a class missing from the app) is caught too.
 */
fun Source.getFilterListOrEmpty(): FilterList = try {
    getFilterList()
} catch (e: Throwable) {
    logcat(LogPriority.ERROR, e) { "Failed to get the filters of $name ($lang, $id)" }
    FilterList()
}

/**
 * The anime source's filters, or none when the extension fails to build them.
 */
fun AnimeCatalogueSource.getAnimeFilterListOrEmpty(): AnimeFilterList = try {
    getFilterList()
} catch (e: Throwable) {
    logcat(LogPriority.ERROR, e) { "Failed to get the anime filters of $name ($lang, $id)" }
    AnimeFilterList()
}

/**
 * The source's [HttpSource.baseUrl], or null when the extension fails to give it, which would otherwise crash the
 * screen reading it. Throwable, not Exception, so an Error (TODO(), a class missing from the app) is caught too.
 */
fun HttpSource.baseUrlOrNull(): String? = try {
    baseUrl
} catch (e: Throwable) {
    logcat(LogPriority.ERROR, e) { "Failed to get the URL of $name ($lang, $id)" }
    null
}

/** The source's [HttpSource.getHomeUrl], or null when the extension fails to give it, like [baseUrlOrNull]. */
fun HttpSource.getHomeUrlOrNull(): String? = try {
    getHomeUrl()
} catch (e: Throwable) {
    logcat(LogPriority.ERROR, e) { "Failed to get the home page URL of $name ($lang, $id)" }
    null
}

/** Safe wrapper around [AnimeHttpSource.baseUrl] for broken/outdated anime extensions. */
fun AnimeHttpSource.baseUrlOrNull(): String? = try {
    baseUrl
} catch (e: Throwable) {
    logcat(LogPriority.ERROR, e) { "Failed to get the URL of $name ($lang, $id)" }
    null
}

/** Safe wrapper around [NovelHttpSource.baseUrl] for novel sources. */
fun NovelHttpSource.baseUrlOrNull(): String? = try {
    baseUrl
} catch (e: Throwable) {
    logcat(LogPriority.ERROR, e) { "Failed to get the URL of $name ($lang, $id)" }
    null
}
