package eu.kanade.presentation.more

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.GetApp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.QueryStats
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import eu.kanade.presentation.more.profile.PresetAvatarDisplay
import eu.kanade.presentation.more.profile.getLocalizedTitleName
import eu.kanade.presentation.more.profile.profileInk
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.data.profile.ProfilePresets
import eu.kanade.tachiyomi.ui.more.DownloadQueueState
import eu.kanade.tachiyomi.ui.more.HunterProfileSummary
import eu.kanade.tachiyomi.ui.more.NovelQueueSummaryState
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import java.io.File

@Composable
fun MoreScreen(
    profileSummaryProvider: () -> HunterProfileSummary? = { null },
    downloadQueueStateProvider: () -> DownloadQueueState,
    downloadedOnly: Boolean,
    onDownloadedOnlyChange: (Boolean) -> Unit,
    incognitoMode: Boolean,
    onIncognitoModeChange: (Boolean) -> Unit,
    onClickDownloadQueue: () -> Unit,
    animeDownloadQueueStateProvider: () -> DownloadQueueState,
    onClickAnimeDownloadQueue: () -> Unit,
    novelDownloadQueueStateProvider: () -> NovelQueueSummaryState = { NovelQueueSummaryState() },
    onClickNovelDownloadQueue: () -> Unit = {},
    onClickCategories: () -> Unit,
    onClickStats: () -> Unit,
    onClickDataAndStorage: () -> Unit,
    onClickSettings: () -> Unit,
    onClickAbout: () -> Unit,
) {
    Scaffold { contentPadding ->
        ScrollbarLazyColumn(contentPadding = contentPadding) {
            item {
                LogoHeader(
                    iconPadding = PaddingValues(top = 24.dp, bottom = 12.dp),
                )
            }
            item {
                val profileSummary = profileSummaryProvider()
                if (profileSummary != null) {
                    MiniHunterProfileCard(
                        summary = profileSummary,
                        onClick = onClickStats,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
            }
            // Group 1: Quick toggles
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    MoreSwitchRow(
                        title = stringResource(MR.strings.label_downloaded_only),
                        subtitle = stringResource(MR.strings.downloaded_only_summary),
                        icon = Icons.Outlined.CloudOff,
                        checked = downloadedOnly,
                        first = true,
                        last = false,
                        onCheckedChange = onDownloadedOnlyChange,
                    )
                    MoreSwitchRow(
                        title = stringResource(MR.strings.pref_incognito_mode),
                        subtitle = stringResource(MR.strings.pref_incognito_mode_summary),
                        icon = ImageVector.vectorResource(R.drawable.ic_glasses_24dp),
                        checked = incognitoMode,
                        first = false,
                        last = true,
                        onCheckedChange = onIncognitoModeChange,
                    )
                }
            }
            // Group 2: Library, queues & profile
            item {
                val downloadQueueState = downloadQueueStateProvider()
                val animeQueueState = animeDownloadQueueStateProvider()
                val novelQueueState = novelDownloadQueueStateProvider()
                val combinedPending =
                    (when (downloadQueueState) {
                        is DownloadQueueState.Downloading -> downloadQueueState.pending
                        is DownloadQueueState.Paused -> downloadQueueState.pending
                        DownloadQueueState.Stopped -> 0
                    }) + (when (animeQueueState) {
                        is DownloadQueueState.Downloading -> animeQueueState.pending
                        is DownloadQueueState.Paused -> animeQueueState.pending
                        DownloadQueueState.Stopped -> 0
                    }) + novelQueueState.pending
                val isAnyPaused = downloadQueueState is DownloadQueueState.Paused ||
                    animeQueueState is DownloadQueueState.Paused ||
                    novelQueueState.pausedAll ||
                    novelQueueState.pausedWorkCount > 0
                val hasAnyActive = downloadQueueState != DownloadQueueState.Stopped ||
                    animeQueueState != DownloadQueueState.Stopped ||
                    novelQueueState.hasActivity
                val openNovelFirst = downloadQueueState == DownloadQueueState.Stopped &&
                    animeQueueState == DownloadQueueState.Stopped &&
                    novelQueueState.hasActivity
                val openAnimeFirst = downloadQueueState == DownloadQueueState.Stopped &&
                    animeQueueState != DownloadQueueState.Stopped
                val baseSummary = when {
                    !hasAnyActive -> null
                    isAnyPaused && combinedPending == 0 -> stringResource(MR.strings.paused)
                    isAnyPaused -> "${stringResource(MR.strings.paused)} • ${
                        pluralStringResource(
                            MR.plurals.download_queue_summary,
                            count = combinedPending,
                            combinedPending,
                        )
                    }"
                    combinedPending > 0 -> pluralStringResource(
                        MR.plurals.download_queue_summary,
                        count = combinedPending,
                        combinedPending,
                    )
                    else -> null
                }
                val novelFailedSuffix = if (novelQueueState.failed > 0) {
                    stringResource(ATMR.strings.download_queue_novel_failed_suffix, novelQueueState.failed)
                } else {
                    null
                }
                val queueSubtitle = listOfNotNull(baseSummary, novelFailedSuffix)
                    .joinToString(" • ")
                    .ifBlank { null }
                val showNovelQueueRow = novelQueueState.hasActivity ||
                    novelQueueState.pausedAll ||
                    novelQueueState.pausedWorkCount > 0
                val novelSubtitle = if (showNovelQueueRow) {
                    when {
                        novelQueueState.pausedAll -> stringResource(ATMR.strings.novel_dl_all_paused)
                        else -> stringResource(
                            ATMR.strings.novel_dl_queue_summary,
                            novelQueueState.pending,
                            novelQueueState.failed,
                        )
                    }
                } else {
                    null
                }
                Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
                    MoreActionRow(
                        title = stringResource(MR.strings.label_download_queue),
                        subtitle = queueSubtitle,
                        icon = Icons.Outlined.GetApp,
                        first = true,
                        last = false,
                        onClick = when {
                            openNovelFirst -> onClickNovelDownloadQueue
                            openAnimeFirst -> onClickAnimeDownloadQueue
                            else -> onClickDownloadQueue
                        },
                    )
                    if (showNovelQueueRow) {
                        MoreActionRow(
                            title = stringResource(ATMR.strings.novel_dl_queue_title),
                            subtitle = novelSubtitle,
                            icon = Icons.Outlined.GetApp,
                            first = false,
                            last = false,
                            onClick = onClickNovelDownloadQueue,
                        )
                    }
                    MoreActionRow(
                        title = stringResource(MR.strings.categories),
                        subtitle = null,
                        icon = Icons.AutoMirrored.Outlined.Label,
                        first = false,
                        last = false,
                        onClick = onClickCategories,
                    )
                    MoreActionRow(
                        title = stringResource(MR.strings.label_yomotsu_profile),
                        subtitle = null,
                        icon = Icons.Outlined.QueryStats,
                        first = false,
                        last = true,
                        onClick = onClickStats,
                    )
                }
            }
            // Group 3: System
            item {
                Column(
                    modifier = Modifier.padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 14.dp,
                        bottom = 16.dp,
                    ),
                ) {
                    MoreActionRow(
                        title = stringResource(MR.strings.label_data_storage),
                        subtitle = null,
                        icon = Icons.Outlined.Storage,
                        first = true,
                        last = false,
                        onClick = onClickDataAndStorage,
                    )
                    MoreActionRow(
                        title = stringResource(MR.strings.label_settings),
                        subtitle = null,
                        icon = Icons.Outlined.Settings,
                        first = false,
                        last = false,
                        onClick = onClickSettings,
                    )
                    MoreActionRow(
                        title = stringResource(MR.strings.pref_category_about),
                        subtitle = null,
                        icon = Icons.Outlined.Info,
                        first = false,
                        last = true,
                        onClick = onClickAbout,
                    )
                }
            }
        }
    }
}

@Composable
private fun MoreActionRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val top = if (first) 20.dp else 4.dp
    val bottom = if (last) 20.dp else 4.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (last) 0.dp else 2.dp)
            .clip(shape)
            .background(colors.onSurface.copy(alpha = 0.055f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(colors.primary.copy(alpha = 0.13f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.primary,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = colors.onSurfaceVariant.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun MoreSwitchRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    checked: Boolean,
    first: Boolean,
    last: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val top = if (first) 20.dp else 4.dp
    val bottom = if (last) 20.dp else 4.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (last) 0.dp else 2.dp)
            .clip(shape)
            .background(colors.onSurface.copy(alpha = 0.055f))
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(colors.primary.copy(alpha = 0.13f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = colors.primary,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun MiniHunterProfileCard(
    summary: HunterProfileSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val glass = tachiyomi.presentation.core.components.material.LocalGlassEnabled.current
    val colors = MaterialTheme.colorScheme
    val titleInk = profileInk(summary.title)
    val borderBrush = ProfilePresets.getBorderBrush(summary.avatarBorder, summary.level)
    val borderWidth = if (summary.avatarBorder == "border_none") 0.dp else 2.5.dp

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (glass) Modifier.background(
                    Brush.linearGradient(
                        listOf(colors.onSurface.copy(alpha = .10f), colors.primary.copy(alpha = .055f),
                            colors.surface.copy(alpha = .72f)),
                    ),
                ) else Modifier,
            )
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (glass) androidx.compose.ui.graphics.Color.Transparent else colors.surfaceContainer
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar com Borda
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(borderWidth, borderBrush, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (summary.avatarType == "custom" && summary.avatarUri != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(if (summary.avatarUri.startsWith("content://") || summary.avatarUri.startsWith("file://")) Uri.parse(summary.avatarUri) else File(summary.avatarUri))
                            .crossfade(true)
                            .build(),
                        contentDescription = "Avatar",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val presetAvatar = ProfilePresets.getPresetAvatar(summary.avatarPreset)
                    PresetAvatarDisplay(preset = presetAvatar, modifier = Modifier.fillMaxSize())
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Informações do Caçador & Progresso
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = summary.username,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = androidx.compose.ui.text.TextStyle(
                            brush = titleInk
                        )
                    )
                    // Nível Badge
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Nv. ${summary.level}",
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                // Título com gradiente
                Text(
                    text = getLocalizedTitleName(summary.title),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = androidx.compose.ui.text.TextStyle(
                        brush = titleInk
                    )
                )

                Spacer(modifier = Modifier.height(6.dp))

                // Barra de XP
                LinearProgressIndicator(
                    progress = { summary.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50)),
                    color = summary.title.colorEnd,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            )
        }
    }
}
