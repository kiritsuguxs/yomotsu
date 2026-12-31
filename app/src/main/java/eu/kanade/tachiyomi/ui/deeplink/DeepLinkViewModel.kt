package eu.kanade.tachiyomi.ui.deeplink

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.ResolvableSource
import eu.kanade.tachiyomi.source.online.UriType
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.plus
import logcat.LogPriority
import mihon.core.viewmodel.StateViewModel
import mihon.domain.manga.model.toDomainManga
import mihon.domain.source.interactor.UpdateMangaFromRemote
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.interactor.GetChapterByUrlAndMangaId
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.NoChaptersException
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class DeepLinkViewModel(
    query: String,
    private val sourceManager: SourceManager = Injekt.get(),
    private val networkToLocalManga: NetworkToLocalManga = Injekt.get(),
    private val getChapterByUrlAndMangaId: GetChapterByUrlAndMangaId = Injekt.get(),
    private val updateMangaFromRemote: UpdateMangaFromRemote = Injekt.get(),
    private val contextProvider: () -> Application = { Injekt.get() },
) : StateViewModel<DeepLinkViewModel.State>(State.Loading) {

    companion object {
        val QUERY_KEY = CreationExtras.Key<String>()

        val Factory = viewModelFactory {
            initializer {
                DeepLinkViewModel(
                    query = get(QUERY_KEY)!!,
                )
            }
        }
    }

    // The extension resolves the link, usually over the network. A failure there (offline, a page that changed, an
    // Error such as TODO()) would crash the app from this coroutine, so it falls back to a global search for the link,
    // as for a link no source recognizes.
    private val resolveFailed = CoroutineExceptionHandler { _, e ->
        logcat(LogPriority.ERROR, e) { "Failed to resolve a deep link" }
        mutableState.update { State.NoResults }
    }

    init {
        val scope = viewModelScope
        val resolve = (scope + resolveFailed).launchIO {
            val source = sourceManager.getAll()
                .filterIsInstance<ResolvableSource>()
                .firstOrNull { it.getUriType(query) != UriType.Unknown }

            val manga = source?.getManga(query)?.let {
                networkToLocalManga(it.toDomainManga(source.id))
            }

            // The title already resolved and is saved, so a failure finding the chapter opens the title, with the error
            // in a toast, instead of falling back to a global search through resolveFailed
            val chapter = try {
                if (source?.getUriType(query) == UriType.Chapter && manga != null) {
                    source.getChapter(query)?.let { getChapterFromSChapter(it, manga) }
                } else {
                    null
                }
            } catch (e: Throwable) {
                // Rethrows only this coroutine's own cancellation: a CancellationException from the extension (its
                // own timeout) is a failure like any other
                ensureActive()
                this@DeepLinkViewModel.logcat(LogPriority.ERROR, e) { "Failed to resolve the chapter of a deep link" }
                val context = contextProvider()
                // NoChaptersException, from an empty chapter list, has no message of its own
                val message = if (e is NoChaptersException) {
                    context.stringResource(MR.strings.no_chapters_error)
                } else {
                    with(context) { e.formattedMessage }
                }
                withUIContext { context.toast(message) }
                null
            }

            mutableState.update {
                if (manga == null) {
                    State.NoResults
                } else {
                    if (chapter == null) {
                        State.Result(manga)
                    } else {
                        State.Result(manga, chapter.id)
                    }
                }
            }
        }

        // A CancellationException the extension throws itself (its own timeout) ends the resolve as cancelled, which
        // skips resolveFailed and left the screen loading: fall back to the global search for it too
        resolve.invokeOnCompletion { cause ->
            if (cause is CancellationException && scope.isActive) {
                logcat(LogPriority.ERROR, cause) { "Failed to resolve a deep link" }
                mutableState.update { if (it == State.Loading) State.NoResults else it }
            }
        }
    }

    private suspend fun getChapterFromSChapter(sChapter: SChapter, manga: Manga): Chapter? {
        val localChapter = getChapterByUrlAndMangaId.await(sChapter.url, manga.id)

        return localChapter
            ?: updateMangaFromRemote(manga, fetchChapters = true)
                // Thrown to the catch in init, which shows the error in a toast and opens the title: the title screen
                // only fetches the chapters again, and shows its own error, when the library has none of them
                .getOrThrow()
                .newChapters
                .find { it.url == sChapter.url }
    }

    sealed interface State {
        @Immutable
        data object Loading : State

        @Immutable
        data object NoResults : State

        @Immutable
        data class Result(val manga: Manga, val chapterId: Long? = null) : State
    }
}
