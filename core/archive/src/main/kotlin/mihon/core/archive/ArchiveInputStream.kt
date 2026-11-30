package mihon.core.archive

import android.os.ParcelFileDescriptor
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.io.FileDescriptor
import java.io.InputStream
import java.nio.ByteBuffer
import kotlin.concurrent.Volatile
import mihon.core.archive.ArchiveEntry as MihonArchiveEntry

internal class ArchiveInputStream private constructor(
    private val buffer: Long,
    private val size: Long,
    private val sourceFd: Int?,
) : InputStream() {
    private val lock = Any()

    @Volatile
    private var isClosed = false

    private val archive = Archive.readNew()

    constructor(buffer: Long, size: Long) : this(buffer, size, null)

    constructor(fd: FileDescriptor) : this(0L, 0L, ParcelFileDescriptor.dup(fd).detachFd())

    init {
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            if (sourceFd != null) {
                Archive.readOpenFd(archive, sourceFd, FD_BLOCK_SIZE)
            } else {
                Archive.readOpenMemoryUnsafe(archive, buffer, size)
            }
        } catch (e: ArchiveException) {
            close()
            throw e
        }
    }

    private val oneByteBuffer = ByteBuffer.allocateDirect(1)

    override fun read(): Int {
        synchronized(lock) {
            if (isClosed) return -1
            read(oneByteBuffer)
            return if (oneByteBuffer.hasRemaining()) oneByteBuffer.get().toUByte().toInt() else -1
        }
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (off < 0 || len < 0 || len > b.size - off) {
            throw IndexOutOfBoundsException()
        }
        if (len == 0) return 0
        synchronized(lock) {
            if (isClosed) return -1
            if (off == 0 && len == b.size) {
                val buffer = ByteBuffer.wrap(b)
                read(buffer)
                return if (buffer.hasRemaining()) buffer.remaining() else -1
            }
            val scratch = ByteArray(len)
            val buffer = ByteBuffer.wrap(scratch)
            read(buffer)
            val bytesRead = buffer.remaining()
            if (bytesRead <= 0) return -1
            scratch.copyInto(
                destination = b,
                destinationOffset = off,
                startIndex = 0,
                endIndex = bytesRead,
            )
            return bytesRead
        }
    }

    private fun read(buffer: ByteBuffer) {
        buffer.clear()
        Archive.readData(archive, buffer)
        buffer.flip()
    }

    override fun close() {
        synchronized(lock) {
            if (isClosed) return
            isClosed = true
            runCatching { Archive.readFree(archive) }
            if (sourceFd != null) {
                runCatching { ParcelFileDescriptor.adoptFd(sourceFd).close() }
            }
        }
    }

    fun getNextEntry(): MihonArchiveEntry? {
        return Archive.readNextHeader(archive).takeUnless { it == 0L }?.let { entry ->
            val name = ArchiveEntry.pathnameUtf8(entry) ?: ArchiveEntry.pathname(entry)?.decodeToString() ?: return null
            val isFile = ArchiveEntry.filetype(entry) == ArchiveEntry.AE_IFREG
            MihonArchiveEntry(name, isFile)
        }
    }

    private companion object {
        const val FD_BLOCK_SIZE = 64L * 1024L
    }
}
