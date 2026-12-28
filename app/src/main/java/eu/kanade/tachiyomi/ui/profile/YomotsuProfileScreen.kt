package eu.kanade.tachiyomi.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.more.profile.UserProfileScreen
import eu.kanade.presentation.util.Screen
import tachiyomi.presentation.core.screens.LoadingScreen

class YomotsuProfileScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val viewModel = viewModel<UserProfileViewModel>()
        val state by viewModel.state.collectAsState()
        val lifecycleOwner = LocalLifecycleOwner.current
        var skippedFirstResume by remember { mutableStateOf(false) }

        DisposableEffect(lifecycleOwner, viewModel) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    if (skippedFirstResume) {
                        viewModel.loadProfile()
                    } else {
                        skippedFirstResume = true
                    }
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        when (val currentState = state) {
            is UserProfileState.Loading -> {
                LoadingScreen()
            }
            is UserProfileState.Success -> {
                UserProfileScreen(
                    navigateUp = { navigator.pop() },
                    username = currentState.username,
                    totalXp = currentState.totalXp,
                    totalChaptersRead = currentState.totalChaptersRead,
                    totalChapters = currentState.totalChapters,
                    totalMangas = currentState.totalMangas,
                    totalNovels = currentState.totalNovels,
                    novelDownloads = currentState.novelDownloads,
                    completedNovels = currentState.completedNovels,
                    totalEpisodesWatched = currentState.totalEpisodesWatched,
                    totalEpisodes = currentState.totalEpisodes,
                    totalAnimes = currentState.totalAnimes,
                    totalDownloads = currentState.totalDownloads,
                    mangaDownloads = currentState.mangaDownloads,
                    animeDownloads = currentState.animeDownloads,
                    completedMangas = currentState.completedMangas,
                    completedAnimes = currentState.completedAnimes,
                    trackedTitleCount = currentState.trackedTitleCount,
                    meanScore = currentState.meanScore,
                    trackerCount = currentState.trackerCount,
                    trackerNames = currentState.trackerNames,
                    totalReadDurationMs = currentState.totalReadDurationMs,
                    totalWatchDurationMs = currentState.totalWatchDurationMs,
                    hasUnmeasuredWatchHistory = currentState.hasUnmeasuredWatchHistory,
                    unlockedAchievements = currentState.unlockedAchievements,
                    lockedAchievements = currentState.lockedAchievements,
                    achievementStats = currentState.achievementStats,
                    equippedTitle = currentState.equippedTitle,
                    unlockedTitles = currentState.unlockedTitles,
                    avatarUri = currentState.avatarUri,
                    avatarPreset = currentState.avatarPreset,
                    avatarType = currentState.avatarType,
                    avatarBorder = currentState.avatarBorder,
                    bannerUri = currentState.bannerUri,
                    bannerPreset = currentState.bannerPreset,
                    bannerType = currentState.bannerType,
                    onUsernameChanged = { viewModel.setUsername(it) },
                    onTitleSelected = { viewModel.setEquippedTitle(it) },
                    onAvatarSelected = { viewModel.setAvatarCustom(it) },
                    onAvatarPresetSelected = { viewModel.setAvatarPreset(it) },
                    onAvatarBorderSelected = { viewModel.setAvatarBorder(it) },
                    onBannerSelected = { viewModel.setBannerCustom(it) },
                    onBannerPresetSelected = { viewModel.setBannerPreset(it) }
                )
            }
        }
    }
}
