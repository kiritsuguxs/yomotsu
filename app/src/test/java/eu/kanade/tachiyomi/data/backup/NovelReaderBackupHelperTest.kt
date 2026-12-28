package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.models.BackupPreference
import eu.kanade.tachiyomi.data.backup.models.FloatPreferenceValue
import eu.kanade.tachiyomi.data.backup.models.StringPreferenceValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NovelReaderBackupHelperTest {

    @Test
    fun `exportReaderPreferences exports only UI and TTS keys and excludes pos_ keys`() {
        val raw = mapOf<String, Any>(
            "font_size" to 18f,
            "theme_name" to "AMOLED",
            "novel_tts_speed" to 1.25f,
            "pos_123" to "0.5|400|1700000000000",
            "unknown_key" to "ignored",
        )
        val exported = NovelReaderBackupHelper.exportReaderPreferences(raw)
        assertEquals(3, exported.size)
        assertTrue(exported.all { it.key.startsWith(NovelReaderBackupHelper.KEY_PREFIX) })
        assertFalse(exported.any { it.key.contains("pos_") || it.key.contains("unknown_key") })
    }

    @Test
    fun `partitionPreferences splits app and novel reader preferences cleanly`() {
        val prefs = listOf(
            BackupPreference("theme_mode", StringPreferenceValue("DARK")),
            BackupPreference("${NovelReaderBackupHelper.KEY_PREFIX}font_size", FloatPreferenceValue(20f)),
            BackupPreference("${NovelReaderBackupHelper.KEY_PREFIX}pos_42", StringPreferenceValue("0.1|10|999")),
        )
        val (appPrefs, novelPrefs) = NovelReaderBackupHelper.partitionPreferences(prefs)
        assertEquals(1, appPrefs.size)
        assertEquals("theme_mode", appPrefs.single().key)
        assertEquals(1, novelPrefs.size)
        assertEquals("font_size", novelPrefs.single().key)
    }

    @Test
    fun `shouldOverwriteLocalScrollPos only accepts strictly newer timestamps`() {
        assertFalse(NovelReaderBackupHelper.shouldOverwriteLocalScrollPos("0.5|10|100", null))
        assertTrue(NovelReaderBackupHelper.shouldOverwriteLocalScrollPos(null, "0.5|10|100"))
        assertTrue(NovelReaderBackupHelper.shouldOverwriteLocalScrollPos("0.2|5|100", "0.7|90|200"))
        assertFalse(NovelReaderBackupHelper.shouldOverwriteLocalScrollPos("0.7|90|200", "0.2|5|100"))
        assertFalse(NovelReaderBackupHelper.shouldOverwriteLocalScrollPos("0.7|90|200", "0.2|5|200"))
    }

    @Test
    fun `BackupOptions round-trips novelReaderSettings flag and defaults false for legacy arrays`() {
        val options = BackupOptions(novelReaderSettings = true)
        assertTrue(BackupOptions.fromBooleanArray(options.asBooleanArray()).novelReaderSettings)
        assertFalse(BackupOptions.fromBooleanArray(booleanArrayOf(true, true)).novelReaderSettings)
    }
}
