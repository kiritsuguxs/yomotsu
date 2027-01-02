package eu.kanade.presentation.more.settings.screen.about

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.base.BasePreferences
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.LogoHeader
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.presentation.util.LocalBackPress
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.data.updater.AppUpdateChecker
import eu.kanade.tachiyomi.data.updater.GITHUB_REPO
import eu.kanade.tachiyomi.data.updater.RELEASE_URL
import eu.kanade.tachiyomi.ui.more.NewUpdateScreen
import eu.kanade.tachiyomi.util.CrashLogUtil
import eu.kanade.tachiyomi.util.lang.toDateTimestampString
import eu.kanade.tachiyomi.util.system.copyToClipboard
import eu.kanade.tachiyomi.util.system.isPreviewBuildType
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.tachiyomi.util.system.updaterEnabled
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.lang.withUIContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.interactor.ReleaseErrorReason
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.icons.CustomIcons
import tachiyomi.presentation.core.icons.Discord
import tachiyomi.presentation.core.icons.Github
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.time.Instant

private const val GITHUB_URL = "https://github.com/kiritsuguxs/yomotsu"
private const val DISCORD_URL = "https://discord.gg/fgJMchSSeA"

object AboutScreen : Screen() {

    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val uriHandler = LocalUriHandler.current
        val handleBack = LocalBackPress.current
        val navigator = LocalNavigator.currentOrThrow
        var isCheckingUpdates by remember { mutableStateOf(false) }
        val basePreferences = remember { Injekt.get<BasePreferences>() }
        val lastCheckTimestamp by basePreferences.lastAppUpdateCheckTimestamp.collectAsState()
        val lastCheckSubtitle = remember(lastCheckTimestamp) {
            if (lastCheckTimestamp > 0L) {
                val dateFormat = UiPreferences.dateFormat(Injekt.get<UiPreferences>().dateFormat.get())
                Instant.fromEpochMilliseconds(lastCheckTimestamp)
                    .toLocalDateTime(TimeZone.currentSystemDefault())
                    .toDateTimestampString(dateFormat)
            } else {
                null
            }
        }

        Scaffold(
            glassHeader = true,
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.pref_category_about),
                    navigateUp = if (handleBack != null) handleBack::invoke else null,
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            ScrollbarLazyColumn(
                contentPadding = contentPadding,
            ) {
                item {
                    LogoHeader(
                        iconPadding = PaddingValues(vertical = 56.dp),
                    )
                }

                val releasesUrl = if (BuildConfig.DEBUG) {
                    "https://github.com/$GITHUB_REPO/releases"
                } else {
                    RELEASE_URL
                }
                val rows = buildList<@Composable () -> Unit> {
                    add {
                        TextPreferenceWidget(
                            title = stringResource(MR.strings.version),
                            subtitle = getVersionName(withBuildDate = true),
                            onPreferenceClick = {
                                val deviceInfo = CrashLogUtil(context).getDebugInfo()
                                context.copyToClipboard("Debug information", deviceInfo)
                            },
                        )
                    }
                    if (updaterEnabled) {
                        add {
                            TextPreferenceWidget(
                                title = stringResource(MR.strings.check_for_updates),
                                subtitle = lastCheckSubtitle?.let {
                                    stringResource(ATMR.strings.update_check_last_checked, it)
                                },
                                widget = {
                                    AnimatedVisibility(visible = isCheckingUpdates) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 3.dp,
                                        )
                                    }
                                },
                                onPreferenceClick = {
                                    if (!isCheckingUpdates) {
                                        scope.launch {
                                            isCheckingUpdates = true

                                            checkVersion(
                                                context = context,
                                                onAvailableUpdate = { result ->
                                                    val updateScreen = NewUpdateScreen(
                                                        versionName = result.release.version,
                                                        changelogInfo = result.release.info,
                                                        releaseLink = result.release.releaseLink,
                                                        downloadLink = result.release.downloadLink,
                                                    )
                                                    navigator.push(updateScreen)
                                                },
                                                onFinish = {
                                                    isCheckingUpdates = false
                                                },
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                    add {
                        TextPreferenceWidget(
                            title = if (BuildConfig.DEBUG) {
                                stringResource(ATMR.strings.update_check_open_releases)
                            } else {
                                stringResource(MR.strings.whats_new)
                            },
                            onPreferenceClick = { uriHandler.openUri(releasesUrl) },
                        )
                    }
                    add {
                        TextPreferenceWidget(
                            title = stringResource(MR.strings.licenses),
                            onPreferenceClick = { navigator.push(OpenSourceLicensesScreen()) },
                        )
                    }
                    add {
                        TextPreferenceWidget(
                            title = stringResource(MR.strings.privacy_policy),
                            onPreferenceClick = {
                                uriHandler.openUri("https://kiritsuguxs.github.io/yomotsu/privacy.html")
                            },
                        )
                    }
                }

                item {
                    val cardColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .055f)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        rows.forEachIndexed { index, rowContent ->
                            val top = if (index == 0) 20.dp else 4.dp
                            val bottom = if (index == rows.lastIndex) 20.dp else 4.dp
                            val shape = RoundedCornerShape(top, top, bottom, bottom)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 1.dp)
                                    .clip(shape)
                                    .background(cardColor, shape),
                            ) {
                                rowContent()
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        IconButton(onClick = { uriHandler.openUri(GITHUB_URL) }) {
                            Icon(CustomIcons.Github, contentDescription = stringResource(MR.strings.github))
                        }
                        IconButton(onClick = { uriHandler.openUri(DISCORD_URL) }) {
                            Icon(CustomIcons.Discord, contentDescription = stringResource(MR.strings.discord))
                        }
                    }
                }
            }
        }
    }

    /**
     * Checks version and shows a user prompt if an update is available.
     */
    private suspend fun checkVersion(
        context: Context,
        onAvailableUpdate: (GetApplicationRelease.Result.NewUpdate) -> Unit,
        onFinish: () -> Unit,
    ) {
        val updateChecker = AppUpdateChecker()
        withUIContext {
            try {
                when (val result = withIOContext { updateChecker.checkForUpdate(forceCheck = true) }) {
                    is GetApplicationRelease.Result.NewUpdate -> {
                        onAvailableUpdate(result)
                    }
                    is GetApplicationRelease.Result.NoNewUpdate -> {
                        context.toast(MR.strings.update_check_no_new_updates)
                    }
                    is GetApplicationRelease.Result.OsTooOld -> {
                        context.toast(MR.strings.update_check_eol)
                    }
                    is GetApplicationRelease.Result.Error -> {
                        val message = formatUpdateError(context, result)
                        context.toast(message)
                        logcat(LogPriority.WARN) {
                            "Manual update check failed: ${result.reason} (${result.message})"
                        }
                    }
                }
            } catch (e: Exception) {
                context.toast(context.stringResource(ATMR.strings.update_check_error_unknown, e.javaClass.simpleName))
                logcat(LogPriority.ERROR, e)
            } finally {
                onFinish()
            }
        }
    }

    private fun formatUpdateError(context: Context, error: GetApplicationRelease.Result.Error): String {
        return when (error.reason) {
            ReleaseErrorReason.RATE_LIMITED -> {
                val wait = error.retryAfterSeconds
                if (wait != null && wait > 0L) {
                    val waitLabel = if (wait >= 60L) {
                        "${(wait + 59L) / 60L} min"
                    } else {
                        "${wait}s"
                    }
                    context.stringResource(ATMR.strings.update_check_error_rate_limited_retry, waitLabel)
                } else {
                    context.stringResource(ATMR.strings.update_check_error_rate_limited)
                }
            }
            ReleaseErrorReason.FORBIDDEN -> context.stringResource(
                ATMR.strings.update_check_error_forbidden,
                error.message ?: "403",
            )
            ReleaseErrorReason.SERVER_ERROR -> context.stringResource(ATMR.strings.update_check_error_server)
            ReleaseErrorReason.NETWORK -> context.stringResource(ATMR.strings.update_check_error_network)
            ReleaseErrorReason.INVALID_RESPONSE -> context.stringResource(ATMR.strings.update_check_error_invalid_response)
            ReleaseErrorReason.NO_COMPATIBLE_APK -> context.stringResource(ATMR.strings.update_check_error_no_apk)
            ReleaseErrorReason.UNKNOWN -> context.stringResource(
                ATMR.strings.update_check_error_unknown,
                error.message ?: "unknown",
            )
        }
    }

    fun getVersionName(withBuildDate: Boolean): String {
        return when {
            BuildConfig.DEBUG -> {
                "Debug ${BuildConfig.COMMIT_SHA}".let {
                    if (withBuildDate) {
                        "$it (${getFormattedBuildTime()})"
                    } else {
                        it
                    }
                }
            }
            isPreviewBuildType -> {
                "Beta r${BuildConfig.COMMIT_COUNT}".let {
                    if (withBuildDate) {
                        "$it (${BuildConfig.COMMIT_SHA}, ${getFormattedBuildTime()})"
                    } else {
                        "$it (${BuildConfig.COMMIT_SHA})"
                    }
                }
            }
            else -> {
                "Stable ${BuildConfig.VERSION_NAME}".let {
                    if (withBuildDate) {
                        "$it (${getFormattedBuildTime()})"
                    } else {
                        it
                    }
                }
            }
        }
    }

    internal fun getFormattedBuildTime(): String {
        return try {
            Instant.parse(BuildConfig.BUILD_TIME)
                .toLocalDateTime(TimeZone.currentSystemDefault())
                .toDateTimestampString(
                    UiPreferences.dateFormat(
                        Injekt.get<UiPreferences>().dateFormat.get(),
                    ),
                )
        } catch (_: Exception) {
            BuildConfig.BUILD_TIME
        }
    }
}
