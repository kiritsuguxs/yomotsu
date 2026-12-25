package eu.kanade.presentation.library.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import coil3.compose.AsyncImage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewLightDark
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import tachiyomi.presentation.core.components.Badge
import androidx.compose.ui.graphics.asImageBitmap
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.extension.novel.NovelExtensionManager
import eu.kanade.tachiyomi.util.system.LocaleHelper
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get



@Composable
internal fun DownloadsBadge(count: Int) {
    if (count > 0) {
        Badge(
            text = "$count",
            color = MaterialTheme.colorScheme.tertiary,
            textColor = MaterialTheme.colorScheme.onTertiary,
        )
    }
}

@Composable
internal fun UnreadBadge(count: Long) {
    if (count > 0) {
        Badge(text = "$count", color = androidx.compose.ui.graphics.Color(0xD921192E), textColor = androidx.compose.ui.graphics.Color.White)
    }
}


private fun getFlagEmoji(language: String): String {
    val rawLanguage = language.trim().lowercase()
    if (rawLanguage == "pt-pt" || rawLanguage == "pt_pt" || rawLanguage.contains("portugal")) {
        return "🇵🇹"
    }
    if (rawLanguage == "es-la") return "🇲🇽"

    val languageCode = LocaleHelper.mapNovelLangToCode(language).lowercase()
    return when (languageCode) {
        "pt-br", "pt" -> "🇧🇷"
        "en" -> "🇺🇸"
        "es", "es-es" -> "🇪🇸"
        "ja" -> "🇯🇵"
        "ko" -> "🇰🇷"
        "zh", "zh-hans", "zh-hant" -> "🇨🇳"
        "fr" -> "🇫🇷"
        "de" -> "🇩🇪"
        "it" -> "🇮🇹"
        "ru" -> "🇷🇺"
        "id" -> "🇮🇩"
        "vi" -> "🇻🇳"
        "th" -> "🇹🇭"
        "ar" -> "🇸🇦"
        "tr" -> "🇹🇷"
        "pl" -> "🇵🇱"
        "ro" -> "🇷🇴"
        else -> ""
    }
}

@Composable
internal fun LanguageBadge(
    isLocal: Boolean,
    sourceLanguage: String,
    sourceId: Long? = null,
) {
    if (isLocal) {
        Badge(
            imageVector = Icons.Outlined.Folder,
            color = MaterialTheme.colorScheme.tertiary,
            iconColor = MaterialTheme.colorScheme.onTertiary,
        )
    } else if (sourceLanguage.isNotEmpty()) {
        val extensionIcon = try {
            val extensionManager = Injekt.get<ExtensionManager>()
            sourceId?.let { extensionManager.getAppIconBitmapForSource(it)?.asImageBitmap() }
        } catch (e: Throwable) {
            null
        }
        val novelIconUrl = if (extensionIcon == null) {
            try {
                val novelExtensionManager = Injekt.get<NovelExtensionManager>()
                sourceId?.let { novelExtensionManager.getSourceIconUrl(it) }
            } catch (e: Throwable) {
                null
            }
        } else {
            null
        }
        val flag = getFlagEmoji(sourceLanguage)

        if (extensionIcon != null || !novelIconUrl.isNullOrBlank()) {
            Column(
                modifier = Modifier.clip(RoundedCornerShape(7.dp))
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .56f)).padding(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (extensionIcon != null) {
                    Image(
                        bitmap = extensionIcon,
                        contentDescription = null,
                        modifier = Modifier
                            .size(17.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                } else {
                    AsyncImage(
                        model = novelIconUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(17.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }
                if (flag.isNotEmpty()) {
                    Text(
                        text = flag,
                        fontSize = 12.sp,
                    )
                }
            }
        } else if (flag.isNotEmpty()) {
            Text(
                text = flag,
                fontSize = 12.sp,
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun BadgePreview() {
    TachiyomiPreviewTheme {
        Column {
            DownloadsBadge(count = 10)
            UnreadBadge(count = 10)
            LanguageBadge(isLocal = true, sourceLanguage = "EN")
            LanguageBadge(isLocal = false, sourceLanguage = "EN")
        }
    }
}
