@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package eu.kanade.presentation.util

import eu.kanade.domain.ui.UiPreferences
import tachiyomi.presentation.core.components.material.LocalGlassEnabled
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.runtime.CompositionLocalProvider
import eu.kanade.presentation.theme.WithEffects
import eu.kanade.tachiyomi.ui.home.HomeScreen
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.core.stack.StackEvent
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.transitions.ScreenTransitionContent
import soup.compose.material.motion.animation.materialSharedAxisX
import soup.compose.material.motion.animation.rememberSlideDistance

/**
 * For invoking back press to the parent activity
 */
val LocalBackPress: ProvidableCompositionLocal<(() -> Unit)?> = staticCompositionLocalOf { null }

interface Tab : cafe.adriel.voyager.navigator.tab.Tab {
    suspend fun onReselect(navigator: Navigator) {}
}

abstract class Screen : Screen {

    override val key: ScreenKey = uniqueScreenKey
}

interface AssistContentScreen {
    fun onProvideAssistUrl(): String?
}

@Composable
fun DefaultNavigatorScreenTransition(
    navigator: Navigator,
    modifier: Modifier = Modifier,
) {
    val slideDistance = rememberSlideDistance()
    ScreenTransition(
        navigator = navigator,
        transition = {
            materialSharedAxisX(
                forward = navigator.lastEvent != StackEvent.Pop,
                slideDistance = slideDistance,
            )
        },
        modifier = modifier,
    )
}

@Composable
fun ScreenTransition(
    navigator: Navigator,
    transition: AnimatedContentTransitionScope<Screen>.() -> ContentTransform,
    modifier: Modifier = Modifier,
    content: ScreenTransitionContent = { it.Content() },
) {
    val glass = androidx.compose.runtime.remember { Injekt.get<UiPreferences>() }.glassEnabled.collectAsState()
    SharedTransitionLayout(modifier = modifier) {
        val shared = this
        AnimatedContent(
            targetState = navigator.lastItem,
            transitionSpec = transition,
            label = "transition",
        ) { screen ->
            val visibility = this
            navigator.saveableState("transition", screen) {
                CompositionLocalProvider(
                    LocalCoverMotion provides CoverMotion(shared, visibility),
                    LocalGlassEnabled provides glass.value,
                ) {
                    if (screen == HomeScreen) content(screen) else WithEffects { content(screen) }
                }
            }
        }
    }

    BackHandler(enabled = navigator.canPop, onBack = navigator::pop)
}

private class CoverMotion(val shared: SharedTransitionScope, val visibility: AnimatedVisibilityScope)
private val LocalCoverMotion = staticCompositionLocalOf<CoverMotion?> { null }

@Composable
internal fun Modifier.coverMotion(id: Long): Modifier {
    val motion = LocalCoverMotion.current ?: return this
    return with(motion.shared) {
        this@coverMotion.sharedBounds(
            rememberSharedContentState("cover-$id"),
            motion.visibility,
            boundsTransform = { _, _ -> androidx.compose.animation.core.tween(300) },
        )
    }
}
