package eu.kanade.tachiyomi.data.backup

import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupCategory
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupEntryMediaType
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class BackupDecoderTest {
    private fun gzip(bytes: ByteArray): ByteArray {
        val buffer = ByteArrayOutputStream()
        GZIPOutputStream(buffer).use { it.write(bytes) }
        return buffer.toByteArray()
    }

    @Test
    fun `missing job options never enable private settings or extra restore targets`() {
        val flags = booleanArrayOf(true, false)
        val backup = eu.kanade.tachiyomi.data.backup.create.BackupOptions.fromBooleanArray(flags)
        val restore = eu.kanade.tachiyomi.data.backup.restore.RestoreOptions.fromBooleanArray(flags)
        assertEquals(true, backup.libraryEntries)
        assertEquals(false, backup.privateSettings)
        assertEquals(false, restore.extensionStores)
        assertEquals(false, restore.sourceSettings)
    }

    @Test
    fun `chapter progress bookmarks categories and media types survive compression`() {
        val book = BackupManga(
            source = 42L,
            url = "/novel",
            title = "O amanhã",
            chapters = listOf(BackupChapter("/one", "Início", bookmark = true, lastPageRead = 17L)),
            categories = listOf(3L),
        )
        val backup = Backup(
            backupManga = listOf(book),
            backupCategories = listOf(BackupCategory("Leitura", 3L)),
            backupEntryMediaTypes = listOf(BackupEntryMediaType(42L, "/novel", 2L)),
        )
        val bytes = ProtoBuf.encodeToByteArray(Backup.serializer(), backup)
        for (data in listOf(bytes, gzip(bytes))) {
            val copy = decodeBackupStream(data.inputStream(), ProtoBuf)
            val restored = copy.backupManga.single()
            assertEquals(book.title, restored.title)
            assertEquals(book.categories, restored.categories)
            assertEquals("Leitura", copy.backupCategories.single().name)
            assertEquals(17L, restored.chapters.single().lastPageRead)
            assertEquals(true, restored.chapters.single().bookmark)
            assertEquals(backup.backupEntryMediaTypes, copy.backupEntryMediaTypes)
        }
    }

    @Test
    fun `legacy json supports byte order mark and extra fields`() {
        val bytes = "\uFEFF  {\r\n \"backupManga\": [], \"legacy\": true}".encodeToByteArray()
        for (data in listOf(bytes, gzip(bytes))) {
            val restored = decodeBackupStream(data.inputStream(), ProtoBuf)
            assertEquals(0, restored.backupManga.size)
        }
    }

    @Test
    fun `truncated gzip is rejected`() {
        val data = gzip("""{"backupManga":[]}""".encodeToByteArray())
        assertThrows(java.io.IOException::class.java) {
            decodeBackupStream(data.copyOf(data.size - 4).inputStream(), ProtoBuf)
        }
    }
}
