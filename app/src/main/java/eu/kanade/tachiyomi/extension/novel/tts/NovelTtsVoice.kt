package eu.kanade.tachiyomi.extension.novel.tts

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.at.ATMR

enum class NovelTtsVoice(
    val id: String,
    val title: StringResource,
    val subtitle: StringResource,
    val isOnline: Boolean,
) {
    EDGE_FRANCISCA(
        id = EdgeTtsClient.VOICE_FRANCISCA,
        title = ATMR.strings.novel_voice_francisca_title,
        subtitle = ATMR.strings.novel_voice_francisca_summary,
        isOnline = true,
    ),
    EDGE_THALITA(
        id = EdgeTtsClient.VOICE_THALITA,
        title = ATMR.strings.novel_voice_thalita_title,
        subtitle = ATMR.strings.novel_voice_thalita_summary,
        isOnline = true,
    ),
    EDGE_ANTONIO(
        id = EdgeTtsClient.VOICE_ANTONIO,
        title = ATMR.strings.novel_voice_antonio_title,
        subtitle = ATMR.strings.novel_voice_antonio_summary,
        isOnline = true,
    ),
    ANDROID_NATIVE(
        id = "android_native",
        title = ATMR.strings.novel_voice_android_title,
        subtitle = ATMR.strings.novel_voice_android_summary,
        isOnline = false,
    );

    companion object {
        fun fromId(id: String?): NovelTtsVoice {
            return entries.firstOrNull { it.id == id } ?: EDGE_FRANCISCA
        }
    }
}
