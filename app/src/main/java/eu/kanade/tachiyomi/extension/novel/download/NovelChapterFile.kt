package eu.kanade.tachiyomi.extension.novel.download

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal object NovelChapterFile {
    fun writeAtomic(target: File, content: String) {
        val parent = requireNotNull(target.parentFile)
        check(parent.isDirectory || parent.mkdirs()) { "Unable to create novel directory" }
        val temporary = File.createTempFile(target.name, ".tmp", parent)
        try {
            FileOutputStream(temporary).use {
                it.write(content.toByteArray(Charsets.UTF_8))
                it.fd.sync()
            }
            // Fail without touching the previous chapter if atomic replacement is unavailable.
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
    }
}
