package eu.kanade.presentation.more.profile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Timer
import java.util.Locale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import eu.kanade.presentation.components.SectionTab
import tachiyomi.presentation.core.components.material.LocalGlassEnabled
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import eu.kanade.presentation.util.toDurationString
import eu.kanade.tachiyomi.data.profile.AchievementCategory
import eu.kanade.tachiyomi.data.profile.AchievementStats
import eu.kanade.tachiyomi.data.profile.ProfilePresetAvatar
import eu.kanade.tachiyomi.data.profile.ProfilePresetBanner
import eu.kanade.tachiyomi.data.profile.ProfilePresets
import eu.kanade.tachiyomi.data.profile.YomotsuAchievement
import eu.kanade.tachiyomi.data.profile.YomotsuLevelManager
import eu.kanade.tachiyomi.data.profile.YomotsuRarity
import eu.kanade.tachiyomi.data.profile.YomotsuTitle
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserProfileScreen(
    navigateUp: () -> Unit,
    username: String,
    totalXp: Long,
    totalChaptersRead: Int,
    totalChapters: Int = 0,
    totalMangas: Int,
    totalNovels: Int = 0,
    novelDownloads: Int = 0,
    completedNovels: Int = 0,
    totalEpisodesWatched: Int = 0,
    totalEpisodes: Int = 0,
    totalAnimes: Int = 0,
    totalDownloads: Int = 0,
    mangaDownloads: Int = 0,
    animeDownloads: Int = 0,
    completedMangas: Int = 0,
    completedAnimes: Int = 0,
    trackedTitleCount: Int = 0,
    meanScore: Double = Double.NaN,
    trackerCount: Int = 0,
    trackerNames: String = "",
    totalReadDurationMs: Long = 0L,
    totalWatchDurationMs: Long = 0L,
    hasUnmeasuredWatchHistory: Boolean = false,
    unlockedAchievements: List<YomotsuAchievement>,
    lockedAchievements: List<YomotsuAchievement>,
    achievementStats: AchievementStats = AchievementStats(),
    equippedTitle: YomotsuTitle,
    unlockedTitles: List<YomotsuTitle>,
    avatarUri: String?,
    avatarPreset: String = "preset_sung_jinwoo",
    avatarType: String = "preset",
    avatarBorder: String = "border_auto",
    bannerUri: String?,
    bannerPreset: String = "banner_abyss",
    bannerType: String = "preset",
    onUsernameChanged: (String) -> Unit,
    onTitleSelected: (YomotsuTitle) -> Unit,
    onAvatarSelected: (String?) -> Unit,
    onAvatarPresetSelected: (String) -> Unit = {},
    onAvatarBorderSelected: (String) -> Unit = {},
    onBannerSelected: (String?) -> Unit,
    onBannerPresetSelected: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var showTitleDialog by remember { mutableStateOf(false) }
    var selectedRarity by remember(equippedTitle) { mutableStateOf(equippedTitle.rarity) }
    var showNameDialog by remember { mutableStateOf(false) }
    var showAvatarDialog by remember { mutableStateOf(false) }
    var showBorderDialog by remember { mutableStateOf(false) }
    var selectedBorderRarity by remember(avatarBorder) {
        mutableStateOf(ProfilePresets.getPresetBorder(avatarBorder).rarity)
    }
    var showBannerDialog by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(username) }
    var selectedCategory by remember { mutableStateOf<AchievementCategory?>(null) }

    val currentLevel = YomotsuLevelManager.calculateLevelFromXp(totalXp)
    val currentLevelXp = YomotsuLevelManager.getXpRequiredForLevel(currentLevel)
    val nextLevelXp = YomotsuLevelManager.getXpRequiredForLevel(currentLevel + 1)

    val progress = if (nextLevelXp > currentLevelXp) {
        (totalXp - currentLevelXp).toFloat() / (nextLevelXp - currentLevelXp).toFloat()
    } else {
        1f
    }

    val bannerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { onBannerSelected(it.toString()) }
    }
    val avatarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri?.let { onAvatarSelected(it.toString()) }
    }

    if (showNameDialog) {
        AlertDialog(
            containerColor = if (tachiyomi.presentation.core.components.material.LocalGlassMode.current !=
                tachiyomi.presentation.core.components.material.GlassMode.OFF
            ) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            } else {
                androidx.compose.material3.AlertDialogDefaults.containerColor
            },
            onDismissRequest = { showNameDialog = false },
            title = { Text(stringResource(MR.strings.profile_change_hunter_name)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(stringResource(MR.strings.profile_name_label)) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newName.isNotBlank()) onUsernameChanged(newName.trim())
                    showNameDialog = false
                }) { Text(stringResource(MR.strings.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showNameDialog = false }) { Text(stringResource(MR.strings.action_cancel)) }
            }
        )
    }

    if (showTitleDialog) {
        val displayedTitles = remember(selectedRarity) {
            YomotsuLevelManager.ALL_TITLES.filter { it.rarity == selectedRarity }
        }
        val isPt = Locale.getDefault().language.startsWith("pt")

        AlertDialog(
            containerColor = if (tachiyomi.presentation.core.components.material.LocalGlassMode.current !=
                tachiyomi.presentation.core.components.material.GlassMode.OFF
            ) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            } else {
                androidx.compose.material3.AlertDialogDefaults.containerColor
            },
            onDismissRequest = { showTitleDialog = false },
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(min = 380.dp, max = 460.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(MR.strings.profile_choose_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = stringResource(MR.strings.profile_level, currentLevel),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                ) {
                    // Seletor de Raridade (Chips horizontais: Comum até Divino)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(YomotsuRarity.entries.toTypedArray()) { rarity ->
                            FilterChip(
                                selected = selectedRarity == rarity,
                                onClick = { selectedRarity = rarity },
                                label = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(rarity.color)
                                        )
                                        Text(rarity.getDisplayName())
                                    }
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(displayedTitles, key = { it.unlockLevel }) { title ->
                            val isUnlocked = title.unlockLevel <= currentLevel
                            val isEquipped = title.name == equippedTitle.name

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isEquipped) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                                } else if (isUnlocked) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
                                },
                                border = if (isEquipped) {
                                    androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else if (isUnlocked) {
                                    androidx.compose.foundation.BorderStroke(1.dp, title.rarity.color.copy(alpha = 0.45f))
                                } else {
                                    androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isUnlocked) {
                                            Modifier.clickable {
                                                onTitleSelected(title)
                                                showTitleDialog = false
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 4.dp, height = 28.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(if (isUnlocked) title.rarity.color else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    )

                                    Column(modifier = Modifier.weight(1f)) {
                                        if (isUnlocked) {
                                            Text(
                                                text = getLocalizedTitleName(title),
                                                style = androidx.compose.ui.text.TextStyle(
                                                    brush = profileInk(title)
                                                ),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(MR.strings.profile_level, title.unlockLevel),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (isEquipped) {
                                                    Text(
                                                        text = "• " + if (isPt) "Equipado" else "Equipped",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = "???",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Lock,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(11.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                )
                                                Text(
                                                    text = stringResource(MR.strings.profile_level, title.unlockLevel),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Normal,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                )
                                            }
                                        }
                                    }

                                    if (isEquipped) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTitleDialog = false }) { Text(stringResource(MR.strings.action_close)) }
            }
        )
    }

    // DIÁLOGO SELETOR DE AVATAR ESTILO CRUNCHYROLL
    if (showAvatarDialog) {
        AlertDialog(
            containerColor = if (tachiyomi.presentation.core.components.material.LocalGlassMode.current !=
                tachiyomi.presentation.core.components.material.GlassMode.OFF
            ) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            } else {
                androidx.compose.material3.AlertDialogDefaults.containerColor
            },
            onDismissRequest = { showAvatarDialog = false },
            title = { Text(stringResource(MR.strings.profile_dialog_choose_avatar)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            avatarLauncher.launch("image/*")
                            showAvatarDialog = false
                        },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(MR.strings.profile_action_pick_from_gallery))
                    }

                    Button(
                        onClick = {
                            showAvatarDialog = false
                            showBorderDialog = true
                        },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(MR.strings.profile_action_change_border))
                    }

                    Text(
                        text = stringResource(MR.strings.profile_preset_avatars),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp),
                        contentPadding = PaddingValues(4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ProfilePresets.PRESET_AVATARS, key = { it.id }) { preset ->
                            val isSelected = avatarType == "preset" && avatarPreset == preset.id
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAvatarPresetSelected(preset.id)
                                        showAvatarDialog = false
                                    }
                                    .border(
                                        width = if (isSelected) 2.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .padding(6.dp)
                            ) {
                                PresetAvatarDisplay(preset = preset, modifier = Modifier.size(64.dp))
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = preset.name,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = preset.group,
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAvatarDialog = false }) {
                    Text(stringResource(MR.strings.action_close))
                }
            }
        )
    }

    // DIÁLOGO SELETOR DE BORDA / MOLDURA ESTILO TÍTULOS DE NÍVEL
    if (showBorderDialog) {
        val displayedBorders = remember(selectedBorderRarity) {
            ProfilePresets.PRESET_BORDERS.filter { it.rarity == selectedBorderRarity }
        }
        val isPt = Locale.getDefault().language.startsWith("pt")

        AlertDialog(
            containerColor = if (tachiyomi.presentation.core.components.material.LocalGlassMode.current !=
                tachiyomi.presentation.core.components.material.GlassMode.OFF
            ) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            } else {
                androidx.compose.material3.AlertDialogDefaults.containerColor
            },
            onDismissRequest = { showBorderDialog = false },
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(min = 380.dp, max = 480.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(MR.strings.profile_dialog_choose_border),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = stringResource(MR.strings.profile_level, currentLevel),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(350.dp)
                ) {
                    // Seletor de Raridade (Chips horizontais: Comum até Divino)
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(YomotsuRarity.entries.toTypedArray()) { rarity ->
                            FilterChip(
                                selected = selectedBorderRarity == rarity,
                                onClick = { selectedBorderRarity = rarity },
                                label = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(rarity.color)
                                        )
                                        Text(rarity.getDisplayName())
                                    }
                                },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(displayedBorders, key = { it.id }) { border ->
                            val isUnlocked = border.unlockLevel <= currentLevel
                            val isEquipped = avatarBorder == border.id
                            val brush = if (border.id == "border_none") {
                                Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                            } else if (border.isDynamicRank) {
                                Brush.sweepGradient(ProfilePresets.getRankBorderColors(currentLevel))
                            } else {
                                Brush.sweepGradient(border.colors)
                            }

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isEquipped) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                                } else if (isUnlocked) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
                                },
                                border = if (isEquipped) {
                                    androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else if (isUnlocked) {
                                    androidx.compose.foundation.BorderStroke(1.dp, border.rarity.color.copy(alpha = 0.45f))
                                } else {
                                    androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isUnlocked) {
                                            Modifier.clickable {
                                                onAvatarBorderSelected(border.id)
                                                showBorderDialog = false
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    // Visualização em círculo da moldura / borda
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1E1E1E))
                                            .border(
                                                width = if (border.id == "border_none") 1.dp else 3.5.dp,
                                                brush = if (!isUnlocked) {
                                                    Brush.linearGradient(listOf(Color.Gray.copy(alpha = 0.3f), Color.Gray.copy(alpha = 0.3f)))
                                                } else if (border.id == "border_none") {
                                                    Brush.linearGradient(listOf(Color.Gray.copy(alpha = 0.4f), Color.Gray.copy(alpha = 0.4f)))
                                                } else {
                                                    brush
                                                },
                                                shape = CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!isUnlocked) {
                                            Icon(
                                                imageVector = Icons.Outlined.Lock,
                                                contentDescription = null,
                                                tint = Color.White.copy(alpha = 0.4f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else if (border.id == "border_none") {
                                            Text(
                                                text = "—",
                                                color = Color.White.copy(alpha = 0.8f),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        } else {
                                            Text(
                                                text = "★",
                                                color = Color.White.copy(alpha = 0.9f),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        if (isUnlocked) {
                                            Text(
                                                text = border.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = border.description,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(MR.strings.profile_level, border.unlockLevel),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                if (isEquipped) {
                                                    Text(
                                                        text = "• " + if (isPt) "Equipado" else "Equipped",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = border.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = border.description,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Lock,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(12.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                                Text(
                                                    text = stringResource(MR.strings.profile_level, border.unlockLevel),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBorderDialog = false }) {
                    Text(stringResource(MR.strings.action_close))
                }
            }
        )
    }

    // DIÁLOGO SELETOR DE BANNER
    if (showBannerDialog) {
        AlertDialog(
            containerColor = if (tachiyomi.presentation.core.components.material.LocalGlassMode.current !=
                tachiyomi.presentation.core.components.material.GlassMode.OFF
            ) {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
            } else {
                androidx.compose.material3.AlertDialogDefaults.containerColor
            },
            onDismissRequest = { showBannerDialog = false },
            title = { Text(stringResource(MR.strings.profile_dialog_choose_banner)) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            bannerLauncher.launch("image/*")
                            showBannerDialog = false
                        },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(MR.strings.profile_action_pick_from_gallery))
                    }

                    Text(
                        text = stringResource(MR.strings.profile_preset_banners),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 350.dp),
                        contentPadding = PaddingValues(4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ProfilePresets.PRESET_BANNERS, key = { it.id }) { preset ->
                            val isSelected = bannerType == "preset" && bannerPreset == preset.id
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(74.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onBannerPresetSelected(preset.id)
                                        showBannerDialog = false
                                    }
                                    .border(
                                        width = if (isSelected) 2.dp else 0.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (preset.drawableRes != null) {
                                        AsyncImage(
                                            model = preset.drawableRes,
                                            contentDescription = preset.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(
                                                            Color.Black.copy(alpha = 0.3f),
                                                            Color.Black.copy(alpha = 0.7f)
                                                        )
                                                    )
                                                )
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Brush.horizontalGradient(preset.gradient))
                                        )
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    ) {
                                        Text(
                                            text = preset.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = preset.group,
                                            color = Color.White.copy(alpha = 0.8f),
                                            fontSize = 9.sp,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBannerDialog = false }) {
                    Text(stringResource(MR.strings.action_close))
                }
            }
        )
    }

    val profileList = rememberLazyListState()
    val clock = profileClock()
    val events = profileEvents(currentLevel, unlockedAchievements.map { it.id }.toSet())
    val pending = remember(events) { events.trophies.toMutableSet() }
    CompositionLocalProvider(LocalProfileClock provides clock) {
        Scaffold(
            glassHeader = true,
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(MR.strings.label_yomotsu_profile)) },
                    navigationIcon = {
                        IconButton(onClick = navigateUp) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(MR.strings.action_bar_up_description)) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    )
                )
            }
        ) { contentPadding ->
            LazyColumn(
                state = profileList,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = contentPadding.calculateTopPadding(),
                    bottom = contentPadding.calculateBottomPadding() + 32.dp,
                )
            ) {
                // BANNER E AVATAR
                item {
                    Box(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                        // BANNER
                        val fade = MaterialTheme.colorScheme.background
                        Box(modifier = Modifier.fillMaxWidth().height(220.dp).clipToBounds().clickable { showBannerDialog = true }) {
                            Box(Modifier.fillMaxSize().graphicsLayer {
                                translationY = if (clock != null && profileList.firstVisibleItemIndex == 0) {
                                    profileList.firstVisibleItemScrollOffset * .26f
                                } else 0f
                            }) {
                                if (bannerType == "custom" && bannerUri != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(if (bannerUri.startsWith("content://") || bannerUri.startsWith("file://")) Uri.parse(bannerUri) else File(bannerUri))
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "Banner",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    val presetBanner = ProfilePresets.getPresetBanner(bannerPreset)
                                    if (presetBanner.drawableRes != null) {
                                        AsyncImage(
                                            model = presetBanner.drawableRes,
                                            contentDescription = presetBanner.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                                                    )
                                                )
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Brush.horizontalGradient(presetBanner.gradient))
                                        )
                                    }
                                }
                            }
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, .48f to Color.Transparent, 1f to fade)))
                            IconButton(
                                onClick = { showBannerDialog = true },
                                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                            ) {
                                Icon(Icons.Outlined.Edit, contentDescription = stringResource(MR.strings.profile_edit_banner), tint = Color.White.copy(alpha = 0.7f))
                            }
                        }

                        // AVATAR COM BORDA PERSONALIZADA
                        val borderBrush = ProfilePresets.getBorderBrush(avatarBorder, currentLevel)

                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .align(Alignment.BottomCenter)
                                .aura(clock, equippedTitle.colorEnd, events.levelUp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .avatarRing(clock, borderBrush, avatarBorder != "border_none")
                                    .clickable { showAvatarDialog = true },
                                contentAlignment = Alignment.Center
                            ) {
                                if (avatarType == "custom" && avatarUri != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(if (avatarUri.startsWith("content://") || avatarUri.startsWith("file://")) Uri.parse(avatarUri) else File(avatarUri))
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "Avatar",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    val presetAvatar = ProfilePresets.getPresetAvatar(avatarPreset)
                                    PresetAvatarDisplay(preset = presetAvatar, modifier = Modifier.fillMaxSize())
                                }
                            }

                            // Botão de atalho para editar a borda / moldura
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                                    .clickable { showBorderDialog = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Outlined.Shield,
                                    contentDescription = stringResource(MR.strings.profile_action_change_border),
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // NOME E TÍTULO
                item {
                    Row(modifier = Modifier.fillMaxWidth().clickable { showNameDialog = true }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = username,
                            modifier = Modifier.weight(1f, fill = false).sheen(clock, strength = .12f),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            style = androidx.compose.ui.text.TextStyle(brush = profileInk(equippedTitle))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(Icons.Outlined.Edit, contentDescription = stringResource(MR.strings.profile_edit_name), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = getLocalizedTitleName(equippedTitle),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showTitleDialog = true }
                            .padding(vertical = 4.dp)
                            .wrapContentWidth()
                            .sheen(clock, strength = .12f),
                        textAlign = TextAlign.Center,
                        style = androidx.compose.ui.text.TextStyle(brush = profileInk(equippedTitle))
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                }

                // BARRA DE XP
                item {
                    val isMaxLevel = currentLevel >= YomotsuLevelManager.MAX_LEVEL
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(MR.strings.profile_level, currentLevel), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = if (isMaxLevel) "MAX" else stringResource(MR.strings.profile_level, currentLevel + 1),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        val fill = entryFraction()
                        LinearProgressIndicator(
                            progress = { fill.value * (if (isMaxLevel) 1f else progress.coerceIn(0f, 1f)) },
                            modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)).sheen(clock),
                            color = equippedTitle.colorEnd,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (isMaxLevel) "$totalXp XP (MAX)" else "$totalXp / $nextLevelXp XP",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(modifier = Modifier.height(24.dp))
                }

                // ESTATÍSTICAS COMPLETAS (MANGÁ, ANIME, OFFLINE E TEMPO)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Linha 1: Mangá vs Anime (Progresso de Leitura e Reprodução)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val mangaValue = if (totalChapters > 0) "$totalChaptersRead / $totalChapters" else totalChaptersRead.toString()
                            StatBox(
                                icon = Icons.AutoMirrored.Outlined.MenuBook,
                                value = mangaValue,
                                label = stringResource(MR.strings.profile_stat_read),
                                subtitle = "$totalMangas Mangás • $totalNovels Novels",
                                modifier = Modifier.weight(1f)
                            )

                            val animeValue = if (totalEpisodes > 0) "$totalEpisodesWatched / $totalEpisodes" else totalEpisodesWatched.toString()
                            StatBox(
                                icon = Icons.Outlined.PlayCircleOutline,
                                value = animeValue,
                                label = stringResource(MR.strings.profile_stat_episodes_watched),
                                subtitle = "$totalAnimes " + stringResource(MR.strings.profile_stat_animes_in_library),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Linha 2: Tempo Lido vs Tempo Assistido (Dias e Horas do Mihon)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatBox(
                                icon = Icons.Outlined.Schedule,
                                value = totalReadDurationMs.milliseconds.toDurationString(context, fallback = "0m"),
                                label = stringResource(MR.strings.profile_stat_time_read),
                                subtitle = stringResource(MR.strings.label_read_duration),
                                modifier = Modifier.weight(1f)
                            )
                            StatBox(
                                icon = Icons.Outlined.Timer,
                                value = totalWatchDurationMs.milliseconds.toDurationString(context, fallback = "0m"),
                                label = stringResource(MR.strings.profile_stat_time_watched),
                                subtitle = if (hasUnmeasuredWatchHistory) {
                                    stringResource(ATMR.strings.profile_watch_duration_unmeasured_note)
                                } else {
                                    stringResource(MR.strings.profile_stat_time_watched_sub)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Linha 3: Armazenamento Offline vs Obras Concluídas
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatBox(
                                icon = Icons.Outlined.CloudDownload,
                                value = totalDownloads.toString(),
                                label = stringResource(MR.strings.label_downloaded),
                                subtitle = "M: $mangaDownloads | N: $novelDownloads | A: $animeDownloads",
                                modifier = Modifier.weight(1f)
                            )
                            val totalCompleted = completedMangas + completedNovels + completedAnimes
                            StatBox(
                                icon = Icons.Outlined.DoneAll,
                                value = totalCompleted.toString(),
                                label = stringResource(MR.strings.label_completed_titles),
                                subtitle = "M: $completedMangas | N: $completedNovels | A: $completedAnimes",
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Linha 4: Rastreamento & Avaliação Média (AniList / Trackers)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val notApplicable = stringResource(MR.strings.not_applicable)
                            val meanScoreStr = if (trackedTitleCount > 0 && !meanScore.isNaN()) {
                                "%.2f ★".format(Locale.ENGLISH, meanScore)
                            } else {
                                notApplicable
                            }
                            val trackerSub = if (trackerCount > 0 && trackerNames.isNotBlank()) {
                                trackerNames
                            } else {
                                stringResource(MR.strings.profile_stat_no_trackers)
                            }

                            StatBox(
                                icon = Icons.Outlined.Sync,
                                value = trackedTitleCount.toString(),
                                label = stringResource(MR.strings.label_tracked_titles),
                                subtitle = trackerSub,
                                modifier = Modifier.weight(1f)
                            )
                            StatBox(
                                icon = Icons.Outlined.Star,
                                value = meanScoreStr,
                                label = stringResource(MR.strings.label_mean_score),
                                subtitle = if (meanScore.isNaN()) stringResource(MR.strings.label_tracker_section) else stringResource(MR.strings.profile_stat_mean_score_sub),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(28.dp))
                }

                // TÍTULO CONQUISTAS E FILTROS DE CATEGORIA
                item {
                    val totalAchievements = unlockedAchievements.size + lockedAchievements.size
                    Text(
                        text = stringResource(MR.strings.profile_trophy_room, unlockedAchievements.size, totalAchievements),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    val filters = listOf(
                        null to stringResource(MR.strings.profile_category_all),
                        AchievementCategory.ANIME to stringResource(MR.strings.profile_category_anime),
                        AchievementCategory.READING to stringResource(MR.strings.profile_category_manga),
                        AchievementCategory.NOVEL to stringResource(ATMR.strings.novels),
                        AchievementCategory.COLLECTION to stringResource(MR.strings.profile_category_collection),
                        AchievementCategory.DOWNLOADS to stringResource(MR.strings.profile_category_downloads),
                    )
                    androidx.compose.material3.ScrollableTabRow(
                        selectedTabIndex = filters.indexOfFirst { it.first == selectedCategory }.coerceAtLeast(0),
                        containerColor = Color.Transparent,
                        edgePadding = 16.dp,
                        indicator = {},
                        divider = {},
                    ) {
                        filters.forEach { (category, label) ->
                            SectionTab(label, null, selectedCategory == category) { selectedCategory = category }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                // LISTA FILTRADA DE CONQUISTAS
                val displayUnlocked = if (selectedCategory == null) {
                    unlockedAchievements
                } else {
                    unlockedAchievements.filter { it.category == selectedCategory }
                }
                val displayLocked = if (selectedCategory == null) {
                    lockedAchievements
                } else {
                    lockedAchievements.filter { it.category == selectedCategory }
                }

                // CONQUISTAS DESBLOQUEADAS
                items(displayUnlocked, key = { it.id }) { achievement ->
                    val fresh = remember(pending, achievement.id) { clock != null && achievement.id in pending }
                    androidx.compose.runtime.LaunchedEffect(pending, achievement.id) { pending.remove(achievement.id) }
                    Box(modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                        AchievementItem(achievement, isUnlocked = true, stats = achievementStats, fresh = fresh)
                    }
                }

                // CONQUISTAS BLOQUEADAS
                items(displayLocked) { achievement ->
                    Box(modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
                        AchievementItem(achievement, isUnlocked = false, stats = achievementStats)
                    }
                }
            }
        }
    }
}

@Composable
fun PresetAvatarDisplay(
    preset: ProfilePresetAvatar,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Brush.linearGradient(preset.backgroundGradient)),
        contentAlignment = Alignment.Center
    ) {
        if (preset.drawableRes != null) {
            AsyncImage(
                model = preset.drawableRes,
                contentDescription = preset.name,
                modifier = if (preset.isCharacter) Modifier.fillMaxSize() else Modifier.fillMaxSize().padding(14.dp),
                contentScale = if (preset.isCharacter) ContentScale.Crop else ContentScale.Fit
            )
        } else if (preset.icon != null) {
            Icon(
                imageVector = preset.icon,
                contentDescription = preset.name,
                tint = preset.iconTint,
                modifier = Modifier.fillMaxSize().padding(16.dp)
            )
        }
    }
}

@Composable
fun StatBox(
    icon: ImageVector,
    value: String,
    label: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .height(102.dp)
            .then(if (LocalGlassEnabled.current) Modifier.background(
                Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .14f), Color.Transparent)),
                RoundedCornerShape(12.dp),
            ) else Modifier)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                shape = RoundedCornerShape(12.dp),
            ),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = countedValue(value),
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun AchievementItem(achievement: YomotsuAchievement, isUnlocked: Boolean, stats: AchievementStats, fresh: Boolean = false) {
    val glass = LocalGlassEnabled.current
    val colors = MaterialTheme.colorScheme
    val tier = achievement.tier
    val accent = if (isUnlocked) tier.color else colors.onSurfaceVariant
    val ruby = isUnlocked && tier.isGradient
    val containerColor = if (glass) {
        colors.onSurface.copy(alpha = if (isUnlocked) .075f else .045f)
    } else {
        colors.surfaceVariant.copy(alpha = if (isUnlocked) .1f else .05f)
    }
    val border = when {
        glass -> BorderStroke(
            if (ruby) 2.dp else 1.dp,
            Brush.linearGradient(
                listOf(
                    colors.onSurface.copy(alpha = if (isUnlocked) .36f else .2f),
                    accent.copy(alpha = if (ruby) .85f else .12f),
                    if (ruby) tier.colorEnd else accent.copy(alpha = if (isUnlocked) .5f else .14f),
                ),
            ),
        )
        ruby -> BorderStroke(2.dp, Brush.horizontalGradient(listOf(tier.color, tier.colorEnd)))
        isUnlocked -> BorderStroke(1.dp, accent.copy(alpha = .5f))
        else -> null
    }
    val reflection = if (glass) {
        Modifier.background(
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = if (isUnlocked) .105f else .055f),
                    Color.Transparent,
                    Color.Black.copy(alpha = .04f),
                ),
            ),
        )
    } else Modifier
    val contentColor = if (isUnlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val icon = if (isUnlocked) achievement.category.icon else Icons.Outlined.Lock

    val localizedName = getLocalizedAchievementName(achievement)
    val localizedDesc = getLocalizedAchievementDesc(achievement)
    val (rawCurrentProgress, targetProgress) = achievement.progress(stats)
    val currentProgress = if (isUnlocked) targetProgress else rawCurrentProgress
    val progressFraction = if (isUnlocked) 1f else currentProgress.toFloat() / targetProgress.coerceAtLeast(1)

    val reveal = if (fresh) entryFraction() else null
    val modifier = Modifier.fillMaxWidth().then(if (reveal == null) Modifier else Modifier.graphicsLayer {
        val fraction = reveal.value
        scaleX = .94f + .06f * fraction
        scaleY = scaleX
        alpha = .4f + .6f * fraction
    }).then(
        if (isUnlocked) Modifier.background(
            Brush.horizontalGradient(listOf(achievement.tier.color.copy(alpha = .16f), Color.Transparent)),
            MaterialTheme.shapes.medium,
        ) else Modifier,
    )

    val iconTint = if (isUnlocked) tier.color else colors.onSurfaceVariant.copy(alpha = .5f)
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = border,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().then(reflection).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(localizedName, fontWeight = FontWeight.Bold, color = contentColor, fontSize = 16.sp)
                Text(localizedDesc, fontSize = 12.sp, color = contentColor)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = getAchievementTierName(achievement.tier),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isUnlocked) achievement.tier.color else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(MR.strings.profile_achievement_progress, currentProgress, targetProgress),
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)),
                    color = if (isUnlocked) achievement.tier.color else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun getAchievementTierName(tier: eu.kanade.tachiyomi.data.profile.Tier): String = when (tier) {
    eu.kanade.tachiyomi.data.profile.Tier.BRONZE -> stringResource(MR.strings.achievement_rarity_bronze)
    eu.kanade.tachiyomi.data.profile.Tier.PRATA -> stringResource(MR.strings.achievement_rarity_silver)
    eu.kanade.tachiyomi.data.profile.Tier.OURO -> stringResource(MR.strings.achievement_rarity_gold)
    eu.kanade.tachiyomi.data.profile.Tier.RUBI -> stringResource(MR.strings.achievement_rarity_ruby)
}

@Composable
fun getLocalizedTitleName(title: YomotsuTitle): String {
    return YomotsuLevelManager.getLocalizedTitleName(title)
}

@Composable
private fun getLocalizedAchievementName(achievement: YomotsuAchievement): String {
    val level = Regex("""\d+""").find(achievement.name)?.value?.toIntOrNull()
    return if (level != null) {
        when (achievement.category) {
            AchievementCategory.READING -> stringResource(MR.strings.achievement_reader_name, level)
            AchievementCategory.COLLECTION -> stringResource(MR.strings.achievement_collector_name, level)
            AchievementCategory.DOWNLOADS -> stringResource(MR.strings.achievement_archivist_name, level)
            AchievementCategory.NOVEL -> {
                when {
                    achievement.id.startsWith("novel_read") -> stringResource(MR.strings.achievement_novel_reader_name, level)
                    achievement.id.startsWith("novel_lib") -> stringResource(MR.strings.achievement_novel_collector_name, level)
                    achievement.id.startsWith("novel_dl") -> stringResource(MR.strings.achievement_novel_archivist_name, level)
                    else -> achievement.name
                }
            }
            AchievementCategory.ANIME -> {
                when {
                    achievement.id.startsWith("anime_watch") -> stringResource(MR.strings.achievement_anime_watcher_name, level)
                    achievement.id.startsWith("anime_lib") -> stringResource(MR.strings.achievement_anime_collector_name, level)
                    achievement.id.startsWith("anime_dl") -> stringResource(MR.strings.achievement_anime_archivist_name, level)
                    else -> achievement.name
                }
            }
            else -> achievement.name
        }
    } else {
        achievement.name
    }
}

@Composable
private fun getLocalizedAchievementDesc(achievement: YomotsuAchievement): String {
    val target = Regex("""\d+""").find(achievement.description)?.value?.toIntOrNull()
    return if (target != null) {
        when (achievement.category) {
            AchievementCategory.READING -> stringResource(MR.strings.achievement_reader_desc, target)
            AchievementCategory.COLLECTION -> stringResource(MR.strings.achievement_collector_desc, target)
            AchievementCategory.DOWNLOADS -> stringResource(MR.strings.achievement_archivist_desc, target)
            AchievementCategory.NOVEL -> {
                when {
                    achievement.id.startsWith("novel_read") -> stringResource(MR.strings.achievement_novel_reader_desc, target)
                    achievement.id.startsWith("novel_lib") -> stringResource(MR.strings.achievement_novel_collector_desc, target)
                    achievement.id.startsWith("novel_dl") -> stringResource(MR.strings.achievement_novel_archivist_desc, target)
                    else -> achievement.description
                }
            }
            AchievementCategory.ANIME -> {
                when {
                    achievement.id.startsWith("anime_watch") -> stringResource(MR.strings.achievement_anime_watcher_desc, target)
                    achievement.id.startsWith("anime_lib") -> stringResource(MR.strings.achievement_anime_collector_desc, target)
                    achievement.id.startsWith("anime_dl") -> stringResource(MR.strings.achievement_anime_archivist_desc, target)
                    else -> achievement.description
                }
            }
            else -> achievement.description
        }
    } else {
        achievement.description
    }
}
