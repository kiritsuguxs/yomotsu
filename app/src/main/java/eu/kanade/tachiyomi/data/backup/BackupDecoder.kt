package eu.kanade.tachiyomi.data.backup

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.data.backup.models.Backup
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import okio.buffer
import okio.gzip
import okio.source
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException

class BackupDecoder(
    private val context: Context,
    private val parser: ProtoBuf = Injekt.get(),
) {
    /**
     * Decode a potentially-gzipped backup.
     */
    fun decode(uri: Uri): Backup {
        val invalid = context.stringResource(MR.strings.invalid_backup_file_unknown)
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException(invalid)
        return try {
            input.use { decodeBackupStream(it, parser) }
        } catch (e: IllegalArgumentException) {
            throw IOException(invalid, e)
        }
    }
}

private val backupJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

/** Detect the format after decompression. A protobuf record may begin with a newline byte. */
internal fun decodeBackupStream(input: java.io.InputStream, parser: ProtoBuf): Backup {
    val source = input.source().buffer()
    val bytes = source.use {
        val gzip = it.peek().use { header -> header.readShort().toInt() == 0x1f8b }
        if (gzip) it.gzip().buffer().use { decoded -> decoded.readByteArray() } else it.readByteArray()
    }
    require(bytes.isNotEmpty())
    val bom = bytes.size >= 3 && bytes[0] == 0xef.toByte() && bytes[1] == 0xbb.toByte() && bytes[2] == 0xbf.toByte()
    var start = if (bom) 3 else 0
    while (start < bytes.size && bytes[start].toInt().toChar().isWhitespace()) start++
    if (start < bytes.size && bytes[start] == '{'.code.toByte()) {
        try {
            return backupJson.decodeFromString(Backup.serializer(), bytes.decodeToString(start))
        } catch (e: SerializationException) {
            // The first protobuf field can be 0x0a followed by a length of 123 ('{').
            if (bytes[0] != 0x0a.toByte()) throw e
        }
    }
    return parser.decodeFromByteArray(Backup.serializer(), bytes)
}
