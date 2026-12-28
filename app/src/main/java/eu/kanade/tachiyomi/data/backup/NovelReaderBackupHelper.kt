package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.BackupPreference
import eu.kanade.tachiyomi.data.backup.models.BooleanPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.FloatPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.IntPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.LongPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.StringSetPreferenceValue

object NovelReaderBackupHelper {

    const val PREFS_NAME = "novel_reader_prefs"
    const val KEY_PREFIX = "__NOVEL_READER_"

    val BACKUP_KEYS: Set<String> = setOf(
        "font_size",
        "line_height_mult",
        "paragraph_spacing",
        "horizontal_margin",
        "justify_text",
        "font_family",
        "volume_keys_scroll",
        "theme_name",
        "theme_index",
        "novel_tts_voice",
        "novel_tts_speed",
        "novel_tts_auto_advance",
    )

    @Suppress("UNCHECKED_CAST")
    fun exportReaderPreferences(allPrefs: Map<String, *>): List<BackupPreference> {
        return allPrefs.mapNotNull { (key, value) ->
            if (key !in BACKUP_KEYS || key.startsWith("pos_")) return@mapNotNull null
            val prefixedKey = "$KEY_PREFIX$key"
            when (value) {
                is Int -> BackupPreference(prefixedKey, IntPreferenceValue(value))
                is Long -> BackupPreference(prefixedKey, LongPreferenceValue(value))
                is Float -> BackupPreference(prefixedKey, FloatPreferenceValue(value))
                is String -> BackupPreference(prefixedKey, StringPreferenceValue(value))
                is Boolean -> BackupPreference(prefixedKey, BooleanPreferenceValue(value))
                is Set<*> -> (value as? Set<String>)?.let {
                    BackupPreference(prefixedKey, StringSetPreferenceValue(it))
                }
                else -> null
            }
        }
    }

    fun partitionPreferences(
        prefs: List<BackupPreference>,
    ): Pair<List<BackupPreference>, List<BackupPreference>> {
        val appPrefs = ArrayList<BackupPreference>(prefs.size)
        val novelPrefs = ArrayList<BackupPreference>()
        for (pref in prefs) {
            if (pref.key.startsWith(KEY_PREFIX)) {
                val rawKey = pref.key.removePrefix(KEY_PREFIX)
                if (rawKey in BACKUP_KEYS) {
                    novelPrefs.add(pref.copy(key = rawKey))
                }
            } else {
                appPrefs.add(pref)
            }
        }
        return appPrefs to novelPrefs
    }

    fun extractScrollTimestamp(rawPosition: String?): Long {
        if (rawPosition.isNullOrBlank()) return 0L
        val parts = rawPosition.split('|')
        return parts.getOrNull(2)?.trim()?.toLongOrNull() ?: 0L
    }

    fun shouldOverwriteLocalScrollPos(localRaw: String?, backupRaw: String?): Boolean {
        if (backupRaw.isNullOrBlank()) return false
        if (localRaw.isNullOrBlank()) return true
        val backupTs = extractScrollTimestamp(backupRaw)
        val localTs = extractScrollTimestamp(localRaw)
        return when {
            backupTs > localTs -> true
            backupTs < localTs -> false
            else -> false
        }
    }
}
