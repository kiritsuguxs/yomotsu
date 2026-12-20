package eu.kanade.tachiyomi.ui.browse.novel

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.TabContent
import eu.kanade.presentation.more.settings.screen.browse.ExtensionStoresScreen
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen

import eu.kanade.tachiyomi.ui.webview.WebViewScreen

@Composable
fun novelsTab(
    viewModel: NovelsViewModel,
): TabContent {
    val navigator = LocalNavigator.currentOrThrow
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(viewModel, context) {
        viewModel.installFailures.collect { name ->
            val message = context.getString(eu.kanade.tachiyomi.R.string.novel_install_failed, name)
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val state by viewModel.state.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    return TabContent(
        titleRes = MR.strings.label_extensions,
        badgeNumber = state.updates.size.takeIf { it > 0 },
        searchEnabled = true,
        actions = listOf(
            AppBar.OverflowAction(
                title = stringResource(MR.strings.action_filter),
                onClick = { navigator.push(eu.kanade.tachiyomi.ui.browse.extension.ExtensionFilterScreen(eu.kanade.tachiyomi.ui.browse.extension.ExtensionFilterType.NOVEL)) },
            ),
            AppBar.OverflowAction(
                title = stringResource(MR.strings.extensionStores),
                onClick = { navigator.push(ExtensionStoresScreen()) },
            ),
        ),
        content = { contentPadding, _ ->
            androidx.compose.runtime.LaunchedEffect(viewModel) {
                viewModel.refresh()
            }
            PullRefresh(
                refreshing = state.isRefreshing,
                onRefresh = { viewModel.refresh() },
                enabled = !state.isLoading,
            ) {
                when {
                    state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
                    state.isEmpty && !searchQuery.isNullOrBlank() -> EmptyScreen(
                        message = stringResource(MR.strings.no_results_found),
                        modifier = Modifier.padding(contentPadding),
                    )
                    state.isEmpty -> {
                        EmptyScreen(
                            stringRes = MR.strings.empty_screen,
                            modifier = Modifier.padding(contentPadding),
                            actions = listOf(
                                EmptyScreenAction(
                                    stringRes = MR.strings.extensionStores,
                                    icon = Icons.Outlined.Settings,
                                    onClick = { navigator.push(ExtensionStoresScreen()) },
                                ),
                            ),
                        )
                    }
                    else -> {
                        NovelsScreen(
                            state = state,
                            contentPadding = contentPadding,
                            onInstallExtension = viewModel::installExtension,
                            onUninstallExtension = viewModel::uninstallExtension,
                            onUpdateExtension = viewModel::updateExtension,
                            onOpenWebView = { plugin ->
                                if (plugin.site.isNotBlank()) {
                                    navigator.push(
                                        WebViewScreen(
                                            url = plugin.site,
                                            initialTitle = plugin.name,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        },
    )
}
