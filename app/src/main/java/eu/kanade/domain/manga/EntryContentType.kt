package eu.kanade.domain.manga

import android.content.Context
import android.content.Intent
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.player.PlayerActivity
import eu.kanade.tachiyomi.ui.reader.NovelReaderActivity
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import tachiyomi.domain.merge.model.ContentType

internal fun resolveEntryContentType(source: Source?, storedType: ContentType?): ContentType = when {
    source is AnimeSource -> ContentType.ANIME
    source is INovelSource || source is eu.kanade.tachiyomi.novelsource.NovelSource -> ContentType.NOVEL
    storedType != null && storedType != ContentType.ALL -> storedType
    else -> ContentType.MANGA
}

internal fun createReaderIntent(
    context: Context,
    mangaId: Long,
    chapterId: Long,
    source: Source?,
    storedType: ContentType?,
): Intent = when (resolveEntryContentType(source, storedType)) {
    ContentType.ANIME -> PlayerActivity.newIntent(context, mangaId, chapterId)
    ContentType.NOVEL -> NovelReaderActivity.newIntent(context, mangaId, chapterId)
    ContentType.MANGA, ContentType.ALL -> ReaderActivity.newIntent(context, mangaId, chapterId)
}
