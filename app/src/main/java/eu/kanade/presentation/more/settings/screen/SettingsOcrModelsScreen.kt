package eu.kanade.presentation.more.settings.screen

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import tachiyomi.presentation.core.components.material.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import eu.kanade.translation.recognizer.ModelPackState
import eu.kanade.translation.recognizer.OcrModelManager
import eu.kanade.translation.recognizer.OcrModelPackInfo
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.i18n.stringResource

private val CLEANUP_MODEL_PACK_IDS = setOf(
    OcrModelManager.PACK_AOT_INPAINT,
    OcrModelManager.PACK_BUBBLE_POP,
)

private val BALLOON_DETECTION_MODEL_PACK_IDS = setOf(
    OcrModelManager.PACK_YOLO_BUBBLE,
)

private data class MlKitLangPackInfo(
    val code: String,
    val label: String,
    val downloaded: Boolean = false,
    val busy: Boolean = false,
    val errorMessage: String? = null,
)

object SettingsOcrModelsScreen : Screen {
    @Suppress("unused")
    private fun readResolve(): Any = SettingsOcrModelsScreen

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val manager = remember(context) { OcrModelManager(context) }
        val packs by manager.packs.collectAsState()
        val optionalUsedFormatted = remember(packs) {
            Formatter.formatShortFileSize(context, manager.totalOptionalStorageBytes())
        }
        val scope = rememberCoroutineScope()
        val remoteModelManager = remember { RemoteModelManager.getInstance() }
        val labelTargetPt = stringResource(ATMR.strings.ocr_models_mlkit_target_pt)
        val labelPairEn = stringResource(ATMR.strings.ocr_models_mlkit_pair_en)
        val labelPairJa = stringResource(ATMR.strings.ocr_models_mlkit_pair_ja)
        val labelPairKo = stringResource(ATMR.strings.ocr_models_mlkit_pair_ko)
        val labelPairZh = stringResource(ATMR.strings.ocr_models_mlkit_pair_zh)
        val labelPairEs = stringResource(ATMR.strings.ocr_models_mlkit_pair_es)
        var translatePacks by remember(labelTargetPt) {
            mutableStateOf(
                listOf(
                    MlKitLangPackInfo(TranslateLanguage.PORTUGUESE, labelTargetPt),
                    MlKitLangPackInfo(TranslateLanguage.ENGLISH, labelPairEn),
                    MlKitLangPackInfo(TranslateLanguage.JAPANESE, labelPairJa),
                    MlKitLangPackInfo(TranslateLanguage.KOREAN, labelPairKo),
                    MlKitLangPackInfo(TranslateLanguage.CHINESE, labelPairZh),
                    MlKitLangPackInfo(TranslateLanguage.SPANISH, labelPairEs),
                ),
            )
        }

        suspend fun refreshMlKitModels() {
            val downloadedCodes = runCatching {
                remoteModelManager.getDownloadedModels(TranslateRemoteModel::class.java).await()
                    .map { it.language }
                    .toSet()
            }.getOrDefault(emptySet())
            translatePacks = translatePacks.map { pack ->
                val downloaded = pack.code in downloadedCodes
                pack.copy(downloaded = downloaded, busy = false)
            }
        }

        LaunchedEffect(Unit) {
            refreshMlKitModels()
        }

        Scaffold(
            glassHeader = true,
            topBar = {
                TopAppBar(
                    colors = if (tachiyomi.presentation.core.components.material.LocalGlassHeader.current) {
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        )
                    } else {
                        TopAppBarDefaults.topAppBarColors()
                    },
                    title = { Text(stringResource(ATMR.strings.ocr_models_title)) },
                    navigationIcon = {
                        IconButton(onClick = { navigator.pop() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                        }
                    },
                )
            },
        ) { paddingValues ->
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = paddingValues.calculateTopPadding() + 8.dp,
                    bottom = paddingValues.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = stringResource(ATMR.strings.ocr_models_storage_info, optionalUsedFormatted),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(ATMR.strings.ocr_models_selection_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
                    Text(stringResource(ATMR.strings.ocr_models_installed_section), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                item {
                    Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Google ML Kit OCR", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                stringResource(ATMR.strings.ocr_models_mlkit_ocr_summary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(ATMR.strings.ocr_models_bundled_status),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                items(packs.filter { it.id !in CLEANUP_MODEL_PACK_IDS && it.id !in BALLOON_DETECTION_MODEL_PACK_IDS && (it.state == ModelPackState.BUNDLED || it.state == ModelPackState.INSTALLED) }, key = { "installed_${it.id}" }) { pack ->
                    ModelPackCard(
                        pack = pack,
                        formattedTotal = Formatter.formatShortFileSize(context, pack.totalBytes),
                        formattedInstalled = Formatter.formatShortFileSize(context, pack.installedBytes),
                        onDownload = { manager.downloadPack(pack.id) },
                        onPause = { manager.pauseOrCancel(pack.id) },
                        onRemove = { manager.removePack(pack.id) },
                    )
                }
                item {
                    Text(stringResource(ATMR.strings.ocr_models_download_section), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(packs.filter { it.id !in CLEANUP_MODEL_PACK_IDS && it.id !in BALLOON_DETECTION_MODEL_PACK_IDS && it.state != ModelPackState.BUNDLED && it.state != ModelPackState.INSTALLED }, key = { "download_${it.id}" }) { pack ->
                    ModelPackCard(
                        pack = pack,
                        formattedTotal = Formatter.formatShortFileSize(context, pack.totalBytes),
                        formattedInstalled = Formatter.formatShortFileSize(context, pack.installedBytes),
                        onDownload = { manager.downloadPack(pack.id) },
                        onPause = { manager.pauseOrCancel(pack.id) },
                        onRemove = { manager.removePack(pack.id) },
                    )
                }
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = stringResource(ATMR.strings.ocr_models_balloon_section),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(ATMR.strings.ocr_models_balloon_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(packs.filter { it.id in BALLOON_DETECTION_MODEL_PACK_IDS }, key = { "balloon_${it.id}" }) { pack ->
                    ModelPackCard(
                        pack = pack,
                        formattedTotal = Formatter.formatShortFileSize(context, pack.totalBytes),
                        formattedInstalled = Formatter.formatShortFileSize(context, pack.installedBytes),
                        onDownload = { manager.downloadPack(pack.id) },
                        onPause = { manager.pauseOrCancel(pack.id) },
                        onRemove = { manager.removePack(pack.id) },
                        onDiscardPartial = { manager.discardPartialDownload(pack.id) },
                    )
                }
                item {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = stringResource(ATMR.strings.ocr_models_mlkit_section),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(ATMR.strings.ocr_models_mlkit_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(translatePacks, key = { "mlkit_${it.code}" }) { item ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    text = when {
                                        item.busy -> stringResource(ATMR.strings.ocr_models_status_busy)
                                        item.downloaded -> stringResource(ATMR.strings.ocr_models_status_offline)
                                        else -> stringResource(ATMR.strings.ocr_models_status_not_downloaded)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (item.downloaded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                item.errorMessage?.let { error ->
                                    Text(
                                        text = error,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            if (item.downloaded) {
                                OutlinedButton(
                                    enabled = !item.busy,
                                    onClick = {
                                        scope.launch {
                                            translatePacks = translatePacks.map {
                                                if (it.code == item.code) it.copy(busy = true, errorMessage = null) else it
                                            }
                                            val result = runCatching {
                                                remoteModelManager.deleteDownloadedModel(TranslateRemoteModel.Builder(item.code).build()).await()
                                            }
                                            if (result.isFailure) {
                                                val message = result.exceptionOrNull()?.localizedMessage
                                                    ?: context.getString(ATMR.strings.ocr_models_lang_remove_failed.resourceId)
                                                translatePacks = translatePacks.map {
                                                    if (it.code == item.code) it.copy(errorMessage = message) else it
                                                }
                                            }
                                            refreshMlKitModels()
                                        }
                                    },
                                ) {
                                    Text(stringResource(ATMR.strings.ocr_models_action_remove))
                                }
                            } else {
                                Button(
                                    enabled = !item.busy,
                                    onClick = {
                                        scope.launch {
                                            translatePacks = translatePacks.map {
                                                if (it.code == item.code) it.copy(busy = true, errorMessage = null) else it
                                            }
                                            val result = runCatching {
                                                remoteModelManager.download(
                                                    TranslateRemoteModel.Builder(item.code).build(),
                                                    DownloadConditions.Builder().build(),
                                                ).await()
                                            }
                                            if (result.isFailure) {
                                                val message = result.exceptionOrNull()?.localizedMessage
                                                    ?: context.getString(ATMR.strings.ocr_models_lang_download_failed.resourceId)
                                                translatePacks = translatePacks.map {
                                                    if (it.code == item.code) it.copy(errorMessage = message) else it
                                                }
                                            }
                                            refreshMlKitModels()
                                        }
                                    },
                                ) {
                                    Text(stringResource(ATMR.strings.ocr_models_action_download))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ModelPackCard(
    pack: OcrModelPackInfo,
    formattedTotal: String,
    formattedInstalled: String,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onRemove: () -> Unit,
    onDiscardPartial: () -> Unit = {},
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = pack.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = pack.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(ATMR.strings.ocr_models_size_sha_label, formattedTotal, formattedInstalled, pack.sha256Label),
                style = MaterialTheme.typography.labelSmall,
            )
            if (!pack.compatibleWithDevice) {
                Text(
                    text = stringResource(ATMR.strings.ocr_models_arm64_required),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (pack.state == ModelPackState.DOWNLOADING) {
                val progress = if (pack.totalBytes > 0L) {
                    (pack.installedBytes.toFloat() / pack.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            pack.errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when (pack.state) {
                    ModelPackState.BUNDLED -> {
                        Text(
                            text = stringResource(ATMR.strings.ocr_models_status_bundled),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    ModelPackState.NOT_INSTALLED,
                    ModelPackState.PAUSED,
                    ModelPackState.ERROR,
                    -> {
                        Button(
                            enabled = pack.compatibleWithDevice,
                            onClick = onDownload,
                        ) {
                            Icon(Icons.Outlined.CloudDownload, contentDescription = null)
                            Text(
                                if (pack.state == ModelPackState.PAUSED) {
                                    stringResource(ATMR.strings.ocr_models_action_resume)
                                } else {
                                    stringResource(ATMR.strings.ocr_models_action_download)
                                },
                            )
                        }
                        if (pack.installedBytes > 0L) {
                            OutlinedButton(onClick = onDiscardPartial) {
                                Text(stringResource(ATMR.strings.ocr_models_action_discard_partial, formattedInstalled))
                            }
                        }
                    }
                    ModelPackState.DOWNLOADING -> {
                        OutlinedButton(onClick = onPause) {
                            Icon(Icons.Outlined.Pause, contentDescription = null)
                            Text(stringResource(ATMR.strings.ocr_models_action_pause))
                        }
                        if (pack.installedBytes > 0L) {
                            OutlinedButton(onClick = onDiscardPartial) {
                                Text(stringResource(ATMR.strings.ocr_models_action_discard_partial, formattedInstalled))
                            }
                        }
                    }
                    ModelPackState.INSTALLED -> {
                        Text(
                            text = stringResource(ATMR.strings.ocr_models_status_installed),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(onClick = onRemove) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = null)
                            Text(stringResource(ATMR.strings.ocr_models_action_remove))
                        }
                    }
                }
            }
        }
    }
}

object SettingsTextCleanupModelsScreen : Screen {
    @Suppress("unused")
    private fun readResolve(): Any = SettingsTextCleanupModelsScreen

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val manager = remember(context) { OcrModelManager(context) }
        val packs by manager.packs.collectAsState()
        val cleanupPacks = packs.filter { it.id in CLEANUP_MODEL_PACK_IDS }

        Scaffold(
            glassHeader = true,
            topBar = {
                TopAppBar(
                    colors = if (tachiyomi.presentation.core.components.material.LocalGlassHeader.current) {
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            scrolledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                        )
                    } else {
                        TopAppBarDefaults.topAppBarColors()
                    },
                    title = { Text(stringResource(ATMR.strings.text_cleanup_models_title)) },
                    navigationIcon = {
                        IconButton(onClick = { navigator.pop() }) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = null)
                        }
                    },
                )
            },
        ) { paddingValues ->
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = paddingValues.calculateTopPadding() + 8.dp,
                    bottom = paddingValues.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = stringResource(ATMR.strings.text_cleanup_models_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(cleanupPacks, key = { "cleanup_${it.id}" }) { pack ->
                    ModelPackCard(
                        pack = pack,
                        formattedTotal = Formatter.formatShortFileSize(context, pack.totalBytes),
                        formattedInstalled = Formatter.formatShortFileSize(context, pack.installedBytes),
                        onDownload = { manager.downloadPack(pack.id) },
                        onPause = { manager.pauseOrCancel(pack.id) },
                        onDiscardPartial = { manager.discardPartialDownload(pack.id) },
                        onRemove = { manager.removePack(pack.id) },
                    )
                }
            }
        }
    }
}
