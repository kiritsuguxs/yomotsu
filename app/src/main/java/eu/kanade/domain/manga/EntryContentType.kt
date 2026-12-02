package eu.kanade.domain.manga

import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.source.Source
import tachiyomi.domain.merge.model.ContentType

internal fun resolveEntryContentType(source: Source?, storedType: ContentType?): ContentType = when {
    source is AnimeSource -> ContentType.ANIME
    source is INovelSource || source is eu.kanade.tachiyomi.novelsource.NovelSource -> ContentType.NOVEL
    storedType != null && storedType != ContentType.ALL -> storedType
    else -> ContentType.MANGA
}
