package eu.kanade.tachiyomi.ui.home

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabNavigator
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.util.Screen
import eu.kanade.presentation.util.isTabletUi
import eu.kanade.tachiyomi.ui.browse.BrowseTab
import eu.kanade.tachiyomi.ui.download.DownloadQueueScreen
import eu.kanade.tachiyomi.ui.history.HistoryTab
import eu.kanade.tachiyomi.ui.library.LibraryTab
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import eu.kanade.tachiyomi.ui.more.MoreTab
import eu.kanade.tachiyomi.ui.updates.UpdatesTab
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import soup.compose.material.motion.animation.materialFadeThroughIn
import soup.compose.material.motion.animation.materialFadeThroughOut
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.NavigationRail
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.pluralStringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

object HomeScreen : Screen() {

    private val librarySearchEvent = Channel<String>()
    private val openTabEvent = Channel<Tab>()
    private val showBottomNavEvent = Channel<Boolean>()

    @Suppress("ConstPropertyName")
    private const val TabFadeDuration = 220

    @Suppress("ConstPropertyName")
    private const val TabNavigatorKey = "HomeTabs"

    private val TABS = listOf(
        LibraryTab,
        UpdatesTab,
        HistoryTab,
        BrowseTab,
        MoreTab,
    )

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        TabNavigator(
            tab = LibraryTab,
            key = TabNavigatorKey,
        ) { tabNavigator ->
            // Provide usable navigator to content screen
            CompositionLocalProvider(LocalNavigator provides navigator) {
                val glassMode = tachiyomi.presentation.core.components.material.LocalGlassMode.current
                val useGlass = glassMode != tachiyomi.presentation.core.components.material.GlassMode.OFF
                val fullGlass = glassMode == tachiyomi.presentation.core.components.material.GlassMode.FULL &&
                    !isTabletUi()
                val targetTabIndex = TABS.indexOfFirst { it == tabNavigator.current }.coerceAtLeast(0)
                val activeTabAnim = animateFloatAsState(
                    targetValue = targetTabIndex.toFloat(),
                    animationSpec = tween(150),
                    label = "activeTab",
                )
                Scaffold(
                    startBar = {
                        if (isTabletUi()) {
                            NavigationRail {
                                TABS.fastForEach {
                                    NavigationRailItem(it)
                                }
                            }
                        }
                    },
                    bottomBar = {
                        if (!isTabletUi()) {
                            val bottomNavVisible by produceState(initialValue = true) {
                                showBottomNavEvent.receiveAsFlow().collectLatest { value = it }
                            }
                            AnimatedVisibility(
                                visible = bottomNavVisible,
                                enter = expandVertically(),
                                exit = shrinkVertically(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                                        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val shape = RoundedCornerShape(33.dp)
                                    val colors = MaterialTheme.colorScheme
                                    val isDarkSurface = colors.surface.luminance() < 0.5f
                                    val glassSurfaceAlpha = when {
                                        fullGlass -> if (isDarkSurface) .90f else .92f
                                        useGlass -> .95f
                                        else -> 1f
                                    }
                                    val pillBorder = remember(useGlass, colors, isDarkSurface) {
                                        Brush.verticalGradient(
                                            if (useGlass) {
                                                listOf(
                                                    colors.onSurface.copy(alpha = if (isDarkSurface) .24f else .14f),
                                                    colors.primary.copy(alpha = if (isDarkSurface) .18f else .14f),
                                                )
                                            } else {
                                                listOf(colors.outlineVariant, colors.outlineVariant)
                                            },
                                        )
                                    }
                                    val pillSheen = remember(useGlass, colors, isDarkSurface) {
                                        if (useGlass) {
                                            Brush.verticalGradient(
                                                listOf(
                                                    colors.onSurface.copy(alpha = if (isDarkSurface) .065f else .04f),
                                                    Color.Transparent,
                                                    colors.primary.copy(alpha = if (isDarkSurface) .035f else .02f),
                                                ),
                                            )
                                        } else {
                                            null
                                        }
                                    }
                                    val activeFillBrush = remember(colors, isDarkSurface) {
                                        Brush.verticalGradient(
                                            if (isDarkSurface) {
                                                listOf(
                                                    colors.primary.copy(alpha = .40f),
                                                    colors.primary.copy(alpha = .24f),
                                                )
                                            } else {
                                                listOf(
                                                    colors.primary.copy(alpha = .18f),
                                                    colors.primary.copy(alpha = .10f),
                                                )
                                            },
                                        )
                                    }
                                    val activeBorderColor = if (isDarkSurface) {
                                        colors.primary.copy(alpha = .48f)
                                    } else {
                                        colors.primary.copy(alpha = .26f)
                                    }
                                    val surfaceFill = colors.surfaceContainer.copy(alpha = glassSurfaceAlpha)
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(66.dp)
                                            .shadow(
                                                elevation = if (useGlass) 14.dp else 4.dp,
                                                shape = shape,
                                                ambientColor = Color.Black.copy(alpha = .45f),
                                                spotColor = Color.Black.copy(alpha = .55f),
                                            )
                                            .clip(shape)
                                            .border(1.dp, pillBorder, shape),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .drawBehind {
                                                    drawRect(surfaceFill)
                                                    if (pillSheen != null) {
                                                        drawRect(pillSheen)
                                                    }
                                                    val cell = size.width / TABS.size
                                                    val index = if (layoutDirection == LayoutDirection.Rtl) {
                                                        TABS.lastIndex - activeTabAnim.value
                                                    } else {
                                                        activeTabAnim.value
                                                    }
                                                    val vInset = 6.dp.toPx()
                                                    val hInset = cell * .06f
                                                    val indicatorTopLeft = Offset(index * cell + hInset, vInset)
                                                    val indicatorSize = Size(cell - hInset * 2f, size.height - vInset * 2f)
                                                    val corner = CornerRadius(27.dp.toPx())
                                                    drawRoundRect(
                                                        brush = activeFillBrush,
                                                        topLeft = indicatorTopLeft,
                                                        size = indicatorSize,
                                                        cornerRadius = corner,
                                                    )
                                                    if (useGlass) {
                                                        drawRoundRect(
                                                            color = activeBorderColor,
                                                            topLeft = indicatorTopLeft,
                                                            size = indicatorSize,
                                                            cornerRadius = corner,
                                                            style = Stroke(width = 0.85.dp.toPx()),
                                                        )
                                                    }
                                                }
                                                .selectableGroup(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            TABS.fastForEach {
                                                NavigationBarItem(it)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    contentWindowInsets = WindowInsets(0),
                ) { contentPadding ->
                    Box(
                        modifier = Modifier
                            .padding(
                                top = contentPadding.calculateTopPadding(),
                                // Keep content clear of the NavigationRail on tablets.
                                start = contentPadding.calculateStartPadding(LocalLayoutDirection.current),
                            )
                            .consumeWindowInsets(contentPadding),
                    ) {
                        val currentTab = tabNavigator.current
                        tabNavigator.saveableState(key = "currentTab", currentTab) {
                            currentTab.Content()
                        }
                    }
                }
            }

            val goToLibraryTab = { tabNavigator.current = LibraryTab }

            BackHandler(enabled = tabNavigator.current != LibraryTab, onBack = goToLibraryTab)

            LaunchedEffect(tabNavigator.current) {
                showBottomNav(true)
            }

            LaunchedEffect(Unit) {
                launch {
                    librarySearchEvent.receiveAsFlow().collectLatest {
                        goToLibraryTab()
                        LibraryTab.search(it)
                    }
                }
                launch {
                    openTabEvent.receiveAsFlow().collectLatest {
                        tabNavigator.current = when (it) {
                            is Tab.Library -> LibraryTab
                            Tab.Updates -> UpdatesTab
                            Tab.History -> HistoryTab
                            is Tab.Browse -> {
                                if (it.toExtensions) {
                                    BrowseTab.showExtension()
                                }
                                BrowseTab
                            }
                            is Tab.More -> MoreTab
                        }

                        if (it is Tab.Library && it.mangaIdToOpen != null) {
                            navigator.push(MangaScreen(it.mangaIdToOpen))
                        }
                        if (it is Tab.More && it.toDownloads) {
                            if (it.toAnimeDownloads) {
                                navigator.push(eu.kanade.tachiyomi.ui.animedownload.AnimeDownloadQueueScreen)
                            } else {
                                navigator.push(DownloadQueueScreen)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun RowScope.NavigationBarItem(tab: eu.kanade.presentation.util.Tab) {
        val tabNavigator = LocalTabNavigator.current
        val navigator = LocalNavigator.currentOrThrow
        val scope = rememberCoroutineScope()
        val selected = tabNavigator.current::class == tab::class
        val colors = MaterialTheme.colorScheme
        val isDarkSurface = colors.surface.luminance() < 0.5f
        val activeContentColor = if (isDarkSurface) Color.White else colors.primary
        val inactiveContentColor = colors.onSurfaceVariant.copy(alpha = if (isDarkSurface) .74f else .80f)
        NavigationBarItem(
            colors = NavigationBarItemDefaults.colors(
                indicatorColor = Color.Transparent,
                selectedIconColor = activeContentColor,
                selectedTextColor = activeContentColor,
                unselectedIconColor = inactiveContentColor,
                unselectedTextColor = inactiveContentColor,
            ),
            selected = selected,
            onClick = {
                if (!selected) {
                    tabNavigator.current = tab
                } else {
                    scope.launch { tab.onReselect(navigator) }
                }
            },
            icon = { NavigationIconItem(tab) },
            label = {
                Text(
                    text = tab.options.title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            alwaysShowLabel = false,
        )
    }

    @Composable
    fun NavigationRailItem(tab: eu.kanade.presentation.util.Tab) {
        val tabNavigator = LocalTabNavigator.current
        val navigator = LocalNavigator.currentOrThrow
        val scope = rememberCoroutineScope()
        val selected = tabNavigator.current::class == tab::class
        NavigationRailItem(
            selected = selected,
            onClick = {
                if (!selected) {
                    tabNavigator.current = tab
                } else {
                    scope.launch { tab.onReselect(navigator) }
                }
            },
            icon = { NavigationIconItem(tab) },
            label = {
                Text(
                    text = tab.options.title,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            alwaysShowLabel = false,
        )
    }

    @Composable
    private fun NavigationIconItem(tab: eu.kanade.presentation.util.Tab) {
        BadgedBox(
            badge = {
                when {
                    tab is UpdatesTab -> {
                        val count by produceState(initialValue = 0) {
                            val pref = Injekt.get<LibraryPreferences>()
                            combine(
                                pref.newShowUpdatesCount.changes(),
                                pref.newUpdatesCount.changes(),
                            ) { show, count -> if (show) count else 0 }
                                .collectLatest { value = it }
                        }
                        if (count > 0) {
                            Badge {
                                val desc = pluralStringResource(
                                    MR.plurals.notification_chapters_generic,
                                    count = count,
                                    count,
                                )
                                Text(
                                    text = count.toString(),
                                    modifier = Modifier.semantics { contentDescription = desc },
                                )
                            }
                        }
                    }
                    BrowseTab::class.isInstance(tab) -> {
                        val count by produceState(initialValue = 0) {
                            Injekt.get<SourcePreferences>().extensionUpdatesCount.changes()
                                .collectLatest { value = it }
                        }
                        if (count > 0) {
                            Badge {
                                val desc = pluralStringResource(
                                    MR.plurals.update_check_notification_ext_updates,
                                    count = count,
                                    count,
                                )
                                Text(
                                    text = count.toString(),
                                    modifier = Modifier.semantics { contentDescription = desc },
                                )
                            }
                        }
                    }
                }
            },
        ) {
            Icon(
                painter = tab.options.icon!!,
                contentDescription = tab.options.title,
            )
        }
    }

    suspend fun search(query: String) {
        librarySearchEvent.send(query)
    }

    suspend fun openTab(tab: Tab) {
        openTabEvent.send(tab)
    }

    suspend fun showBottomNav(show: Boolean) {
        showBottomNavEvent.send(show)
    }

    sealed interface Tab {
        data class Library(val mangaIdToOpen: Long? = null) : Tab
        data object Updates : Tab
        data object History : Tab
        data class Browse(val toExtensions: Boolean = false) : Tab
        data class More(val toDownloads: Boolean, val toAnimeDownloads: Boolean = false) : Tab
    }
}
