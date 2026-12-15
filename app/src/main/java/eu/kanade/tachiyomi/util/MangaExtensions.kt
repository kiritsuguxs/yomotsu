package eu.kanade.tachiyomi.util

import eu.kanade.domain.manga.interactor.UpdateManga
import eu.kanade.domain.manga.model.toSManga
import eu.kanade.tachiyomi.data.cache.CoverCache
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.source.local.LocalAnimeSource
import tachiyomi.source.local.LocalNovelSource
import tachiyomi.source.local.image.LocalAnimeCoverManager
import tachiyomi.source.local.image.LocalCoverManager
import tachiyomi.source.local.isLocal
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.InputStream
import kotlin.time.Clock

fun Manga.removeCovers(coverCache: CoverCache = Injekt.get()): Manga {
    if (isLocal()) return this
    return if (coverCache.deleteFromCache(this, true) > 0) {
        copy(coverLastModified = Clock.System.now().toEpochMilliseconds())
    } else {
        this
    }
}

suspend fun Manga.editCover(
    coverManager: LocalCoverManager,
    stream: InputStream,
    updateManga: UpdateManga = Injekt.get(),
    coverCache: CoverCache = Injekt.get(),
) {
    if (!isLocal()) {
        coverCache.setCustomCoverToCache(this, stream)
        check(updateManga.awaitUpdateCoverLastModified(id))
        return
    }

    val file = when (source) {
        LocalAnimeSource.ID -> Injekt.get<LocalAnimeCoverManager>().update(url, stream)
        LocalNovelSource.ID -> LocalNovelSource(Injekt.get(), Injekt.get()).updateCover(url, stream)
        else -> coverManager.update(toSManga(), stream)
    }
    val update = MangaUpdate(
        id = id,
        thumbnailUrl = checkNotNull(file).uri.toString(),
        coverLastModified = Clock.System.now().toEpochMilliseconds(),
    )
    check(updateManga.await(update))
}
