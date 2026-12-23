package eu.kanade.translation.live

import android.content.Context
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.recognizer.OcrEngineFactory
import eu.kanade.translation.recognizer.OcrEngineManager
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.OcrImage
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TextTranslators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.security.MessageDigest
import java.util.WeakHashMap
import kotlinx.coroutines.Dispatchers

/** Translates visible reader pages in the background and reuses results by image and pipeline hash. */
class LiveReaderTranslator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onPageTranslated: (ReaderPage) -> Unit,
) {
    private val preferences: TranslationPreferences = Injekt.get()
    private val sourceManager: SourceManager = Injekt.get()
    private val ocrManager = OcrEngineManager { type, language ->
        OcrEngineFactory.create(context, type, language)
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val _isActive = MutableStateFlow(false)
    val isActive: StateFlow<Boolean> = _isActive.asStateFlow()

    private var currentJob: Job? = null
    private var selectedPage: ReaderPage? = null
    private val liveOwnedPages = WeakHashMap<ReaderPage, PageTranslation>()
    private val cacheDir = File(context.filesDir, "live-translation-cache")
    private val imageTempDir = File(context.cacheDir, "live-translation-images")

    fun toggle(manga: Manga): Boolean {
        val enable = !_isActive.value
        _isActive.value = enable
        if (!enable) {
            currentJob?.cancel()
            currentJob = null
            liveOwnedPages.entries.toList().forEach { (page, translation) ->
                if (page.translation === translation) {
                    page.translation = null
                    onPageTranslated(page)
                }
            }
            liveOwnedPages.clear()
            return false
        }
        if (!LiveTranslateAvailability.canLiveTranslate(manga)) {
            _isActive.value = false
            return false
        }
        selectedPage?.let { onPageSelected(it, manga) }
        return true
    }

    fun onPageSelected(page: ReaderPage, manga: Manga) {
        if (!_isActive.value) return
        if (page.translation != null) {
            if (liveOwnedPages.containsKey(page)) onPageTranslated(page)
            return
        }
        if (selectedPage === page && currentJob?.isActive == true) return
        selectedPage = page
        currentJob?.cancel()
        currentJob = scope.launch {
            // A short debounce keeps page flings from starting OCR on pages the reader skipped.
            delay(PAGE_SETTLE_DELAY_MS)
            if (!_isActive.value || selectedPage !== page) return@launch
            translatePage(page, manga, notify = true)

            delay(PREFETCH_DELAY_MS)
            if (!_isActive.value || selectedPage !== page) return@launch
            val pages = page.chapter.pages.orEmpty()
            val index = pages.indexOfFirst { it === page }
            val next = pages.getOrNull(index + 1) ?: return@launch
            if (next.translation == null) translatePage(next, manga, notify = false)
        }
    }

    private suspend fun translatePage(page: ReaderPage, manga: Manga, notify: Boolean) {
        val stream = page.stream ?: return
        val imageFile = File.createTempFile("live-page-", ".img", imageTempDir.apply { mkdirs() })
        try {
            withContext(Dispatchers.IO) {
                stream().use { input ->
                    imageFile.outputStream().buffered().use { output -> input.copyTo(output) }
                }
            }
            val source = sourceManager.getOrStub(manga.source)
            val fromLang = TextRecognizerLanguage.fromPref(preferences.translateFromLanguage(), source.lang)
            val toLang = TextTranslatorLanguage.fromPref(preferences.translateToLanguage())
            val ocrType = OcrEngineType.fromPref(preferences.ocrEngine())
            val translatorType = TextTranslators.fromPref(preferences.translationEngine())
            val imageHash = sha256(imageFile)
            val cacheKey = sha256(
                listOf(imageHash, fromLang.code, toLang.code, ocrType.preferenceValue, translatorType.ordinal, PIPELINE_VERSION)
                    .joinToString("|").toByteArray(),
            )
            val cacheFile = File(cacheDir.apply { mkdirs() }, "$cacheKey.json")
            val cached = withContext(Dispatchers.IO) {
                if (cacheFile.isFile) runCatching {
                    json.decodeFromString(PageTranslation.serializer(), cacheFile.readText())
                }.getOrNull() else null
            }
            val translated = cached ?: translateImage(
                imageFile = imageFile,
                page = page,
                manga = manga,
                fromLang = fromLang,
                toLang = toLang,
                ocrType = ocrType,
                translatorType = translatorType,
            ) ?: return
            if (!_isActive.value || (notify && selectedPage !== page)) return
            page.translation = translated
            liveOwnedPages[page] = translated
            withContext(Dispatchers.IO) {
                val staging = File(cacheFile.parentFile, "${cacheFile.name}.tmp")
                staging.writeText(json.encodeToString(PageTranslation.serializer(), translated))
                if (!staging.renameTo(cacheFile)) {
                    staging.copyTo(cacheFile, overwrite = true)
                    staging.delete()
                }
                cacheDir.listFiles()?.filter { it.extension == "json" }
                    ?.sortedByDescending(File::lastModified)
                    ?.drop(MAX_CACHE_FILES)
                    ?.forEach(File::delete)
            }
            if (notify && page === selectedPage) onPageTranslated(page)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A bad page or provider response must not interrupt normal reading.
        } finally {
            imageFile.delete()
        }
    }

    private suspend fun translateImage(
        imageFile: File,
        page: ReaderPage,
        manga: Manga,
        fromLang: TextRecognizerLanguage,
        toLang: TextTranslatorLanguage,
        ocrType: OcrEngineType,
        translatorType: TextTranslators,
    ): PageTranslation? {
        val image = OcrImage(android.net.Uri.fromFile(imageFile)) { imageFile.inputStream() }
        val ocrPage = ocrManager.withEngine(ocrType, fromLang) { it.recognize(image) }
        val translation = PageTranslation(
            imgWidth = ocrPage.width.toFloat(),
            imgHeight = ocrPage.height.toFloat(),
            blocks = ocrPage.blocks.map { block ->
                TranslationBlock(
                    text = block.text,
                    width = block.width,
                    height = block.height,
                    x = block.x,
                    y = block.y,
                    symHeight = block.symbolHeight,
                    symWidth = block.symbolWidth,
                    angle = block.angle,
                )
            }.toMutableList(),
        )
        if (translation.blocks.isEmpty()) return translation

        val translatedPages = mutableMapOf(page.index.toString() to translation)
        val translator = translatorType.build(preferences, fromLang, toLang)
        try {
            translator.translate(
                translatedPages,
                ComicTranslationContext(mangaTitle = manga.title, chapterName = page.chapter.chapter.name),
            )
        } finally {
            translator.close()
        }
        return translation
    }

    private fun sha256(file: File): String = file.inputStream().use { input ->
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

    fun close() {
        currentJob?.cancel()
        currentJob = null
        _isActive.value = false
    }

    companion object {
        private const val PAGE_SETTLE_DELAY_MS = 220L
        private const val PREFETCH_DELAY_MS = 800L
        private const val MAX_CACHE_FILES = 120
        private const val PIPELINE_VERSION = 1
    }
}
