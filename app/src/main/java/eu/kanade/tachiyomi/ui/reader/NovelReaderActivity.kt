package eu.kanade.tachiyomi.ui.reader

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import eu.kanade.tachiyomi.extension.novel.tts.NovelAudioPlayer
import eu.kanade.tachiyomi.extension.novel.tts.NovelTtsVoice
import androidx.lifecycle.lifecycleScope
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.DisposableEffect
import eu.kanade.tachiyomi.util.system.toast
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.icerock.moko.resources.StringResource
import org.jsoup.parser.Parser
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.i18n.stringResource
import androidx.core.view.WindowInsetsControllerCompat
import eu.kanade.tachiyomi.extension.novel.NovelSourceWrapper
import eu.kanade.tachiyomi.extension.novel.download.NovelDownloadManager
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslator
import eu.kanade.tachiyomi.extension.novel.tts.NovelTtsChunk
import eu.kanade.tachiyomi.extension.novel.tts.NovelTtsChunkPlanner
import eu.kanade.tachiyomi.extension.novel.tts.NovelTtsEntryDescriptor
import eu.kanade.tachiyomi.extension.novel.tts.NovelTtsStartTarget
import eu.kanade.tachiyomi.extension.novel.tts.PausedTtsResumeKey
import eu.kanade.tachiyomi.extension.novel.tts.VisibleListItemSnapshot
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.chapter.interactor.UpdateChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.model.ChapterUpdate
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import tachiyomi.domain.history.interactor.UpsertHistory
import tachiyomi.domain.history.model.HistoryUpdate
import eu.kanade.domain.track.interactor.TrackChapter
import android.app.Application
import android.os.PowerManager
import android.view.KeyEvent
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Switch
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import coil3.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import logcat.LogPriority
import org.jsoup.Jsoup
import tachiyomi.core.common.util.system.logcat
import java.net.URI
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

class NovelReaderActivity : ComponentActivity() {

    private val exitSaveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val volumeScrollChannel = Channel<Int>(Channel.BUFFERED)
    private var volumeKeysScrollEnabled: Boolean = false

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (volumeKeysScrollEnabled) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    volumeScrollChannel.trySend(-1)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    volumeScrollChannel.trySend(1)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private val NOVEL_HTML_TAG_REGEX = Regex(
            "(?i)<\\s*/?\\s*(p|div|br|span|img|a|b|strong|i|em|u|s|hr|h[1-6]|ul|ol|li|blockquote|" +
                "table|thead|tbody|tr|td|th|section|article|main|figure|figcaption|script|style|" +
                "noscript|iframe|nav|header|footer|aside|ruby|rt|rp|sup|sub|font|center|pre|code|" +
                "small|big|dl|dt|dd)\\b[^>]*>",
        )

        // Only allow web URLs and small, image-typed inline data URIs. This keeps
        // arbitrary/oversized data payloads out of the reader's image pipeline.
        private const val MAX_INLINE_IMAGE_BASE64_CHARS = 4 * 1024 * 1024

        private val ALLOWED_INLINE_IMAGE_PREFIXES = listOf(
            "data:image/png;base64,",
            "data:image/jpeg;base64,",
            "data:image/jpg;base64,",
            "data:image/gif;base64,",
            "data:image/webp;base64,",
        )

        fun isAllowedNovelImageSource(src: String): Boolean {
            if (src.startsWith("data:", ignoreCase = true)) {
                val lower = src.lowercase()
                if (ALLOWED_INLINE_IMAGE_PREFIXES.none { lower.startsWith(it) }) return false
                val comma = src.indexOf(',')
                if (comma < 0) return false
                return src.length - comma - 1 <= MAX_INLINE_IMAGE_BASE64_CHARS
            }
            return src.startsWith("http://", ignoreCase = true) ||
                src.startsWith("https://", ignoreCase = true)
        }

        fun newIntent(context: Context, mangaId: Long, chapterId: Long): Intent {
            return Intent(context, NovelReaderActivity::class.java).apply {
                putExtra("manga_id", mangaId)
                putExtra("chapter_id", chapterId)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }
    }

    class ChapterItemState(
        chapter: Chapter,
        originalText: String? = null,
        translatedText: String? = null,
        isLoading: Boolean = true,
        isTranslating: Boolean = false,
        error: String? = null,
    ) {
        var chapter by mutableStateOf(chapter)
        var originalText by mutableStateOf(originalText)
        var translatedText by mutableStateOf(translatedText)
        var originalBlocks by mutableStateOf<List<String>>(emptyList())
        var translatedBlocks by mutableStateOf<List<String>>(emptyList())
        var isLoading by mutableStateOf(isLoading)
        var isTranslating by mutableStateOf(isTranslating)
        var error by mutableStateOf(error)
    }

    sealed interface NovelRenderEntry {
        val key: String
        val contentType: String
        val chapterIndex: Int
        val chapterState: ChapterItemState

        data class Header(
            override val key: String,
            override val chapterIndex: Int,
            override val chapterState: ChapterItemState,
            val showTopDivider: Boolean,
        ) : NovelRenderEntry {
            override val contentType: String get() = "header"
        }

        data class Status(
            override val key: String,
            override val chapterIndex: Int,
            override val chapterState: ChapterItemState,
        ) : NovelRenderEntry {
            override val contentType: String get() = "status"
        }

        data class Block(
            override val key: String,
            override val chapterIndex: Int,
            override val chapterState: ChapterItemState,
            val blockIndex: Int,
            val totalBlocks: Int,
            val text: String,
            val isImage: Boolean,
        ) : NovelRenderEntry {
            override val contentType: String get() = if (isImage) "image_block" else "text_block"
        }
    }

    private fun splitNovelBlocks(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return text.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
    }

    enum class ReaderTheme(val title: StringResource, val bg: Color, val text: Color) {
        DEFAULT(ATMR.strings.novel_theme_system, Color.Unspecified, Color.Unspecified),
        LIGHT(ATMR.strings.novel_theme_light, Color(0xFFFFFFFF), Color(0xFF1C1B1F)),
        SEPIA(ATMR.strings.novel_theme_sepia, Color(0xFFFBF0D9), Color(0xFF4A3525)),
        AMOLED(ATMR.strings.novel_theme_amoled, Color(0xFF000000), Color(0xFFDCDCDC)),
    }

    enum class NovelFontFamily(val label: StringResource, val family: FontFamily) {
        SANS(ATMR.strings.novel_font_sans, FontFamily.SansSerif),
        SERIF(ATMR.strings.novel_font_serif, FontFamily.Serif),
        MONO(ATMR.strings.novel_font_monospace, FontFamily.Monospace),
    }

    private fun formatNovelText(raw: String, baseUrl: String? = null): String {
        if (raw.isBlank()) return ""
        val withoutBreaks = if (NOVEL_HTML_TAG_REGEX.containsMatchIn(raw)) {
            val withImageTokens = runCatching {
                val doc = if (baseUrl != null) Jsoup.parse(raw, baseUrl) else Jsoup.parse(raw)
                doc.outputSettings().prettyPrint(false)
                doc.select(
                    "script, style, noscript, iframe, nav, header, footer, svg, canvas, " +
                        "form, button, input, select, textarea, aside, .ads, .ad, .advertisement, " +
                        "[style*='display:none'], [style*='display: none'], [hidden]",
                ).remove()
                doc.select("img").forEach { img ->
                    val rawSrc = img.attr("abs:src").ifBlank {
                        img.attr("src").ifBlank {
                            img.attr("data-src").ifBlank { img.attr("data-original") }
                        }
                    }.trim()
                    if (rawSrc.isNotBlank()) {
                        val resolved = if (baseUrl != null && !rawSrc.startsWith("http", ignoreCase = true) && !rawSrc.startsWith("data:image/", ignoreCase = true)) {
                            runCatching { URI(baseUrl).resolve(rawSrc).toString() }.getOrDefault(rawSrc)
                        } else {
                            rawSrc
                        }
                        if (isAllowedNovelImageSource(resolved)) {
                            img.before("\n\n[[IMG:$resolved]]\n\n")
                        }
                    }
                    img.remove()
                }
                doc.body().html()
            }.getOrDefault(raw)

            withImageTokens
                .replace(Regex("(?i)<br\\s*/?>"), "\n")
                .replace(Regex("(?i)</(p|div|h[1-6]|li|blockquote|tr|section|article|pre|figure|figcaption)>"), "\n\n")
                .replace(Regex("(?i)<hr\\s*/?>"), "\n\n* * *\n\n")
                .replace(Regex("(?i)<(p|div)[^>]*>"), "")
                .replace(Regex("<[^>]+>"), "")
        } else {
            raw
        }

        val unescaped = runCatching {
            Parser.unescapeEntities(withoutBreaks, false)
        }.getOrElse {
            withoutBreaks
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }

        return unescaped
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ')
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
            .trim()
    }

    private data class PausedTtsSession(
        val resumeKey: PausedTtsResumeKey,
        val chunks: List<NovelTtsChunk>,
        val pausedChunkIndex: Int,
    )

    private var audioPlayer: NovelAudioPlayer? = null

    override fun onDestroy() {
        audioPlayer?.release()
        audioPlayer = null
        super.onDestroy()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        audioPlayer = NovelAudioPlayer(this, lifecycleScope).apply {
            onError = { msg -> runOnUiThread { toast(msg) } }
        }


        val mangaId = intent.getLongExtra("manga_id", -1L)
        val initialChapterId = intent.getLongExtra("chapter_id", -1L)

        val getManga: GetManga = Injekt.get()
        val getChapter: GetChapter = Injekt.get()
        val getChaptersByMangaId: GetChaptersByMangaId = Injekt.get()
        val updateChapter: UpdateChapter = Injekt.get()
        val sourceManager: SourceManager = Injekt.get()
        val translationPreferences: TranslationPreferences = Injekt.get()
        val readerPreferences: ReaderPreferences = Injekt.get()
        val upsertHistory: UpsertHistory = Injekt.get()
        val trackChapter: TrackChapter = Injekt.get()
        val downloadPreferences: tachiyomi.domain.download.service.DownloadPreferences = Injekt.get()
        val mergedChapterProvider: eu.kanade.domain.manga.MergedChapterProvider = Injekt.get()
        val getTracks: tachiyomi.domain.track.interactor.GetTracks = Injekt.get()
        val getCategories: tachiyomi.domain.category.interactor.GetCategories = Injekt.get()
        val getIncognitoState: eu.kanade.domain.source.interactor.GetIncognitoState = Injekt.get()
        val trackPreferences: eu.kanade.domain.track.service.TrackPreferences = Injekt.get()
        val appContext: Application = Injekt.get()
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager

        val prefs = getSharedPreferences("novel_reader_prefs", Context.MODE_PRIVATE)

        setContent {
            val scope = rememberCoroutineScope()
            var manga by remember { mutableStateOf<Manga?>(null) }
            var incognitoMode by remember { mutableStateOf(getIncognitoState.await(null)) }
            var mangaById by remember { mutableStateOf<Map<Long, Manga>>(emptyMap()) }
            var currentStitch by remember { mutableStateOf<List<tachiyomi.domain.merge.ChapterUnit>>(emptyList()) }
            var allChapters by remember { mutableStateOf<List<Chapter>>(emptyList()) }
            val loadedChapters = remember { mutableStateListOf<ChapterItemState>() }
            var isTranslated by remember { mutableStateOf(translationPreferences.autoTranslateNovels().get()) }
            var isTtsPlaying by remember { mutableStateOf(false) }
            var showSettingsDialog by remember { mutableStateOf(false) }
            var showEpubExportDialog by remember { mutableStateOf(false) }
            var showAudioDialog by remember { mutableStateOf(false) }
            var selectedVoice by remember {
                mutableStateOf(NovelTtsVoice.fromId(prefs.getString("novel_tts_voice", NovelTtsVoice.EDGE_FRANCISCA.id)))
            }
            var speechSpeed by remember {
                mutableFloatStateOf(prefs.getFloat("novel_tts_speed", 1.0f))
            }
            var autoAdvanceTts by remember {
                mutableStateOf(prefs.getBoolean("novel_tts_auto_advance", true))
            }
            var sleepTimerMinutes by remember {
                mutableIntStateOf(0)
            }
            var activeTtsChapterId by remember { mutableStateOf<Long?>(null) }
            var activeTtsBlockStart by remember { mutableIntStateOf(-1) }
            var activeTtsBlockEnd by remember { mutableIntStateOf(-1) }
            var activeTtsChunks by remember { mutableStateOf<List<NovelTtsChunk>>(emptyList()) }
            var pausedTtsSession by remember { mutableStateOf<PausedTtsSession?>(null) }
            var pendingAutoPlayTtsChapterId by remember { mutableStateOf<Long?>(null) }
            var pendingScreenSyncTarget by remember { mutableStateOf<Pair<Long, Int>?>(null) }
            var ttsFollowSuppressed by remember { mutableStateOf(false) }

            var menuVisible by remember { mutableStateOf(false) }
            val hideThresholdPref by readerPreferences.readerHideThreshold.changes()
                .collectAsState(initial = readerPreferences.readerHideThreshold.get())
            val hideThresholdPx = hideThresholdPref.threshold.toFloat()

            var fontSize by remember { mutableFloatStateOf(prefs.getFloat("font_size", 17f)) }
            var lineHeightMultiplier by remember { mutableFloatStateOf(prefs.getFloat("line_height_mult", 1.6f)) }
            var paragraphSpacingDp by remember { mutableFloatStateOf(prefs.getFloat("paragraph_spacing", 14f)) }
            var horizontalMarginDp by remember { mutableFloatStateOf(prefs.getFloat("horizontal_margin", 20f)) }
            var justifyText by remember { mutableStateOf(prefs.getBoolean("justify_text", false)) }
            var fontFamilyChoice by remember {
                val savedFont = prefs.getString("font_family", NovelFontFamily.SANS.name)
                mutableStateOf(runCatching { NovelFontFamily.valueOf(savedFont ?: "") }.getOrDefault(NovelFontFamily.SANS))
            }
            var volumeScrollPref by remember {
                val enabled = prefs.getBoolean("volume_keys_scroll", false)
                volumeKeysScrollEnabled = enabled
                mutableStateOf(enabled)
            }
            val savedThemeName = prefs.getString("theme_name", null)
            var readerTheme by remember {
                mutableStateOf(
                    savedThemeName?.let { name ->
                        if (name == "DARK") ReaderTheme.AMOLED
                        else runCatching { ReaderTheme.valueOf(name) }.getOrNull()
                    } ?: run {
                        val oldIdx = prefs.getInt("theme_index", 0)
                        if (oldIdx >= 3) ReaderTheme.AMOLED
                        else ReaderTheme.entries.getOrElse(oldIdx) { ReaderTheme.DEFAULT }
                    },
                )
            }

            val lazyListState = rememberLazyListState()
            var pendingScrollRestoreChapterId by remember(initialChapterId) { mutableStateOf<Long?>(initialChapterId) }
            var pendingRatioRestore by remember { mutableStateOf<Pair<Long, Float>?>(null) }

            val renderEntries by remember {
                derivedStateOf {
                    buildList {
                        loadedChapters.forEachIndexed { chapterIdx, item ->
                            add(
                                NovelRenderEntry.Header(
                                    key = "hdr_${item.chapter.id}",
                                    chapterIndex = chapterIdx,
                                    chapterState = item,
                                    showTopDivider = chapterIdx > 0,
                                ),
                            )
                            if (item.isLoading || item.isTranslating || item.error != null) {
                                add(
                                    NovelRenderEntry.Status(
                                        key = "sts_${item.chapter.id}",
                                        chapterIndex = chapterIdx,
                                        chapterState = item,
                                    ),
                                )
                            } else {
                                val blocks = if (isTranslated && item.translatedBlocks.isNotEmpty()) {
                                    item.translatedBlocks
                                } else {
                                    item.originalBlocks
                                }
                                val total = blocks.size
                                blocks.forEachIndexed { blockIdx, blockText ->
                                    add(
                                        NovelRenderEntry.Block(
                                            key = "blk_${item.chapter.id}_$blockIdx",
                                            chapterIndex = chapterIdx,
                                            chapterState = item,
                                            blockIndex = blockIdx,
                                            totalBlocks = total,
                                            text = blockText,
                                            isImage = blockText.startsWith("[[IMG:") && blockText.endsWith("]]"),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val currentVisibleChapter by remember {
                derivedStateOf {
                    renderEntries.getOrNull(lazyListState.firstVisibleItemIndex)?.chapterState?.chapter
                        ?: loadedChapters.firstOrNull()?.chapter
                }
            }

            fun activeChapterIndex(): Int {
                return renderEntries.getOrNull(lazyListState.firstVisibleItemIndex)?.chapterIndex
                    ?: (loadedChapters.size - 1).coerceAtLeast(0)
            }

            LaunchedEffect(Unit) {
                volumeScrollChannel.receiveAsFlow().collect { direction ->
                    val viewportHeight = lazyListState.layoutInfo.viewportSize.height.takeIf { it > 0 } ?: 800
                    val delta = (viewportHeight * 0.75f).toInt() * direction
                    lazyListState.scrollBy(delta.toFloat())
                }
            }

            // Immersive system bars handling
            val insetsController = remember(this) {
                WindowCompat.getInsetsController(window, window.decorView)
            }

            fun blocksForChapter(state: ChapterItemState): List<String> {
                return if (isTranslated && state.translatedBlocks.isNotEmpty()) {
                    state.translatedBlocks
                } else {
                    state.originalBlocks
                }
            }

            fun markChaptersFinishedInMemory(
                newlyFinishedItems: List<ChapterItemState>,
                effectiveIncognito: Boolean,
            ) {
                newlyFinishedItems.forEach { finished ->
                    finished.chapter = finished.chapter.copy(read = true, lastPageRead = 0L)
                    if (NovelSessionPersistencePolicy.shouldPersistScrollPrefs(effectiveIncognito)) {
                        prefs.edit().remove("pos_${finished.chapter.id}").apply()
                    }
                }
                if (newlyFinishedItems.isNotEmpty()) {
                    val newlyFinishedIds = newlyFinishedItems.mapTo(HashSet()) { it.chapter.id }
                    allChapters = allChapters.map { ch ->
                        if (ch.id in newlyFinishedIds) ch.copy(read = true, lastPageRead = 0L) else ch
                    }
                }
            }

            suspend fun persistFinishedChaptersToDb(
                newlyFinishedItems: List<ChapterItemState>,
                effectiveIncognito: Boolean,
            ) {
                if (newlyFinishedItems.isEmpty()) return
                withContext(Dispatchers.IO) {
                    val autoUpdateTrack = trackPreferences.autoUpdateTrack.get()
                    val removeSlots = downloadPreferences.removeAfterReadSlots.get()
                    val removeBookmarked = downloadPreferences.removeBookmarkedChapters.get()
                    val excludedCategoryIds = downloadPreferences.removeExcludeCategories.get()
                        .mapNotNull(String::toLongOrNull)
                        .toSet()

                    newlyFinishedItems.forEach { finished ->
                        val finishedChapter = finished.chapter
                        val finishedManga = mangaById[finishedChapter.mangaId] ?: manga
                        val finishedIncognito = effectiveIncognito || getIncognitoState.await(finishedManga?.source)
                        if (!NovelSessionPersistencePolicy.shouldPersistProgress(finishedIncognito)) {
                            return@forEach
                        }
                        updateChapter.await(
                            ChapterUpdate(
                                id = finishedChapter.id,
                                read = true,
                                lastPageRead = 0L,
                            ),
                        )
                        if (currentStitch.isNotEmpty()) {
                            val siblingIds = eu.kanade.domain.merge.expandToUnits(setOf(finishedChapter.id), currentStitch) - finishedChapter.id
                            if (siblingIds.isNotEmpty()) {
                                updateChapter.awaitAll(siblingIds.map { ChapterUpdate(id = it, read = true, lastPageRead = 0L) })
                            }
                        }
                        if (NovelSessionPersistencePolicy.shouldSyncTrack(finishedIncognito, autoUpdateTrack)) {
                            val trackedMergedIds = if (mangaById.size > 1) {
                                mangaById.keys.filter { id -> getTracks.await(id).isNotEmpty() }
                            } else {
                                emptyList()
                            }
                            val targetTrackIds = NovelSessionPersistencePolicy.resolveTrackTargetIds(
                                primaryMangaId = mangaId,
                                mergedMangaIdsWithTracks = trackedMergedIds,
                                isMerged = mangaById.size > 1,
                            )
                            targetTrackIds.forEach { targetId ->
                                trackChapter.await(appContext, targetId, finishedChapter.chapterNumber.toDouble())
                            }
                        }

                        if (NovelSessionPersistencePolicy.shouldAutoDeleteAfterRead(finishedIncognito)) {
                            val candidate = eu.kanade.tachiyomi.extension.novel.download.NovelAutoDeletePolicy
                                .selectAutoDeletableChapter(
                                    removeAfterReadSlots = removeSlots,
                                    finishedChapterId = finishedChapter.id,
                                    allChapters = allChapters,
                                    mangaById = mangaById,
                                    defaultManga = manga,
                                    removeBookmarkedChapters = removeBookmarked,
                                    excludedCategoryIds = excludedCategoryIds,
                                    mangaCategoryIds = { id -> getCategories.await(id).map { it.id } },
                                    isDownloaded = { mId, cId -> NovelDownloadManager.isChapterDownloaded(mId, cId) },
                                    finishedChapter = finishedChapter,
                                )
                            if (candidate != null) {
                                NovelDownloadManager.deleteAutoReadChapter(candidate.first, candidate.second)
                            }
                        }
                    }

                    if (NovelSessionPersistencePolicy.shouldCheckAchievements(effectiveIncognito)) {
                        eu.kanade.tachiyomi.data.profile.ProfileChecker.checkAchievements(appContext)
                    }
                }
            }

            fun currentVisibleReadingTarget(): NovelTtsStartTarget? {
                val entries = renderEntries
                if (entries.isEmpty()) return null
                val descriptors = entries.map { entry ->
                    val item = entry.chapterState
                    NovelTtsEntryDescriptor(
                        chapterId = item.chapter.id,
                        blockIndex = (entry as? NovelRenderEntry.Block)?.blockIndex,
                        isImage = (entry as? NovelRenderEntry.Block)?.isImage == true,
                        isReady = !item.isLoading && !item.isTranslating && item.error == null,
                    )
                }
                val visibleSnapshots = lazyListState.layoutInfo.visibleItemsInfo.map {
                    VisibleListItemSnapshot(entryIndex = it.index, offset = it.offset, size = it.size)
                }
                return NovelTtsChunkPlanner.resolveVisibleReadingTarget(
                    visibleItems = visibleSnapshots,
                    firstVisibleItemIndex = lazyListState.firstVisibleItemIndex,
                    entries = descriptors,
                )
            }

            fun startTtsChunks(
                chapterId: Long,
                chunks: List<NovelTtsChunk>,
                startChunkIndex: Int = 0,
            ) {
                val player = audioPlayer ?: return
                val firstChunk = chunks.getOrNull(startChunkIndex) ?: return
                pausedTtsSession = null
                pendingAutoPlayTtsChapterId = null
                activeTtsChapterId = chapterId
                activeTtsChunks = chunks
                activeTtsBlockStart = firstChunk.startBlockIndex
                activeTtsBlockEnd = firstChunk.endBlockIndex
                ttsFollowSuppressed = false
                pendingScreenSyncTarget = chapterId to firstChunk.startBlockIndex
                player.playChunks(
                    chunks = chunks,
                    voice = selectedVoice,
                    speed = speechSpeed,
                    isPortuguese = isTranslated,
                    startChunkIndex = startChunkIndex,
                )
            }

            fun startTtsForChapter(state: ChapterItemState, startBlockIndex: Int = 0): Boolean {
                val blocks = blocksForChapter(state)
                val chunks = NovelTtsChunkPlanner.buildChunksFromBlocks(
                    blocks = blocks,
                    startBlockIndex = startBlockIndex,
                )
                if (chunks.isNotEmpty()) {
                    startTtsChunks(state.chapter.id, chunks, startChunkIndex = 0)
                    return true
                }
                val fallbackBlock = NovelTtsChunkPlanner.findLastSpeakableBlockIndex(blocks, startBlockIndex)
                val fallbackChunks = fallbackBlock?.let {
                    NovelTtsChunkPlanner.buildChunksFromBlocks(blocks, startBlockIndex = it)
                }.orEmpty()
                if (fallbackChunks.isNotEmpty()) {
                    startTtsChunks(state.chapter.id, fallbackChunks, startChunkIndex = 0)
                    return true
                }
                return false
            }

            // Function to load a specific chapter's text
            fun loadChapterContent(state: ChapterItemState, autoPlayTtsWhenReady: Boolean = false) {
                if (autoPlayTtsWhenReady) {
                    pendingAutoPlayTtsChapterId = state.chapter.id
                }
                scope.launch(Dispatchers.IO) {
                    try {
                        val m = mangaById[state.chapter.mangaId]
                            ?: getManga.await(state.chapter.mangaId)
                            ?: manga
                            ?: getManga.await(mangaId)
                        val novelSource = m?.let { sourceManager.get(it.source) as? INovelSource }
                        val sourceBaseUrl = (novelSource as? NovelSourceWrapper)?.baseUrl
                        val localText = NovelDownloadManager.getDownloadedChapterText(state.chapter.mangaId, state.chapter.id)
                        val rawText = if (localText != null) {
                            localText
                        } else {
                            if (m == null || novelSource == null) {
                                throw Exception("Não foi possível abrir o capítulo desta fonte de novel")
                            }
                            kotlinx.coroutines.withTimeoutOrNull(90_000L) {
                                novelSource.getChapterText(m.url, state.chapter.url)
                            } ?: error("A fonte demorou para responder. Tente novamente.")
                        }

                        val cleanText = formatNovelText(rawText, sourceBaseUrl)
                        val origBlocks = splitNovelBlocks(cleanText)
                        val seriesTitle = m?.title.orEmpty()
                        val workKey = m?.let {
                            eu.kanade.translation.translator.ComicTranslationContext.workKeyFor(it.source, it.id)
                        }.orEmpty()

                        // Check cached translation BEFORE clearing isLoading so translated chapters never flash original text or reset scroll
                        val cached = NovelTranslator.getCached(
                            chapterId = state.chapter.id,
                            seriesTitle = seriesTitle,
                            originalText = cleanText,
                            workKey = workKey,
                        )
                        if (cached != null) {
                            val cleanTranslated = formatNovelText(cached, sourceBaseUrl)
                            val transBlocks = splitNovelBlocks(cleanTranslated)
                            withContext(Dispatchers.Main) {
                                state.originalText = cleanText
                                state.originalBlocks = origBlocks
                                state.translatedText = cleanTranslated
                                state.translatedBlocks = transBlocks
                                state.isLoading = false
                            }
                        } else if (isTranslated) {
                            withContext(Dispatchers.Main) {
                                state.originalText = cleanText
                                state.originalBlocks = origBlocks
                                state.isTranslating = true
                                state.isLoading = false
                            }
                            try {
                                val translated = NovelTranslator.translate(
                                    chapterId = state.chapter.id,
                                    text = cleanText,
                                    seriesTitle = seriesTitle,
                                    workKey = workKey,
                                )
                                val cleanTranslated = formatNovelText(translated, sourceBaseUrl)
                                val transBlocks = splitNovelBlocks(cleanTranslated)
                                withContext(Dispatchers.Main) {
                                    state.translatedText = cleanTranslated
                                    state.translatedBlocks = transBlocks
                                    state.isTranslating = false
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    state.isTranslating = false
                                    toast(e.message ?: "Erro ao traduzir capítulo")
                                }
                            }
                        } else {
                            withContext(Dispatchers.Main) {
                                state.originalText = cleanText
                                state.originalBlocks = origBlocks
                                state.isLoading = false
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        withContext(Dispatchers.Main) {
                            state.error = e.message ?: "Erro ao carregar texto"
                            state.isTranslating = false
                            state.isLoading = false
                            if (pendingAutoPlayTtsChapterId == state.chapter.id) {
                                pendingAutoPlayTtsChapterId = null
                            }
                        }
                    }
                }
            }

            fun navigateToChapter(targetChapter: Chapter, autoStartTts: Boolean = false) {
                audioPlayer?.stop(resetProgress = true)
                pausedTtsSession = null
                activeTtsChapterId = null
                activeTtsBlockStart = -1
                activeTtsBlockEnd = -1
                activeTtsChunks = emptyList()
                pendingScreenSyncTarget = null
                pendingAutoPlayTtsChapterId = if (autoStartTts) targetChapter.id else null

                val existingIndex = loadedChapters.indexOfFirst { it.chapter.id == targetChapter.id }
                if (existingIndex != -1) {
                    pendingScrollRestoreChapterId = null
                    pendingRatioRestore = null
                    val headerEntryIdx = renderEntries.indexOfFirst {
                        it is NovelRenderEntry.Header && it.chapterState.chapter.id == targetChapter.id
                    }
                    if (headerEntryIdx != -1) {
                        scope.launch { lazyListState.animateScrollToItem(headerEntryIdx) }
                    }
                    if (autoStartTts) {
                        val existing = loadedChapters[existingIndex]
                        if (!existing.isLoading && (!isTranslated || !existing.isTranslating) && existing.error == null) {
                            pendingAutoPlayTtsChapterId = null
                            if (!startTtsForChapter(existing, startBlockIndex = 0)) {
                                toast(ATMR.strings.novel_tts_wait_chapter)
                            }
                        }
                    }
                } else {
                    pendingRatioRestore = null
                    pendingScrollRestoreChapterId = if (autoStartTts) null else targetChapter.id
                    loadedChapters.clear()
                    val newItem = ChapterItemState(chapter = targetChapter)
                    loadedChapters.add(newItem)
                    loadChapterContent(newItem, autoPlayTtsWhenReady = autoStartTts)
                    scope.launch { lazyListState.scrollToItem(0) }
                }
            }

            fun toggleTtsPlayback() {
                val player = audioPlayer ?: return
                if (player.isPlaying) {
                    val target = currentVisibleReadingTarget()
                    val currentChunk = player.currentChunkBlock
                    val playingChapterId = activeTtsChapterId ?: target?.chapterId
                    if (playingChapterId != null && activeTtsChunks.isNotEmpty() && currentChunk != null) {
                        pausedTtsSession = PausedTtsSession(
                            resumeKey = PausedTtsResumeKey(
                                chapterId = playingChapterId,
                                isTranslated = isTranslated,
                                anchorBlockIndex = target?.blockIndex ?: currentChunk.startBlockIndex,
                                chunkStartBlockIndex = currentChunk.startBlockIndex,
                                chunkEndBlockIndex = currentChunk.endBlockIndex,
                            ),
                            chunks = activeTtsChunks,
                            pausedChunkIndex = player.currentChunkIndex,
                        )
                    }
                    player.stop(resetProgress = false)
                } else {
                    pendingAutoPlayTtsChapterId = null
                    val target = currentVisibleReadingTarget()
                    val targetChapterState = loadedChapters.firstOrNull {
                        it.chapter.id == (target?.chapterId ?: currentVisibleChapter?.id)
                    } ?: loadedChapters.firstOrNull()

                    if (targetChapterState == null ||
                        targetChapterState.isLoading ||
                        (isTranslated && targetChapterState.isTranslating)
                    ) {
                        if (targetChapterState != null && (targetChapterState.isLoading || targetChapterState.isTranslating)) {
                            pendingAutoPlayTtsChapterId = targetChapterState.chapter.id
                        }
                        toast(ATMR.strings.novel_tts_wait_chapter)
                        return
                    }

                    val targetBlockIndex = target?.blockIndex ?: 0
                    val paused = pausedTtsSession
                    if (paused != null &&
                        NovelTtsChunkPlanner.shouldResumePausedSession(
                            pausedKey = paused.resumeKey,
                            currentChapterId = targetChapterState.chapter.id,
                            currentBlockIndex = targetBlockIndex,
                            currentIsTranslated = isTranslated,
                        )
                    ) {
                        startTtsChunks(
                            chapterId = paused.resumeKey.chapterId,
                            chunks = paused.chunks,
                            startChunkIndex = paused.pausedChunkIndex,
                        )
                        return
                    }

                    val blocks = blocksForChapter(targetChapterState)
                    val chunksFromSpot = NovelTtsChunkPlanner.buildChunksFromBlocks(
                        blocks = blocks,
                        startBlockIndex = targetBlockIndex,
                    )
                    if (chunksFromSpot.isNotEmpty()) {
                        startTtsChunks(targetChapterState.chapter.id, chunksFromSpot, startChunkIndex = 0)
                    } else {
                        val currAllIdx = allChapters.indexOfFirst { it.id == targetChapterState.chapter.id }
                        val nextChapter = if (autoAdvanceTts && currAllIdx != -1 && currAllIdx + 1 < allChapters.size) {
                            allChapters[currAllIdx + 1]
                        } else {
                            null
                        }
                        if (nextChapter != null) {
                            navigateToChapter(nextChapter, autoStartTts = true)
                        } else if (!startTtsForChapter(targetChapterState, startBlockIndex = targetBlockIndex)) {
                            toast(ATMR.strings.novel_tts_wait_chapter)
                        }
                    }
                }
            }

            val currentOnTtsStateChanged by rememberUpdatedState { playing: Boolean ->
                if (!playing) {
                    val currentChunk = audioPlayer?.currentChunkBlock
                    val playingChapterId = activeTtsChapterId
                    if (pausedTtsSession == null &&
                        playingChapterId != null &&
                        activeTtsChunks.isNotEmpty() &&
                        currentChunk != null
                    ) {
                        val target = currentVisibleReadingTarget()
                        pausedTtsSession = PausedTtsSession(
                            resumeKey = PausedTtsResumeKey(
                                chapterId = playingChapterId,
                                isTranslated = isTranslated,
                                anchorBlockIndex = target?.blockIndex ?: currentChunk.startBlockIndex,
                                chunkStartBlockIndex = currentChunk.startBlockIndex,
                                chunkEndBlockIndex = currentChunk.endBlockIndex,
                            ),
                            chunks = activeTtsChunks,
                            pausedChunkIndex = audioPlayer?.currentChunkIndex ?: 0,
                        )
                    }
                }
                isTtsPlaying = playing
            }

            val currentOnTtsChunkBlockChanged by rememberUpdatedState { _: Int, chunk: NovelTtsChunk ->
                val spokenChapterId = activeTtsChapterId ?: return@rememberUpdatedState
                val prevStart = activeTtsBlockStart
                activeTtsBlockStart = chunk.startBlockIndex
                activeTtsBlockEnd = chunk.endBlockIndex
                pendingScreenSyncTarget = spokenChapterId to chunk.startBlockIndex

                val entries = renderEntries
                val targetEntryIdx = entries.indexOfFirst {
                    it is NovelRenderEntry.Block &&
                        it.chapterState.chapter.id == spokenChapterId &&
                        it.blockIndex == chunk.startBlockIndex
                }
                val interactive = powerManager?.isInteractive != false &&
                    this@NovelReaderActivity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

                if (interactive && targetEntryIdx != -1) {
                    val layoutInfo = lazyListState.layoutInfo
                    val visibleItems = layoutInfo.visibleItemsInfo
                    val targetVisible = visibleItems.firstOrNull { it.index == targetEntryIdx }
                    val prevEntryIdx = if (prevStart >= 0) {
                        entries.indexOfFirst {
                            it is NovelRenderEntry.Block &&
                                it.chapterState.chapter.id == spokenChapterId &&
                                it.blockIndex == prevStart
                        }
                    } else {
                        -1
                    }
                    val wasPrevNearby = prevEntryIdx == -1 || visibleItems.any {
                        abs(it.index - prevEntryIdx) <= 4
                    }
                    if (targetVisible != null || wasPrevNearby) {
                        ttsFollowSuppressed = false
                    }
                    if (!ttsFollowSuppressed && !lazyListState.isScrollInProgress) {
                        val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(400)
                        val isComfortablyVisible = targetVisible != null &&
                            targetVisible.offset >= 0 &&
                            (targetVisible.offset + targetVisible.size) <= (viewportHeight * 0.78f).toInt()
                        if (!isComfortablyVisible) {
                            scope.launch {
                                lazyListState.animateScrollToItem(targetEntryIdx)
                            }
                        }
                        pendingScreenSyncTarget = null
                    } else if (targetVisible != null) {
                        pendingScreenSyncTarget = null
                    }
                } else if (!interactive) {
                    val targetItem = loadedChapters.firstOrNull { it.chapter.id == spokenChapterId }
                    if (targetItem != null && !targetItem.chapter.read) {
                        val totalBlocks = blocksForChapter(targetItem).size.coerceAtLeast(1)
                        val denom = (totalBlocks - 1).coerceAtLeast(1)
                        val ratio = (chunk.startBlockIndex.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
                        val pct = if (chunk.startBlockIndex == 0) {
                            0L
                        } else {
                            (ratio * 100f).roundToInt().coerceIn(1, 99).toLong()
                        }
                        targetItem.chapter = targetItem.chapter.copy(lastPageRead = pct)
                        scope.launch(Dispatchers.IO) {
                            val chapterManga = mangaById[targetItem.chapter.mangaId] ?: manga
                            val effectiveIncognito = incognitoMode || getIncognitoState.await(chapterManga?.source)
                            if (NovelSessionPersistencePolicy.shouldPersistProgress(effectiveIncognito)) {
                                if (NovelSessionPersistencePolicy.shouldPersistScrollPrefs(effectiveIncognito)) {
                                    if (pct == 0L) {
                                        prefs.edit().remove("pos_$spokenChapterId").apply()
                                    } else {
                                        prefs.edit()
                                            .putString("pos_$spokenChapterId", "$ratio|0|${System.currentTimeMillis()}")
                                            .apply()
                                    }
                                }
                                runCatching {
                                    updateChapter.await(
                                        ChapterUpdate(
                                            id = spokenChapterId,
                                            read = targetItem.chapter.read,
                                            lastPageRead = pct,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            val currentOnTtsChapterFinished by rememberUpdatedState {
                val finishedChapterId = activeTtsChapterId
                val finishedItem = finishedChapterId?.let { id ->
                    loadedChapters.firstOrNull { it.chapter.id == id }
                }
                if (finishedItem != null && !finishedItem.chapter.read && finishedItem.originalBlocks.isNotEmpty()) {
                    scope.launch {
                        val chapterManga = mangaById[finishedItem.chapter.mangaId] ?: manga
                        val effectiveIncognito = incognitoMode || getIncognitoState.await(chapterManga?.source)
                        if (NovelSessionPersistencePolicy.shouldPersistProgress(effectiveIncognito)) {
                            markChaptersFinishedInMemory(listOf(finishedItem), effectiveIncognito)
                            persistFinishedChaptersToDb(listOf(finishedItem), effectiveIncognito)
                        }
                    }
                }
                activeTtsChapterId = null
                activeTtsBlockStart = -1
                activeTtsBlockEnd = -1
                activeTtsChunks = emptyList()
                pausedTtsSession = null
                pendingScreenSyncTarget = null

                if (autoAdvanceTts && allChapters.isNotEmpty()) {
                    val lookupId = finishedChapterId ?: loadedChapters.getOrNull(activeChapterIndex())?.chapter?.id
                    val allIdx = allChapters.indexOfFirst { it.id == lookupId }
                    if (allIdx != -1 && allIdx + 1 < allChapters.size) {
                        navigateToChapter(allChapters[allIdx + 1], autoStartTts = true)
                    }
                }
            }

            DisposableEffect(audioPlayer) {
                audioPlayer?.onStateChanged = { playing ->
                    currentOnTtsStateChanged(playing)
                }
                audioPlayer?.onChunkBlockChanged = { idx, chunk ->
                    currentOnTtsChunkBlockChanged(idx, chunk)
                }
                audioPlayer?.onSleepTimerChanged = { mins ->
                    sleepTimerMinutes = mins
                }
                audioPlayer?.onChapterFinished = {
                    currentOnTtsChapterFinished()
                }
                onDispose {
                    audioPlayer?.onStateChanged = null
                    audioPlayer?.onChunkChanged = null
                    audioPlayer?.onChunkBlockChanged = null
                    audioPlayer?.onSleepTimerChanged = null
                    audioPlayer?.onChapterFinished = null
                }
            }

            // Sync visible position when returning from background/locked-screen TTS playback
            DisposableEffect(this@NovelReaderActivity) {
                val lifecycleOwner = this@NovelReaderActivity
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        val syncTarget = pendingScreenSyncTarget
                        if (syncTarget != null && !ttsFollowSuppressed) {
                            val (chapId, blockIdx) = syncTarget
                            val targetEntryIdx = renderEntries.indexOfFirst {
                                it is NovelRenderEntry.Block &&
                                    it.chapterState.chapter.id == chapId &&
                                    it.blockIndex == blockIdx
                            }
                            if (targetEntryIdx != -1) {
                                scope.launch {
                                    lazyListState.scrollToItem(targetEntryIdx)
                                }
                            }
                            pendingScreenSyncTarget = null
                        }
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            // Initial load of chapters and target chapter
            LaunchedEffect(mangaId, initialChapterId) {
                val initial = withContext(Dispatchers.IO) {
                    val loadedManga = getManga.await(mangaId)
                    val resolvedIncognito = getIncognitoState.await(loadedManga?.source)
                    manga = loadedManga
                    incognitoMode = resolvedIncognito
                    val chapters = if (loadedManga != null) {
                        val group = mergedChapterProvider.load(loadedManga)
                        mangaById = group.mangaById
                        currentStitch = group.stitch
                        val orderedGroupChapters = if (group.isMerged) {
                            group.chapters
                        } else {
                            group.chapters.sortedBy { it.sourceOrder }
                        }
                        when {
                            orderedGroupChapters.any { it.id == initialChapterId } -> orderedGroupChapters
                            else -> {
                                val requested = group.pooledChapters.firstOrNull { it.id == initialChapterId }
                                if (requested != null) {
                                    val unitOfRequested = group.stitch.firstOrNull { it.chapterId == initialChapterId }?.unit
                                    if (unitOfRequested != null) {
                                        val sameUnitIds = group.stitch
                                            .filter { it.unit == unitOfRequested }
                                            .mapTo(HashSet()) { it.chapterId }
                                        orderedGroupChapters.map {
                                            if (it.id in sameUnitIds) requested.copy(sourceOrder = it.sourceOrder) else it
                                        }.let { list -> if (list.any { it.id == initialChapterId }) list else list + requested }
                                    } else {
                                        orderedGroupChapters + requested
                                    }
                                } else {
                                    orderedGroupChapters
                                }
                            }
                        }
                    } else {
                        getChaptersByMangaId.await(mangaId).sortedBy { it.sourceOrder }
                    }
                    allChapters = chapters

                    val target = chapters.firstOrNull { it.id == initialChapterId }
                        ?: getChapter.await(initialChapterId)

                    val targetManga = target?.let { mangaById[it.mangaId] } ?: loadedManga
                    val targetIncognito = resolvedIncognito || getIncognitoState.await(targetManga?.source)
                    if (target != null && NovelSessionPersistencePolicy.shouldPersistHistory(targetIncognito)) {
                        upsertHistory.await(HistoryUpdate(target.id, Date(), 0L))
                    }
                    target
                }

                if (initial != null) {
                    val firstItem = ChapterItemState(chapter = initial)
                    loadedChapters.add(firstItem)
                    loadChapterContent(firstItem)
                }
            }

            // Deferred scroll restoration: runs ONLY after chapter loading AND translation finish and blocks are materialized
            LaunchedEffect(renderEntries, pendingScrollRestoreChapterId, pendingRatioRestore) {
                val ratioTarget = pendingRatioRestore
                if (ratioTarget != null) {
                    val (targetChapterId, targetRatio) = ratioTarget
                    val targetItem = loadedChapters.firstOrNull { it.chapter.id == targetChapterId } ?: return@LaunchedEffect
                    if (targetItem.isLoading || targetItem.isTranslating) return@LaunchedEffect
                    if (targetItem.error != null) {
                        pendingRatioRestore = null
                        return@LaunchedEffect
                    }
                    val firstBlockEntryIdx = renderEntries.indexOfFirst {
                        it is NovelRenderEntry.Block && it.chapterState.chapter.id == targetChapterId
                    }
                    if (firstBlockEntryIdx != -1) {
                        val firstBlock = renderEntries[firstBlockEntryIdx] as NovelRenderEntry.Block
                        val blockOffset = (targetRatio * (firstBlock.totalBlocks - 1).coerceAtLeast(0))
                            .roundToInt()
                            .coerceIn(0, (firstBlock.totalBlocks - 1).coerceAtLeast(0))
                        lazyListState.scrollToItem(firstBlockEntryIdx + blockOffset, 0)
                    }
                    pendingRatioRestore = null
                    return@LaunchedEffect
                }

                val restoreChapterId = pendingScrollRestoreChapterId ?: return@LaunchedEffect
                val targetItem = loadedChapters.firstOrNull { it.chapter.id == restoreChapterId } ?: return@LaunchedEffect
                if (targetItem.isLoading || targetItem.isTranslating) return@LaunchedEffect
                if (targetItem.error != null) {
                    pendingScrollRestoreChapterId = null
                    return@LaunchedEffect
                }

                val firstBlockEntryIdx = renderEntries.indexOfFirst {
                    it is NovelRenderEntry.Block && it.chapterState.chapter.id == restoreChapterId
                }
                if (firstBlockEntryIdx == -1) {
                    pendingScrollRestoreChapterId = null
                    return@LaunchedEffect
                }

                val firstBlock = renderEntries[firstBlockEntryIdx] as NovelRenderEntry.Block
                val savedRaw = prefs.getString("pos_$restoreChapterId", null)
                val nowWallMs = System.currentTimeMillis()
                var restoreRatio: Float? = null
                var restoreOffsetPx = 0

                if (!savedRaw.isNullOrBlank()) {
                    val parts = savedRaw.split("|")
                    val parsedRatio = parts.getOrNull(0)?.toFloatOrNull()?.coerceIn(0f, 1f)
                    val parsedOffset = parts.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                    val savedAtMs = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                    val recentlySaved = savedAtMs > 0L && (nowWallMs - savedAtMs) in 0L..10_000L
                    if (parsedRatio != null && (!targetItem.chapter.read && targetItem.chapter.lastPageRead > 0L || recentlySaved)) {
                        restoreRatio = parsedRatio
                        restoreOffsetPx = parsedOffset
                    } else if (
                        (targetItem.chapter.read || targetItem.chapter.lastPageRead <= 0L) &&
                        NovelSessionPersistencePolicy.shouldPersistScrollPrefs(incognitoMode)
                    ) {
                        prefs.edit().remove("pos_$restoreChapterId").apply()
                    }
                } else if (!targetItem.chapter.read && targetItem.chapter.lastPageRead > 0L) {
                    restoreRatio = if (targetItem.chapter.lastPageRead in 1L..99L) {
                        targetItem.chapter.lastPageRead / 100f
                    } else {
                        (targetItem.chapter.lastPageRead.toFloat() / 8000f).coerceIn(0.02f, 0.95f)
                    }
                }

                if (restoreRatio != null && (restoreRatio > 0f || restoreOffsetPx > 0)) {
                    val blockOffset = (restoreRatio * (firstBlock.totalBlocks - 1).coerceAtLeast(0))
                        .roundToInt()
                        .coerceIn(0, (firstBlock.totalBlocks - 1).coerceAtLeast(0))
                    lazyListState.scrollToItem(firstBlockEntryIdx + blockOffset, restoreOffsetPx)
                }
                pendingScrollRestoreChapterId = null
            }

            // Start queued TTS only after chapter load, translation, and any scroll restoration have settled
            LaunchedEffect(
                renderEntries,
                pendingScrollRestoreChapterId,
                pendingRatioRestore,
                pendingAutoPlayTtsChapterId,
                isTranslated,
            ) {
                val targetId = pendingAutoPlayTtsChapterId ?: return@LaunchedEffect
                if (pendingScrollRestoreChapterId != null || pendingRatioRestore != null) return@LaunchedEffect
                val targetItem = loadedChapters.firstOrNull { it.chapter.id == targetId } ?: return@LaunchedEffect
                if (targetItem.isLoading || (isTranslated && targetItem.isTranslating)) return@LaunchedEffect
                pendingAutoPlayTtsChapterId = null
                if (targetItem.error != null) return@LaunchedEffect
                val visibleTarget = currentVisibleReadingTarget()
                val startBlock = if (visibleTarget?.chapterId == targetId) visibleTarget.blockIndex else 0
                if (!startTtsForChapter(targetItem, startBlockIndex = startBlock)) {
                    toast(ATMR.strings.novel_tts_wait_chapter)
                }
            }

            // Infinite Scroll: seamlessly prefetch and append next chapter before user reaches bottom
            LaunchedEffect(lazyListState) {
                snapshotFlow {
                    val layoutInfo = lazyListState.layoutInfo
                    val total = layoutInfo.totalItemsCount
                    val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
                    val canScrollMore = lazyListState.canScrollForward
                    val firstIdx = lazyListState.firstVisibleItemIndex
                    val firstOffset = lazyListState.firstVisibleItemScrollOffset
                    val entries = renderEntries
                    val chaptersCount = allChapters.size
                    val loadedCount = loadedChapters.size
                    val lastItem = loadedChapters.lastOrNull()
                    val translatingMode = isTranslated
                    val restorePending = pendingScrollRestoreChapterId != null || pendingRatioRestore != null

                    if (restorePending || chaptersCount <= 1 || lastItem == null) {
                        null
                    } else if (lastItem.isLoading || lastItem.isTranslating || lastItem.error != null) {
                        null
                    } else {
                        val lastChapterBlocks = if (translatingMode && lastItem.translatedBlocks.isNotEmpty()) {
                            lastItem.translatedBlocks.size
                        } else {
                            lastItem.originalBlocks.size
                        }
                        val hasRenderedBlocks = lastChapterBlocks > 0 &&
                            entries.any { it is NovelRenderEntry.Block && it.chapterState.chapter.id == lastItem.chapter.id }

                        if (!hasRenderedBlocks || total <= 0 || lastVisibleItem == null) {
                            null
                        } else {
                            val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(600)
                            val nearLastItemBottom = lastVisibleItem.index >= total - 1 &&
                                ((lastVisibleItem.offset + lastVisibleItem.size) - layoutInfo.viewportEndOffset) <= viewportHeight
                            val prefetchAheadParagraphs = if (translatingMode && lastChapterBlocks >= 16) 10 else 6
                            val nearLastParagraphs = lastChapterBlocks >= 8 &&
                                lastVisibleItem.index >= total - prefetchAheadParagraphs
                            val nearBottom = !canScrollMore || nearLastItemBottom || nearLastParagraphs
                            val untouchedAtTop = firstIdx == 0 && firstOffset == 0
                            val idleCapOk = !untouchedAtTop || loadedCount < 2

                            if (nearBottom && idleCapOk) lastItem.chapter.id else null
                        }
                    }
                }
                    .distinctUntilChanged()
                    .collect { triggerLastChapterId ->
                        if (triggerLastChapterId != null && loadedChapters.isNotEmpty() && allChapters.isNotEmpty()) {
                            val lastLoaded = loadedChapters.last().chapter
                            if (lastLoaded.id != triggerLastChapterId) return@collect
                            val currentIndex = allChapters.indexOfFirst { it.id == lastLoaded.id }
                            if (currentIndex != -1 && currentIndex + 1 < allChapters.size) {
                                val nextChapter = allChapters[currentIndex + 1]
                                if (loadedChapters.none { it.chapter.id == nextChapter.id }) {
                                    val newItem = ChapterItemState(chapter = nextChapter)
                                    loadedChapters.add(newItem)
                                    loadChapterContent(newItem)
                                }
                            }
                        }
                    }
            }

            // Keep loadedChapters bounded to a small sliding window (previous, current, next) like manga continuous reading
            LaunchedEffect(lazyListState) {
                snapshotFlow {
                    Triple(
                        lazyListState.isScrollInProgress,
                        lazyListState.firstVisibleItemIndex,
                        loadedChapters.size,
                    )
                }
                    .distinctUntilChanged()
                    .collect { (scrolling, firstIdx, loadedCount) ->
                        if (scrolling || pendingScrollRestoreChapterId != null || pendingRatioRestore != null) return@collect
                        val firstEntry = renderEntries.getOrNull(firstIdx) ?: return@collect
                        if (!NovelSessionPersistencePolicy.shouldTrimLeadingChapter(loadedCount, firstEntry.chapterIndex)) {
                            return@collect
                        }
                        val firstItem = loadedChapters.firstOrNull() ?: return@collect
                        if (firstItem.isLoading || firstItem.isTranslating) return@collect
                        val removedCount = renderEntries.count { it.chapterIndex == 0 }
                        if (removedCount <= 0 || firstIdx < removedCount) return@collect
                        val savedOffset = lazyListState.firstVisibleItemScrollOffset
                        val targetIdx = (firstIdx - removedCount).coerceAtLeast(0)
                        loadedChapters.removeAt(0)
                        lazyListState.scrollToItem(targetIdx, savedOffset)
                    }
            }

            // Save scroll offset & mark read when user scrolls through a chapter
            LaunchedEffect(lazyListState) {
                var lastHistoryTickMs = android.os.SystemClock.elapsedRealtime()
                snapshotFlow {
                    val visible = lazyListState.layoutInfo.visibleItemsInfo
                    val lastVisibleIdx = visible.lastOrNull()?.index ?: lazyListState.firstVisibleItemIndex
                    listOf(
                        lazyListState.firstVisibleItemIndex,
                        lazyListState.firstVisibleItemScrollOffset,
                        lastVisibleIdx,
                        if (!lazyListState.canScrollForward) 1 else 0,
                        renderEntries.size,
                    )
                }
                .distinctUntilChanged()
                .debounce(250L)
                .collectLatest { snapshot ->
                    val firstVisibleEntryIdx = snapshot[0]
                    val scrollOffset = snapshot[1].coerceAtLeast(0)
                    val lastVisibleEntryIdx = snapshot[2]
                    val reachedEnd = snapshot[3] == 1
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    val elapsedDeltaMs = (nowMs - lastHistoryTickMs).coerceIn(0L, 60_000L)
                    lastHistoryTickMs = nowMs

                    val firstEntry = renderEntries.getOrNull(firstVisibleEntryIdx) ?: return@collectLatest
                    val lastEntry = renderEntries.getOrNull(lastVisibleEntryIdx) ?: firstEntry
                    val currentChapterIdx = firstEntry.chapterIndex
                    val lastChapterIdx = lastEntry.chapterIndex
                    val currentItem = firstEntry.chapterState

                    // Never overwrite saved scroll while loading, translating, or waiting for initial restoration
                    if (pendingScrollRestoreChapterId != null ||
                        pendingRatioRestore != null ||
                        currentItem.isLoading ||
                        currentItem.isTranslating ||
                        currentItem.error != null
                    ) {
                        return@collectLatest
                    }

                    val chapterManga = mangaById[currentItem.chapter.mangaId] ?: manga
                    val effectiveIncognito = incognitoMode || getIncognitoState.await(chapterManga?.source)
                    if (!NovelSessionPersistencePolicy.shouldPersistProgress(effectiveIncognito)) {
                        return@collectLatest
                    }

                    val userHasScrolled = firstVisibleEntryIdx > 0 || scrollOffset >= 40
                    val isLastAtLastParagraph = lastEntry is NovelRenderEntry.Block &&
                        lastEntry.blockIndex >= (lastEntry.totalBlocks - 1).coerceAtLeast(0)
                    val finishedIndices = NovelSessionPersistencePolicy.resolveFinishedChapterIndices(
                        loadedCount = loadedChapters.size,
                        currentChapterIdx = currentChapterIdx,
                        lastVisibleChapterIdx = lastChapterIdx,
                        reachedEnd = reachedEnd,
                        isLastAtLastParagraph = isLastAtLastParagraph,
                        userHasScrolled = userHasScrolled,
                    )

                    val newlyFinishedItems = buildList {
                        for (idx in finishedIndices) {
                            val candidate = loadedChapters.getOrNull(idx) ?: continue
                            if (!candidate.chapter.read &&
                                !candidate.isLoading &&
                                !candidate.isTranslating &&
                                candidate.error == null &&
                                candidate.originalBlocks.isNotEmpty()
                            ) {
                                add(candidate)
                            }
                        }
                    }.distinctBy { it.chapter.id }

                    // Optimistically flip in-memory read flag before IO suspension so rapid scroll ticks never double-fire trackers
                    markChaptersFinishedInMemory(newlyFinishedItems, effectiveIncognito)

                    val isCurrentAtBottom = reachedEnd &&
                        currentChapterIdx == lastChapterIdx &&
                        lastEntry is NovelRenderEntry.Block &&
                        lastEntry.blockIndex >= (lastEntry.totalBlocks - 1).coerceAtLeast(0)

                    val (currentRatio, progressPercent) = when {
                        isCurrentAtBottom || currentItem.chapter.read -> 0f to 0L
                        firstEntry is NovelRenderEntry.Block -> {
                            val denom = (firstEntry.totalBlocks - 1).coerceAtLeast(1)
                            val r = (firstEntry.blockIndex.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
                            val pct = if (firstEntry.blockIndex == 0 && scrollOffset < 40) {
                                0L
                            } else {
                                (r * 100f).roundToInt().coerceIn(1, 99).toLong()
                            }
                            r to pct
                        }
                        else -> 0f to 0L
                    }

                    val previousLastPageRead = currentItem.chapter.lastPageRead
                    if (!currentItem.chapter.read && newlyFinishedItems.none { it.chapter.id == currentItem.chapter.id }) {
                        currentItem.chapter = currentItem.chapter.copy(lastPageRead = progressPercent)
                        if (NovelSessionPersistencePolicy.shouldPersistScrollPrefs(effectiveIncognito)) {
                            if (progressPercent == 0L) {
                                prefs.edit().remove("pos_${currentItem.chapter.id}").apply()
                            } else {
                                prefs.edit()
                                    .putString("pos_${currentItem.chapter.id}", "$currentRatio|$scrollOffset|${System.currentTimeMillis()}")
                                    .apply()
                            }
                        }
                    }

                    persistFinishedChaptersToDb(newlyFinishedItems, effectiveIncognito)

                    withContext(Dispatchers.IO) {
                        if (newlyFinishedItems.none { it.chapter.id == currentItem.chapter.id }) {
                            val targetChapter = currentItem.chapter
                            runCatching {
                                updateChapter.await(
                                    ChapterUpdate(
                                        id = targetChapter.id,
                                        read = targetChapter.read,
                                        lastPageRead = progressPercent,
                                    ),
                                )
                            }.onFailure { error ->
                                // Persisting failed: roll the in-memory progress back so the
                                // UI doesn't claim a position that was never stored.
                                currentItem.chapter = targetChapter.copy(lastPageRead = previousLastPageRead)
                                logcat(LogPriority.ERROR, error) {
                                    "Failed to persist novel reading position; rolled back in-memory value"
                                }
                            }
                        }

                        if (NovelSessionPersistencePolicy.shouldPersistHistory(effectiveIncognito)) {
                            upsertHistory.await(HistoryUpdate(currentItem.chapter.id, Date(), elapsedDeltaMs))
                        }

                        val downloadAheadAmount = downloadPreferences.autoDownloadWhileReading.get()
                        if (downloadAheadAmount > 0 && allChapters.isNotEmpty()) {
                            val currAllIdx = allChapters.indexOfFirst { it.id == currentItem.chapter.id }
                            if (currAllIdx != -1) {
                                val seenUnits = HashSet<Int>()
                                currentStitch.firstOrNull { it.chapterId == currentItem.chapter.id }?.unit?.let(seenUnits::add)
                                val toDownload = allChapters.drop(currAllIdx + 1)
                                    .filter { ch ->
                                        val unit = currentStitch.firstOrNull { it.chapterId == ch.id }?.unit
                                        val unitOk = unit == null || seenUnits.add(unit)
                                        unitOk &&
                                            !ch.read &&
                                            !NovelDownloadManager.isChapterDownloaded(ch.mangaId, ch.id) &&
                                            !NovelDownloadManager.isChapterDownloading(ch.id)
                                    }
                                    .take(downloadAheadAmount)
                                toDownload.groupBy { it.mangaId }.forEach { (targetMangaId, targetChapters) ->
                                    val targetManga = mangaById[targetMangaId] ?: manga
                                    if (targetManga != null) {
                                        NovelDownloadManager.downloadChapters(targetManga, targetChapters)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Persist exact scroll position immediately on exit even if user presses Back before debounce fires
            DisposableEffect(Unit) {
                onDispose {
                    if (isTtsPlaying && pendingScreenSyncTarget != null) {
                        return@onDispose
                    }
                    val firstIdx = lazyListState.firstVisibleItemIndex
                    val scrollOffset = lazyListState.firstVisibleItemScrollOffset.coerceAtLeast(0)
                    val firstEntry = renderEntries.getOrNull(firstIdx) ?: return@onDispose
                    val item = firstEntry.chapterState
                    val exitManga = mangaById[item.chapter.mangaId] ?: manga
                    val exitIncognito = incognitoMode || getIncognitoState.await(exitManga?.source)
                    if (!NovelSessionPersistencePolicy.shouldPersistProgress(exitIncognito)) {
                        return@onDispose
                    }
                    if (pendingScrollRestoreChapterId != null ||
                        pendingRatioRestore != null ||
                        item.isLoading ||
                        item.isTranslating ||
                        item.error != null ||
                        item.chapter.read
                    ) {
                        return@onDispose
                    }
                    val (ratio, percent) = when (firstEntry) {
                        is NovelRenderEntry.Block -> {
                            val denom = (firstEntry.totalBlocks - 1).coerceAtLeast(1)
                            val r = (firstEntry.blockIndex.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
                            val pct = if (firstEntry.blockIndex == 0 && scrollOffset < 40) {
                                0L
                            } else {
                                (r * 100f).roundToInt().coerceIn(1, 99).toLong()
                            }
                            r to pct
                        }
                        else -> 0f to 0L
                    }
                    if (NovelSessionPersistencePolicy.shouldPersistScrollPrefs(exitIncognito)) {
                        if (percent == 0L) {
                            prefs.edit().remove("pos_${item.chapter.id}").apply()
                        } else {
                            prefs.edit()
                                .putString("pos_${item.chapter.id}", "$ratio|$scrollOffset|${System.currentTimeMillis()}")
                                .apply()
                        }
                    }
                    val chapterId = item.chapter.id
                    val isRead = item.chapter.read
                    exitSaveScope.launch {
                        runCatching {
                            updateChapter.await(
                                ChapterUpdate(
                                    id = chapterId,
                                    read = isRead,
                                    lastPageRead = percent,
                                ),
                            )
                        }
                    }
                }
            }

            // Color scheme resolution based on ReaderTheme
            val isDark = isSystemInDarkTheme()
            val isUiDark = when (readerTheme) {
                ReaderTheme.DEFAULT -> isDark
                ReaderTheme.LIGHT -> false
                ReaderTheme.SEPIA -> false
                ReaderTheme.AMOLED -> true
            }

            val resolvedBg = when (readerTheme) {
                ReaderTheme.DEFAULT -> if (isDark) Color(0xFF121212) else Color(0xFFFFFFFF)
                ReaderTheme.LIGHT -> Color(0xFFFFFFFF)
                ReaderTheme.SEPIA -> Color(0xFFFBF0D9)
                ReaderTheme.AMOLED -> Color(0xFF000000)
            }
            val resolvedTextColor = when (readerTheme) {
                ReaderTheme.DEFAULT -> if (isDark) Color(0xFFE0E0E0) else Color(0xFF1C1B1F)
                ReaderTheme.LIGHT -> Color(0xFF1C1B1F)
                ReaderTheme.SEPIA -> Color(0xFF4A3525)
                ReaderTheme.AMOLED -> Color(0xFFDCDCDC)
            }

            val novelUiPrefs = remember { Injekt.get<eu.kanade.domain.ui.UiPreferences>() }
            val novelGlassModePref by novelUiPrefs.glassMode.changes().collectAsState(initial = novelUiPrefs.glassMode.get())
            val novelLegacyGlass by novelUiPrefs.glassEnabled.changes().collectAsState(initial = novelUiPrefs.glassEnabled.get())
            val novelEffectiveGlass = tachiyomi.presentation.core.components.material.resolveEffectiveGlassMode(
                configured = tachiyomi.presentation.core.components.material.GlassMode.fromPreference(
                    raw = novelGlassModePref,
                    legacyEnabled = novelLegacyGlass,
                ),
                isTablet = eu.kanade.presentation.util.isTabletUi(),
                isPowerSaving = eu.kanade.presentation.theme.powerSaving(),
                apiLevel = android.os.Build.VERSION.SDK_INT,
            )
            val novelUseGlass = novelEffectiveGlass != tachiyomi.presentation.core.components.material.GlassMode.OFF
            val uiBgColor = when (readerTheme) {
                ReaderTheme.DEFAULT -> if (isDark) {
                    Color(if (novelUseGlass) 0xF7181818 else 0xFF181818)
                } else {
                    Color(if (novelUseGlass) 0xF7FFFFFF else 0xFFFFFFFF)
                }
                ReaderTheme.LIGHT -> Color(if (novelUseGlass) 0xF7FFFFFF else 0xFFFFFFFF)
                ReaderTheme.SEPIA -> Color(if (novelUseGlass) 0xF7FBF0D9 else 0xFFFBF0D9)
                ReaderTheme.AMOLED -> Color(if (novelUseGlass) 0xFA000000 else 0xFF000000)
            }
            val uiSurfaceColor = when (readerTheme) {
                ReaderTheme.DEFAULT -> if (isDark) {
                    Color(if (novelUseGlass) 0xFA202020 else 0xFF222222)
                } else {
                    Color(if (novelUseGlass) 0xFAFFFFFF else 0xFFFFFFFF)
                }
                ReaderTheme.LIGHT -> Color(if (novelUseGlass) 0xFAFFFFFF else 0xFFFFFFFF)
                ReaderTheme.SEPIA -> Color(if (novelUseGlass) 0xFAF7EEDB else 0xFFF7EEDB)
                ReaderTheme.AMOLED -> Color(if (novelUseGlass) 0xFC141414 else 0xFF161616)
            }
            val uiTextColor = when (readerTheme) {
                ReaderTheme.DEFAULT -> if (isDark) Color(0xFFEDEDED) else Color(0xFF1C1B1F)
                ReaderTheme.LIGHT -> Color(0xFF1C1B1F)
                ReaderTheme.SEPIA -> Color(0xFF4A3525)
                ReaderTheme.AMOLED -> Color(0xFFEDEDED)
            }
            val uiSubtextColor = when (readerTheme) {
                ReaderTheme.DEFAULT -> if (isDark) Color(0xFFA0A0A0) else Color(0xFF666666)
                ReaderTheme.LIGHT -> Color(0xFF666666)
                ReaderTheme.SEPIA -> Color(0xFF7A604D)
                ReaderTheme.AMOLED -> Color(0xFFA0A0A0)
            }
            val uiIconTint = when (readerTheme) {
                ReaderTheme.DEFAULT -> if (isDark) Color.White else Color(0xFF1C1B1F)
                ReaderTheme.LIGHT -> Color(0xFF1C1B1F)
                ReaderTheme.SEPIA -> Color(0xFF4A3525)
                ReaderTheme.AMOLED -> Color.White
            }

            LaunchedEffect(menuVisible, isUiDark) {
                if (menuVisible) {
                    insetsController.show(WindowInsetsCompat.Type.systemBars())
                    insetsController.isAppearanceLightStatusBars = !isUiDark
                    insetsController.isAppearanceLightNavigationBars = !isUiDark
                } else {
                    insetsController.hide(WindowInsetsCompat.Type.systemBars())
                    insetsController.systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(resolvedBg),
            ) {
                // Reading content (Edge to Edge)
                if (renderEntries.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                } else {
                    val baseBodyLarge = MaterialTheme.typography.bodyLarge
                    val paragraphTextStyle = remember(baseBodyLarge, fontSize, lineHeightMultiplier, fontFamilyChoice, justifyText) {
                        baseBodyLarge.copy(
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * lineHeightMultiplier).sp,
                            fontFamily = fontFamilyChoice.family,
                            textAlign = if (justifyText) TextAlign.Justify else TextAlign.Start,
                        )
                    }
                    val currentMenuVisible by rememberUpdatedState(menuVisible)
                    val currentHideThresholdPx by rememberUpdatedState(hideThresholdPx)
                    val currentIsTtsPlaying by rememberUpdatedState(isTtsPlaying)
                    val currentActiveTtsChapterId by rememberUpdatedState(activeTtsChapterId)
                    val currentActiveTtsBlockStart by rememberUpdatedState(activeTtsBlockStart)
                    var accumulatedUserScrollY by remember { mutableFloatStateOf(0f) }

                    LaunchedEffect(menuVisible) {
                        if (!menuVisible) {
                            accumulatedUserScrollY = 0f
                        }
                    }

                    val menuHideNestedScroll = remember {
                        object : NestedScrollConnection {
                            override fun onPostScroll(
                                consumed: Offset,
                                available: Offset,
                                source: NestedScrollSource,
                            ): Offset {
                                if (source == NestedScrollSource.UserInput) {
                                    val hideResult = NovelSessionPersistencePolicy.evaluateScrollMenuHide(
                                        menuVisible = currentMenuVisible,
                                        accumulatedDeltaPx = accumulatedUserScrollY,
                                        deltaYPx = consumed.y,
                                        thresholdPx = currentHideThresholdPx,
                                    )
                                    accumulatedUserScrollY = hideResult.nextAccumulatedDeltaPx
                                    if (hideResult.shouldHideMenu) {
                                        menuVisible = false
                                    }
                                    if (abs(consumed.y) > 4f) {
                                        pendingScreenSyncTarget = null
                                        if (currentIsTtsPlaying) {
                                            val chapId = currentActiveTtsChapterId
                                            val blkStart = currentActiveTtsBlockStart
                                            if (chapId != null && blkStart >= 0) {
                                                val activeIdx = renderEntries.indexOfFirst {
                                                    it is NovelRenderEntry.Block &&
                                                        it.chapterState.chapter.id == chapId &&
                                                        it.blockIndex == blkStart
                                                }
                                                val activeVisible = activeIdx != -1 &&
                                                    lazyListState.layoutInfo.visibleItemsInfo.any { it.index == activeIdx }
                                                if (!activeVisible) {
                                                    ttsFollowSuppressed = true
                                                }
                                            }
                                        }
                                    }
                                }
                                return Offset.Zero
                            }

                            override suspend fun onPreFling(available: Velocity): Velocity {
                                if (currentMenuVisible &&
                                    abs(available.y) > 150f &&
                                    (lazyListState.canScrollForward || lazyListState.canScrollBackward)
                                ) {
                                    accumulatedUserScrollY = 0f
                                    menuVisible = false
                                }
                                return Velocity.Zero
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(menuHideNestedScroll),
                    ) {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    menuVisible = !menuVisible
                                },
                            contentPadding = PaddingValues(
                                top = 48.dp,
                                bottom = 96.dp,
                            ),
                        ) {
                            items(
                                items = renderEntries,
                                key = { it.key },
                                contentType = { it.contentType },
                            ) { entry ->
                                when (entry) {
                                    is NovelRenderEntry.Header -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = horizontalMarginDp.dp)
                                                .padding(top = 16.dp, bottom = 20.dp),
                                        ) {
                                            if (entry.showTopDivider) {
                                                HorizontalDivider(
                                                    modifier = Modifier.padding(vertical = 32.dp),
                                                    color = resolvedTextColor.copy(alpha = 0.2f),
                                                )
                                            }
                                            Text(
                                                text = entry.chapterState.chapter.name,
                                                style = MaterialTheme.typography.titleLarge.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = fontFamilyChoice.family,
                                                ),
                                                color = if (readerTheme == ReaderTheme.DEFAULT) MaterialTheme.colorScheme.primary else resolvedTextColor,
                                                modifier = Modifier.fillMaxWidth(),
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }

                                    is NovelRenderEntry.Status -> {
                                        val item = entry.chapterState
                                        val errorMessage = item.error
                                        when {
                                            item.isLoading || item.isTranslating -> {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = horizontalMarginDp.dp, vertical = 40.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                ) {
                                                    CircularProgressIndicator()
                                                    Spacer(modifier = Modifier.height(12.dp))
                                                    Text(
                                                        text = if (item.isTranslating) {
                                                            stringResource(ATMR.strings.novel_translating_chapter)
                                                        } else {
                                                            stringResource(ATMR.strings.novel_loading_chapter)
                                                        },
                                                        color = resolvedTextColor,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                    )
                                                }
                                            }
                                            errorMessage != null -> {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = horizontalMarginDp.dp, vertical = 24.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                ) {
                                                    Text(
                                                        text = stringResource(ATMR.strings.novel_reader_error_prefix, errorMessage),
                                                        color = MaterialTheme.colorScheme.error,
                                                    )
                                                    Spacer(modifier = Modifier.height(8.dp))
                                                    Button(onClick = {
                                                        item.isLoading = true
                                                        item.error = null
                                                        loadChapterContent(item)
                                                    }) {
                                                        Text(stringResource(MR.strings.action_retry))
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    is NovelRenderEntry.Block -> {
                                        val blockText = entry.text
                                        if (entry.isImage) {
                                            val imgUrl = blockText.removePrefix("[[IMG:").removeSuffix("]]").trim()
                                            AsyncImage(
                                                model = imgUrl,
                                                contentDescription = null,
                                                contentScale = ContentScale.FillWidth,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(
                                                        horizontal = horizontalMarginDp.dp,
                                                        vertical = (paragraphSpacingDp / 2f).dp,
                                                    )
                                                    .clip(RoundedCornerShape(8.dp)),
                                            )
                                        } else {
                                            val isTtsHighlighted = isTtsPlaying &&
                                                entry.chapterState.chapter.id == activeTtsChapterId &&
                                                activeTtsBlockStart >= 0 &&
                                                entry.blockIndex in activeTtsBlockStart..activeTtsBlockEnd
                                            val bottomPad = if (entry.blockIndex == entry.totalBlocks - 1) {
                                                (paragraphSpacingDp + 16f).dp
                                            } else {
                                                paragraphSpacingDp.dp
                                            }
                                            Text(
                                                text = blockText,
                                                style = paragraphTextStyle,
                                                color = resolvedTextColor,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = horizontalMarginDp.dp)
                                                    .then(
                                                        if (isTtsHighlighted) {
                                                            Modifier
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                                        } else {
                                                            Modifier
                                                        },
                                                    )
                                                    .padding(bottom = bottomPad),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val novelHairlineBorder = if (novelUseGlass) {
                    if (readerTheme == ReaderTheme.LIGHT || readerTheme == ReaderTheme.SEPIA) {
                        uiSubtextColor.copy(alpha = 0.22f)
                    } else {
                        Color.White.copy(alpha = 0.14f)
                    }
                } else {
                    uiSubtextColor.copy(alpha = 0.20f)
                }
                var showJumpChapterDialog by remember { mutableStateOf(false) }

                // Clean edge-to-edge Glass Top Bar (strictly clipped, never overlaps icons)
                AnimatedVisibility(
                    visible = menuVisible,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter),
                ) {
                    Surface(
                        color = uiBgColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(width = 0.dp, color = Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {},
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .height(64.dp)
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = { finish() }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = stringResource(MR.strings.action_bar_up_description),
                                        tint = uiIconTint,
                                    )
                                }

                                // Standardized hierarchy matching Manga: Work title on top, Chapter index & title below (tap to jump)
                                val topChapterIdx = allChapters.indexOfFirst { it.id == currentVisibleChapter?.id }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = allChapters.size > 1) { showJumpChapterDialog = true }
                                        .clipToBounds()
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = manga?.title ?: stringResource(ATMR.strings.novels),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = uiTextColor,
                                    )
                                    val chapTitle = currentVisibleChapter?.name?.takeIf { it.isNotBlank() }
                                    val subtitleText = when {
                                        allChapters.isNotEmpty() && topChapterIdx != -1 && chapTitle != null ->
                                            "Cap. ${topChapterIdx + 1}/${allChapters.size} · $chapTitle"
                                        allChapters.isNotEmpty() && topChapterIdx != -1 ->
                                            "Cap. ${topChapterIdx + 1}/${allChapters.size}"
                                        else -> chapTitle
                                    }
                                    subtitleText?.let {
                                        Text(
                                            text = it,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = uiSubtextColor,
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(end = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    // Font / Theme Settings Button
                                    IconButton(onClick = { showSettingsDialog = true }) {
                                        Icon(
                                            imageVector = Icons.Outlined.FormatSize,
                                            contentDescription = stringResource(ATMR.strings.novel_customize_reading),
                                            tint = uiIconTint,
                                        )
                                    }

                                    // Compact Translation Toggle Pill
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(
                                                if (isTranslated) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                } else {
                                                    uiSubtextColor.copy(alpha = 0.12f)
                                                },
                                            )
                                            .border(
                                                width = 0.75.dp,
                                                color = if (isTranslated) {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                                } else {
                                                    novelHairlineBorder
                                                },
                                                shape = RoundedCornerShape(50),
                                            )
                                            .clickable {
                                                if (isTtsPlaying || pausedTtsSession != null) {
                                                    audioPlayer?.stop(resetProgress = true)
                                                    pausedTtsSession = null
                                                    activeTtsChapterId = null
                                                    activeTtsBlockStart = -1
                                                    activeTtsBlockEnd = -1
                                                    activeTtsChunks = emptyList()
                                                    pendingScreenSyncTarget = null
                                                }
                                                val firstEntry = renderEntries.getOrNull(lazyListState.firstVisibleItemIndex)
                                                if (firstEntry is NovelRenderEntry.Block) {
                                                    val denom = (firstEntry.totalBlocks - 1).coerceAtLeast(1)
                                                    val ratio = (firstEntry.blockIndex.toFloat() / denom.toFloat()).coerceIn(0f, 1f)
                                                    pendingRatioRestore = firstEntry.chapterState.chapter.id to ratio
                                                }
                                                isTranslated = !isTranslated
                                                if (isTranslated) {
                                                    loadedChapters.forEach { item ->
                                                        if (item.translatedBlocks.isEmpty() && item.originalText != null && !item.isTranslating) {
                                                            val itemManga = mangaById[item.chapter.mangaId] ?: manga
                                                            val seriesTitle = itemManga?.title.orEmpty()
                                                            val workKey = itemManga?.let {
                                                                eu.kanade.translation.translator.ComicTranslationContext.workKeyFor(it.source, it.id)
                                                            }.orEmpty()
                                                            val novelSource = itemManga?.let { sourceManager.get(it.source) as? INovelSource }
                                                            val baseUrl = (novelSource as? NovelSourceWrapper)?.baseUrl
                                                            val orig = item.originalText!!
                                                            scope.launch(Dispatchers.IO) {
                                                                val cached = NovelTranslator.getCached(
                                                                    chapterId = item.chapter.id,
                                                                    seriesTitle = seriesTitle,
                                                                    originalText = orig,
                                                                    workKey = workKey,
                                                                )
                                                                if (cached != null) {
                                                                    val cleanTranslated = formatNovelText(cached, baseUrl)
                                                                    val transBlocks = splitNovelBlocks(cleanTranslated)
                                                                    withContext(Dispatchers.Main) {
                                                                        item.translatedText = cleanTranslated
                                                                        item.translatedBlocks = transBlocks
                                                                    }
                                                                } else {
                                                                    withContext(Dispatchers.Main) {
                                                                        item.isTranslating = true
                                                                    }
                                                                    try {
                                                                        val translated = NovelTranslator.translate(
                                                                            chapterId = item.chapter.id,
                                                                            text = orig,
                                                                            seriesTitle = seriesTitle,
                                                                            workKey = workKey,
                                                                        )
                                                                        val cleanTranslated = formatNovelText(translated, baseUrl)
                                                                        val transBlocks = splitNovelBlocks(cleanTranslated)
                                                                        withContext(Dispatchers.Main) {
                                                                            item.translatedText = cleanTranslated
                                                                            item.translatedBlocks = transBlocks
                                                                            item.isTranslating = false
                                                                        }
                                                                    } catch (e: CancellationException) {
                                                                        throw e
                                                                    } catch (e: Exception) {
                                                                        withContext(Dispatchers.Main) {
                                                                            item.isTranslating = false
                                                                            toast(e.message ?: "Erro ao traduzir capítulo")
                                                                        }
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Translate,
                                            contentDescription = stringResource(ATMR.strings.manga_translate),
                                            tint = if (isTranslated) MaterialTheme.colorScheme.primary else uiSubtextColor,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = if (isTranslated) "PT" else "ORIG",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isTranslated) MaterialTheme.colorScheme.primary else uiSubtextColor,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                thickness = 0.75.dp,
                                color = novelHairlineBorder,
                            )
                        }
                    }
                }

                // Floating Liquid Glass Bottom Controls (Matches Manga Reader aesthetic)
                AnimatedVisibility(
                    visible = menuVisible,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    val currentChapter = currentVisibleChapter
                    val currentIdx = allChapters.indexOfFirst { it.id == currentChapter?.id }
                    val chapterProgress by remember(currentChapter?.id) {
                        derivedStateOf {
                            val entries = renderEntries
                            val activeId = currentChapter?.id ?: return@derivedStateOf Triple(0, 1, 0)
                            val firstBlockIdx = entries.indexOfFirst {
                                it is NovelRenderEntry.Block && it.chapterState.chapter.id == activeId
                            }
                            if (firstBlockIdx == -1) {
                                Triple(0, 1, 0)
                            } else {
                                val firstVisible = entries.getOrNull(lazyListState.firstVisibleItemIndex)
                                val blockCount = (entries[firstBlockIdx] as NovelRenderEntry.Block).totalBlocks.coerceAtLeast(1)
                                val currentBlock = if (firstVisible is NovelRenderEntry.Block && firstVisible.chapterState.chapter.id == activeId) {
                                    firstVisible.blockIndex.coerceIn(0, blockCount - 1)
                                } else {
                                    0
                                }
                                Triple(currentBlock, blockCount, firstBlockIdx)
                            }
                        }
                    }
                    val (activeBlockIdx, activeBlockCount, activeFirstBlockEntryIdx) = chapterProgress
                    var sliderValue by remember(currentChapter?.id, activeBlockIdx) { mutableFloatStateOf(activeBlockIdx.toFloat()) }

                    val bottomScrimBrush = remember(uiBgColor) {
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.35f to uiBgColor.copy(alpha = 0.72f),
                            1f to uiBgColor.copy(alpha = 0.96f),
                        )
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bottomScrimBrush)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // Row 1: Floating Current-Chapter Progress Pill (matches Manga Reader)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = uiSurfaceColor,
                                border = androidx.compose.foundation.BorderStroke(0.75.dp, novelHairlineBorder),
                                shadowElevation = 6.dp,
                            ) {
                                IconButton(
                                    onClick = {
                                        if (currentIdx > 0) {
                                            navigateToChapter(allChapters[currentIdx - 1])
                                        }
                                    },
                                    enabled = currentIdx > 0,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SkipPrevious,
                                        contentDescription = stringResource(MR.strings.action_previous_chapter),
                                        tint = if (currentIdx > 0) uiIconTint else uiSubtextColor.copy(alpha = 0.35f),
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(28.dp),
                                color = uiSurfaceColor,
                                border = androidx.compose.foundation.BorderStroke(0.75.dp, novelHairlineBorder),
                                shadowElevation = 6.dp,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    val displayedBlock = (sliderValue.roundToInt().coerceIn(0, activeBlockCount - 1)) + 1
                                    Box(contentAlignment = Alignment.CenterEnd) {
                                        Text(
                                            text = displayedBlock.toString(),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = uiTextColor,
                                        )
                                        // Reserve max width so slider does not shift as digits grow
                                        Text(
                                            text = activeBlockCount.toString(),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.Transparent,
                                        )
                                    }

                                    if (activeBlockCount > 1) {
                                        val activeColor = MaterialTheme.colorScheme.primary
                                        val inactiveColor = uiSubtextColor.copy(alpha = 0.25f)
                                        val maxBlockIndex = (activeBlockCount - 1).toFloat()
                                        val safeSliderVal = sliderValue.coerceIn(0f, maxBlockIndex)
                                        val chapterSliderState = androidx.compose.runtime.key(currentChapter?.id, activeBlockCount) {
                                            androidx.compose.material3.rememberSliderState(
                                                value = safeSliderVal,
                                                trackRange = 0f..maxBlockIndex,
                                            ).also { it.value = safeSliderVal }
                                        }
                                        Slider(
                                            state = chapterSliderState,
                                            onValueChange = { sliderValue = it },
                                            onValueChangeFinished = {
                                                val targetBlock = sliderValue.roundToInt().coerceIn(0, activeBlockCount - 1)
                                                val targetEntry = activeFirstBlockEntryIdx + targetBlock
                                                pendingScreenSyncTarget = null
                                                if (isTtsPlaying && (currentChapter?.id != activeTtsChapterId || targetBlock !in activeTtsBlockStart..activeTtsBlockEnd)) {
                                                    ttsFollowSuppressed = true
                                                }
                                                scope.launch {
                                                    if (targetEntry in renderEntries.indices) {
                                                        lazyListState.scrollToItem(targetEntry)
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                            thumb = {
                                                Box(
                                                    modifier = Modifier
                                                        .size(16.dp)
                                                        .clip(RoundedCornerShape(50))
                                                        .background(activeColor)
                                                        .border(2.dp, uiSurfaceColor, RoundedCornerShape(50)),
                                                )
                                            },
                                            track = { sliderState ->
                                                val range = sliderState.trackRange
                                                val span = range.endInclusive - range.start
                                                val fraction = if (span > 0f) {
                                                    ((sliderState.value - range.start) / span).coerceIn(0f, 1f)
                                                } else {
                                                    0f
                                                }
                                                androidx.compose.foundation.Canvas(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(6.dp),
                                                ) {
                                                    val cy = size.height / 2f
                                                    drawLine(
                                                        color = inactiveColor,
                                                        start = androidx.compose.ui.geometry.Offset(0f, cy),
                                                        end = androidx.compose.ui.geometry.Offset(size.width, cy),
                                                        strokeWidth = size.height,
                                                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                                    )
                                                    val activeEnd = size.width * fraction
                                                    if (activeEnd > 0f) {
                                                        drawLine(
                                                            color = activeColor,
                                                            start = androidx.compose.ui.geometry.Offset(0f, cy),
                                                            end = androidx.compose.ui.geometry.Offset(activeEnd, cy),
                                                            strokeWidth = size.height,
                                                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                                        )
                                                    }
                                                }
                                            },
                                        )
                                    } else {
                                        Spacer(Modifier.weight(1f))
                                    }

                                    Text(
                                        text = activeBlockCount.toString(),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = uiSubtextColor,
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(50),
                                color = uiSurfaceColor,
                                border = androidx.compose.foundation.BorderStroke(0.75.dp, novelHairlineBorder),
                                shadowElevation = 6.dp,
                            ) {
                                IconButton(
                                    onClick = {
                                        if (currentIdx != -1 && currentIdx + 1 < allChapters.size) {
                                            navigateToChapter(allChapters[currentIdx + 1])
                                        }
                                    },
                                    enabled = currentIdx != -1 && currentIdx + 1 < allChapters.size,
                                    modifier = Modifier.size(44.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SkipNext,
                                        contentDescription = stringResource(MR.strings.action_next_chapter),
                                        tint = if (currentIdx != -1 && currentIdx + 1 < allChapters.size) {
                                            uiIconTint
                                        } else {
                                            uiSubtextColor.copy(alpha = 0.35f)
                                        },
                                    )
                                }
                            }
                        }

                        // Row 2: Floating TTS Glass Pill
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = uiSurfaceColor,
                            border = androidx.compose.foundation.BorderStroke(0.75.dp, novelHairlineBorder),
                            shadowElevation = 6.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(uiSubtextColor.copy(alpha = 0.12f))
                                        .clickable { showAudioDialog = true }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = stringResource(ATMR.strings.novel_tts_title),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${stringResource(selectedVoice.title).substringBefore(" ")} • ${speechSpeed}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = uiTextColor,
                                    )
                                }

                                Button(
                                    onClick = { toggleTtsPlayback() },
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (isTtsPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (isTtsPlaying) stringResource(ATMR.strings.novel_tts_pause) else stringResource(ATMR.strings.novel_tts_listen),
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isTtsPlaying) stringResource(ATMR.strings.novel_tts_pause_short) else stringResource(ATMR.strings.novel_tts_listen_short),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                if (showJumpChapterDialog && allChapters.isNotEmpty()) {
                    var jumpInput by remember {
                        val current = allChapters.indexOfFirst { it.id == currentVisibleChapter?.id }
                        mutableStateOf(((current.coerceAtLeast(0)) + 1).toString())
                    }
                    AlertDialog(
                        onDismissRequest = { showJumpChapterDialog = false },
                        containerColor = uiSurfaceColor,
                        titleContentColor = uiTextColor,
                        textContentColor = uiTextColor,
                        title = { Text(stringResource(ATMR.strings.novel_jump_to_chapter_title)) },
                        text = {
                            androidx.compose.material3.OutlinedTextField(
                                value = jumpInput,
                                onValueChange = { raw -> jumpInput = raw.filter { it.isDigit() } },
                                label = {
                                    Text(stringResource(ATMR.strings.novel_jump_to_chapter_hint, allChapters.size))
                                },
                                singleLine = true,
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    val target = jumpInput.toIntOrNull()?.coerceIn(1, allChapters.size)
                                    if (target != null) {
                                        navigateToChapter(allChapters[target - 1])
                                    }
                                    showJumpChapterDialog = false
                                },
                            ) {
                                Text(stringResource(ATMR.strings.novel_jump_to_chapter_action))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showJumpChapterDialog = false }) {
                                Text(stringResource(MR.strings.action_cancel), color = uiSubtextColor)
                            }
                        },
                    )
                }
            }

            // Reader Customization Bottom Sheet (Tabbed, matches Manga Reader aesthetic)
            if (showSettingsDialog) {
                val settingsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                var selectedSettingsTab by remember { mutableIntStateOf(0) }
                val tabTitles = listOf(
                    MR.strings.pref_category_display,
                    MR.strings.pref_category_reading,
                    MR.strings.pref_category_general,
                )
                ModalBottomSheet(
                    onDismissRequest = { showSettingsDialog = false },
                    sheetState = settingsSheetState,
                    containerColor = uiSurfaceColor,
                    contentColor = uiTextColor,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 24.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(ATMR.strings.novel_reader_settings),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = uiTextColor,
                            )
                            IconButton(onClick = { showSettingsDialog = false }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(MR.strings.action_close),
                                    tint = uiSubtextColor,
                                )
                            }
                        }

                        PrimaryTabRow(
                            selectedTabIndex = selectedSettingsTab,
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary,
                            divider = { HorizontalDivider(color = uiSubtextColor.copy(alpha = 0.2f)) },
                        ) {
                            tabTitles.forEachIndexed { index, titleRes ->
                                Tab(
                                    selected = selectedSettingsTab == index,
                                    onClick = { selectedSettingsTab = index },
                                    text = {
                                        Text(
                                            text = stringResource(titleRes),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = if (selectedSettingsTab == index) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selectedSettingsTab == index) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                uiSubtextColor
                                            },
                                        )
                                    },
                                )
                            }
                        }

                        val sliderColors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = uiSubtextColor.copy(alpha = 0.3f),
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 24.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (selectedSettingsTab) {
                                0 -> {
                                    // Font Size Adjustment
                                    Column {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_font_size, fontSize.toInt()),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = uiTextColor,
                                        )
                                        Slider(
                                            value = fontSize,
                                            onValueChange = {
                                                fontSize = it
                                                prefs.edit().putFloat("font_size", it).apply()
                                            },
                                            valueRange = 13f..28f,
                                            steps = 15,
                                            colors = sliderColors,
                                        )
                                    }

                                    // Font Family Selection (FlowRow prevents narrow-word wrapping)
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_reader_font_family),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = uiTextColor,
                                        )
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            NovelFontFamily.entries.forEach { familyOption ->
                                                FilterChip(
                                                    selected = fontFamilyChoice == familyOption,
                                                    onClick = {
                                                        fontFamilyChoice = familyOption
                                                        prefs.edit().putString("font_family", familyOption.name).apply()
                                                    },
                                                    label = {
                                                        Text(
                                                            text = stringResource(familyOption.label),
                                                            style = MaterialTheme.typography.labelMedium,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                        )
                                                    },
                                                )
                                            }
                                        }
                                    }

                                    // Line Height
                                    Column {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_reader_line_height, lineHeightMultiplier),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = uiTextColor,
                                        )
                                        Slider(
                                            value = lineHeightMultiplier,
                                            onValueChange = {
                                                lineHeightMultiplier = it
                                                prefs.edit().putFloat("line_height_mult", it).apply()
                                            },
                                            valueRange = 1.2f..2.2f,
                                            colors = sliderColors,
                                        )
                                    }

                                    // Paragraph Spacing
                                    Column {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_reader_paragraph_spacing, paragraphSpacingDp.toInt()),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = uiTextColor,
                                        )
                                        Slider(
                                            value = paragraphSpacingDp,
                                            onValueChange = {
                                                paragraphSpacingDp = it
                                                prefs.edit().putFloat("paragraph_spacing", it).apply()
                                            },
                                            valueRange = 6f..28f,
                                            colors = sliderColors,
                                        )
                                    }

                                    // Side Margins
                                    Column {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_reader_side_margins, horizontalMarginDp.toInt()),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = uiTextColor,
                                        )
                                        Slider(
                                            value = horizontalMarginDp,
                                            onValueChange = {
                                                horizontalMarginDp = it
                                                prefs.edit().putFloat("horizontal_margin", it).apply()
                                            },
                                            valueRange = 10f..40f,
                                            colors = sliderColors,
                                        )
                                    }
                                }

                                1 -> {
                                    // Theme Selection
                                    Text(
                                        text = stringResource(ATMR.strings.novel_background_color),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = uiTextColor,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                    ) {
                                        ReaderTheme.entries.forEach { theme ->
                                            val isSelected = readerTheme == theme
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable {
                                                        readerTheme = theme
                                                        prefs.edit()
                                                            .putString("theme_name", theme.name)
                                                            .putInt("theme_index", theme.ordinal)
                                                            .apply()
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                            ) {
                                                val circleBg = when (theme) {
                                                    ReaderTheme.DEFAULT -> if (isDark) Color(0xFF1E1E1E) else Color(0xFFFFFFFF)
                                                    ReaderTheme.LIGHT -> Color(0xFFFFFFFF)
                                                    ReaderTheme.SEPIA -> Color(0xFFFBF0D9)
                                                    ReaderTheme.AMOLED -> Color(0xFF000000)
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(44.dp)
                                                        .clip(CircleShape)
                                                        .background(circleBg)
                                                        .border(
                                                            width = if (isSelected) 2.5.dp else 1.dp,
                                                            color = if (isSelected) MaterialTheme.colorScheme.primary else uiSubtextColor.copy(alpha = 0.4f),
                                                            shape = CircleShape,
                                                        ),
                                                )
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text(
                                                    text = stringResource(theme.title),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else uiSubtextColor,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    HorizontalDivider(color = uiSubtextColor.copy(alpha = 0.16f))
                                    Spacer(modifier = Modifier.height(4.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_reader_justify_text),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = uiTextColor,
                                        )
                                        Switch(
                                            checked = justifyText,
                                            onCheckedChange = {
                                                justifyText = it
                                                prefs.edit().putBoolean("justify_text", it).apply()
                                            },
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_reader_volume_scroll),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = uiTextColor,
                                        )
                                        Switch(
                                            checked = volumeScrollPref,
                                            onCheckedChange = {
                                                volumeScrollPref = it
                                                volumeKeysScrollEnabled = it
                                                prefs.edit().putBoolean("volume_keys_scroll", it).apply()
                                            },
                                        )
                                    }
                                }

                                2 -> {
                                    Text(
                                        text = stringResource(ATMR.strings.novel_voice_and_narration),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Surface(
                                        onClick = {
                                            showSettingsDialog = false
                                            showAudioDialog = true
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = uiSubtextColor.copy(alpha = 0.10f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Settings,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                text = stringResource(
                                                    ATMR.strings.novel_configure_voice,
                                                    stringResource(selectedVoice.title).substringBefore(" "),
                                                    speechSpeed,
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = uiTextColor,
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(4.dp))
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = {
                                            showSettingsDialog = false
                                            showEpubExportDialog = true
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = stringResource(ATMR.strings.novel_epub_export_downloaded),
                                            modifier = Modifier.padding(vertical = 4.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showEpubExportDialog) {
                val currentManga = manga
                if (currentManga != null) {
                    val fallbackMap = loadedChapters.mapNotNull { item ->
                        item.originalText?.takeIf { it.isNotBlank() }?.let { item.chapter.id to it }
                    }.toMap()
                    eu.kanade.presentation.manga.components.NovelEpubExportDialog(
                        manga = currentManga,
                        chapters = allChapters,
                        initialPreferTranslated = isTranslated,
                        fallbackChaptersContent = fallbackMap,
                        onDismiss = { showEpubExportDialog = false },
                        onConfirm = { options ->
                            showEpubExportDialog = false
                            toast(ATMR.strings.novel_epub_generating)
                            scope.launch {
                                val result = eu.kanade.tachiyomi.extension.novel.epub.NovelEpubExporter.exportNovelToEpub(
                                    context = this@NovelReaderActivity,
                                    manga = currentManga,
                                    chapters = allChapters,
                                    preferTranslated = options.preferTranslated,
                                    fallbackChaptersContent = fallbackMap,
                                )
                                result.onSuccess { export ->
                                    if (export.savedToFolder) {
                                        toast(ATMR.strings.novel_epub_saved)
                                    } else {
                                        toast(ATMR.strings.novel_epub_ready_to_share_only)
                                    }
                                    eu.kanade.tachiyomi.extension.novel.epub.NovelEpubExporter.shareEpub(this@NovelReaderActivity, export.file)
                                }.onFailure { err ->
                                    val errorMessage = err.message
                                    if (errorMessage.isNullOrBlank()) {
                                        toast(ATMR.strings.novel_epub_export_failed)
                                    } else {
                                        toast(errorMessage)
                                    }
                                }
                            }
                        },
                    )
                } else {
                    showEpubExportDialog = false
                }
            }

            // TTS Voice and Audio Configuration Bottom Sheet
            if (showAudioDialog) {
                val audioSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                ModalBottomSheet(
                    onDismissRequest = { showAudioDialog = false },
                    sheetState = audioSheetState,
                    containerColor = uiSurfaceColor,
                    contentColor = uiTextColor,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 32.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(ATMR.strings.novel_tts_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = uiTextColor,
                            )
                            IconButton(onClick = { showAudioDialog = false }) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = stringResource(MR.strings.action_close),
                                    tint = uiSubtextColor,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = stringResource(ATMR.strings.novel_tts_narrator_voice),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))

                        NovelTtsVoice.entries.forEach { voice ->
                            val isSelected = selectedVoice == voice
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        selectedVoice = voice
                                        prefs.edit().putString("novel_tts_voice", voice.id).apply()
                                        if (isTtsPlaying) {
                                            audioPlayer?.updateVoiceOrSpeed(voice, speechSpeed, isTranslated)
                                        }
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        selectedVoice = voice
                                        prefs.edit().putString("novel_tts_voice", voice.id).apply()
                                        if (isTtsPlaying) {
                                            audioPlayer?.updateVoiceOrSpeed(voice, speechSpeed, isTranslated)
                                        }
                                    },
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Column {
                                    Text(
                                        text = stringResource(voice.title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = uiTextColor,
                                    )
                                    Text(
                                        text = stringResource(voice.subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = uiSubtextColor,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = uiSubtextColor.copy(alpha = 0.2f))
                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = stringResource(ATMR.strings.novel_tts_reading_speed, speechSpeed),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            listOf(0.8f, 1.0f, 1.2f, 1.4f, 1.6f).forEach { speedOption ->
                                val isSpeedSelected = kotlin.math.abs(speechSpeed - speedOption) < 0.05f
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isSpeedSelected) MaterialTheme.colorScheme.primary
                                            else uiSubtextColor.copy(alpha = 0.12f)
                                        )
                                        .clickable {
                                            speechSpeed = speedOption
                                            prefs.edit().putFloat("novel_tts_speed", speedOption).apply()
                                            if (isTtsPlaying) {
                                                audioPlayer?.updateVoiceOrSpeed(selectedVoice, speedOption, isTranslated)
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "${speedOption}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSpeedSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSpeedSelected) MaterialTheme.colorScheme.onPrimary else uiTextColor,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = uiSubtextColor.copy(alpha = 0.2f))
                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(ATMR.strings.novel_reader_auto_advance_chapters),
                                style = MaterialTheme.typography.bodyMedium,
                                color = uiTextColor,
                            )
                            Switch(
                                checked = autoAdvanceTts,
                                onCheckedChange = {
                                    autoAdvanceTts = it
                                    prefs.edit().putBoolean("novel_tts_auto_advance", it).apply()
                                },
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (sleepTimerMinutes > 0) "Sleep Timer (${sleepTimerMinutes} min restantes)" else "Sleep Timer (Desligar narração)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            listOf(0, 15, 30, 45, 60).forEach { mins ->
                                val isTimerSelected = sleepTimerMinutes == mins
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (isTimerSelected) MaterialTheme.colorScheme.primary
                                            else uiSubtextColor.copy(alpha = 0.12f),
                                        )
                                        .clickable {
                                            sleepTimerMinutes = mins
                                            audioPlayer?.setSleepTimer(mins)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (mins == 0) "Off" else "${mins}m",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isTimerSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isTimerSelected) MaterialTheme.colorScheme.onPrimary else uiTextColor,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(ATMR.strings.novel_tts_background_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = uiSubtextColor.copy(alpha = 0.8f),
                        )
                    }
                }
            }
        }
    }
}
