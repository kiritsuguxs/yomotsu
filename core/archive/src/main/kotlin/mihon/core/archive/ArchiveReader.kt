package mihon.core.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import me.zhanghai.android.libarchive.ArchiveException
import java.io.Closeable
import java.io.FileDescriptor
import java.io.InputStream

class ArchiveReader(pfd: ParcelFileDescriptor) : Closeable {
    private val size = pfd.statSize
    private val useMmap = size > 0 && size <= MAX_MMAP_SIZE
    private val address: Long = if (useMmap) {
        Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)
    } else {
        0L
    }
    private val ownedFd: FileDescriptor? = if (useMmap) null else Os.dup(pfd.fileDescriptor)

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T = openStream().use {
        block(generateSequence { it.getNextEntry() })
    }

    fun getInputStream(entryName: String): InputStream? {
        val archive = openStream()
        try {
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.name == entryName) {
                    return archive
                }
            }
        } catch (e: ArchiveException) {
            archive.close()
            throw e
        }
        archive.close()
        return null
    }

    private fun openStream(): ArchiveInputStream {
        return if (useMmap) {
            ArchiveInputStream(address, size)
        } else {
            ArchiveInputStream(checkNotNull(ownedFd))
        }
    }

    override fun close() {
        if (useMmap) {
            Os.munmap(address, size)
        } else {
            ownedFd?.let { Os.close(it) }
        }
    }

    private companion object {
        // Memory-mapping very large archives can exhaust the address space on 32-bit
        // devices and makes the whole file resident, so stream those through a file
        // descriptor instead.
        const val MAX_MMAP_SIZE = 256L * 1024L * 1024L
    }
}
