package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.create.creators.PreferenceBackupCreator
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.telegram.TelegramPreferences

class PreferenceBackupPrivacyTest {

    private class MapPreferenceStore : PreferenceStore {
        private val data = mutableMapOf<String, Any>()

        private inner class MapPreference<T : Any>(
            private val key: String,
            private val default: T,
        ) : Preference<T> {
            override fun key(): String = key

            @Suppress("UNCHECKED_CAST")
            override fun get(): T = (data[key] as? T) ?: default

            override fun set(value: T) {
                data[key] = value
            }

            override fun isSet(): Boolean = data.containsKey(key)

            override fun delete() {
                data.remove(key)
            }

            override fun defaultValue(): T = default

            override fun changes(): Flow<T> = MutableStateFlow(get())

            override fun stateIn(scope: CoroutineScope): StateFlow<T> = MutableStateFlow(get())
        }

        override fun getString(key: String, defaultValue: String): Preference<String> = MapPreference(key, defaultValue)
        override fun getLong(key: String, defaultValue: Long): Preference<Long> = MapPreference(key, defaultValue)
        override fun getInt(key: String, defaultValue: Int): Preference<Int> = MapPreference(key, defaultValue)
        override fun getFloat(key: String, defaultValue: Float): Preference<Float> = MapPreference(key, defaultValue)
        override fun getBoolean(key: String, defaultValue: Boolean): Preference<Boolean> = MapPreference(key, defaultValue)
        override fun getStringSet(key: String, defaultValue: Set<String>): Preference<Set<String>> = MapPreference(key, defaultValue)

        override fun <T> getObjectFromString(
            key: String,
            defaultValue: T,
            serializer: (T) -> String,
            deserializer: (String) -> T,
        ): Preference<T> = throw UnsupportedOperationException()

        override fun <T> getObjectFromInt(
            key: String,
            defaultValue: T,
            serializer: (T) -> Int,
            deserializer: (Int) -> T,
        ): Preference<T> = throw UnsupportedOperationException()

        override fun <T> getObjectSetFromStringSet(
            key: String,
            defaultValue: Set<T>,
            serializer: (T) -> String,
            deserializer: (String) -> T?,
        ): Preference<Set<T>> = throw UnsupportedOperationException()

        override fun getAll(): Map<String, *> = data.toMap()
    }

    private fun populatedStore(): MapPreferenceStore {
        val store = MapPreferenceStore()
        val tg = TelegramPreferences(store)
        tg.botToken.set("123:secret")
        tg.chatId.set("-100123")
        tg.cloudPersonalChatId.set("987654")
        tg.cloudVerifiedBotUsername.set("my_bot")
        tg.extensionChannelsJson.set("[{\"id\":1}]")
        tg.extensionWorksJson.set("[{\"id\":2}]")
        tg.lastIndexMessageId.set(42L)
        tg.autoSyncLocalSourceToCloud.set(true)
        tg.cloudHistoryJson.set("[{\"id\":\"h1\"}]")
        tg.cloudWorkDestinationsJson.set("[{\"mangaId\":1,\"topicId\":9}]")
        tg.cloudKnownTopicsJson.set("[{\"topicId\":9}]")
        tg.localCloudUploadQueueJson.set("[{\"file\":\"a.cbz\"}]")
        tg.localCloudSyncedHashesJson.set("[\"abc\"]")
        tg.cloudSetupVerified.set(true)
        tg.extensionSchemaVersion.set(2)
        // Safe settings that should remain backed up
        tg.cloudUploadNamingMode.set("CLEAN")
        tg.cloudUploadNamingTemplate.set("{title} - {chapter}.{ext}")
        tg.extensionOrganizeMode.set("BY_TOPIC")
        tg.extensionWifiOnly.set(true)
        return store
    }

    @Test
    fun `default backup excludes credentials, personal data, destinations, history, and runtime queues`() {
        val creator = PreferenceBackupCreator(
            sourceManager = mockk(relaxed = true),
            preferenceStore = populatedStore(),
        )
        val keys = creator.createApp(
            includePrivatePreferences = false,
            includeTelegramCloudData = false,
        ).map { it.key }.toSet()

        assertFalse("pref_telegram_bot_token" in keys)
        assertFalse("pref_telegram_chat_id" in keys)
        assertFalse("pref_telegram_cloud_personal_chat_id" in keys)
        assertFalse("pref_telegram_cloud_bot_username" in keys)
        assertFalse("pref_telegram_extension_channels_v1" in keys)
        assertFalse("pref_telegram_extension_works_v1" in keys)
        assertFalse("pref_telegram_index_msg_id" in keys)
        assertFalse("pref_telegram_auto_sync_local_source" in keys)
        assertFalse("pref_telegram_cloud_history_v1" in keys)
        assertFalse("pref_telegram_cloud_work_destinations_v1" in keys)
        assertFalse("pref_telegram_cloud_known_topics_v1" in keys)
        assertFalse("pref_telegram_local_upload_queue_v1" in keys)
        assertFalse("pref_telegram_local_synced_hashes_v1" in keys)
        assertFalse("pref_telegram_cloud_verified" in keys)
        assertFalse("pref_telegram_extension_schema_ver" in keys)

        assertTrue("pref_telegram_cloud_naming_mode" in keys)
        assertTrue("pref_telegram_cloud_naming_template" in keys)
        assertTrue("pref_telegram_extension_organize_mode" in keys)
        assertTrue("pref_telegram_extension_wifi_only" in keys)
    }

    @Test
    fun `telegramCloudData includes destinations and history without credentials or queues`() {
        val creator = PreferenceBackupCreator(
            sourceManager = mockk(relaxed = true),
            preferenceStore = populatedStore(),
        )
        val keys = creator.createApp(
            includePrivatePreferences = false,
            includeTelegramCloudData = true,
        ).map { it.key }.toSet()

        assertTrue("pref_telegram_cloud_history_v1" in keys)
        assertTrue("pref_telegram_cloud_work_destinations_v1" in keys)
        assertTrue("pref_telegram_cloud_known_topics_v1" in keys)
        assertFalse("pref_telegram_bot_token" in keys)
        assertFalse("pref_telegram_cloud_personal_chat_id" in keys)
        assertFalse("pref_telegram_local_upload_queue_v1" in keys)
    }

    @Test
    fun `privatePreferences includes credentials without queues or cloud history`() {
        val creator = PreferenceBackupCreator(
            sourceManager = mockk(relaxed = true),
            preferenceStore = populatedStore(),
        )
        val keys = creator.createApp(
            includePrivatePreferences = true,
            includeTelegramCloudData = false,
        ).map { it.key }.toSet()

        assertTrue("pref_telegram_bot_token" in keys)
        assertTrue("pref_telegram_cloud_personal_chat_id" in keys)
        assertFalse("pref_telegram_cloud_history_v1" in keys)
        assertFalse("pref_telegram_cloud_work_destinations_v1" in keys)
        assertFalse("pref_telegram_local_upload_queue_v1" in keys)
        assertFalse("pref_telegram_local_synced_hashes_v1" in keys)
        assertFalse("pref_telegram_cloud_verified" in keys)
    }

    @Test
    fun `runtime Telegram queue keys are classified as app state and BackupOptions round-trips flag`() {
        assertTrue(Preference.isAppState("pref_telegram_local_upload_queue_v1"))
        assertTrue(Preference.isAppState("pref_telegram_local_synced_hashes_v1"))
        assertTrue(Preference.isAppState("pref_telegram_cloud_verified"))
        assertTrue(Preference.isAppState("pref_telegram_extension_schema_ver"))

        val original = eu.kanade.tachiyomi.data.backup.create.BackupOptions(telegramCloudData = true)
        val restored = eu.kanade.tachiyomi.data.backup.create.BackupOptions.fromBooleanArray(original.asBooleanArray())
        assertEquals(true, restored.telegramCloudData)
    }
}
