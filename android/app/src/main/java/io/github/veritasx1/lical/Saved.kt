package io.github.veritasx1.lical

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Why what is in memory is not on the disk (card a9fc3cdf). */
enum class NotSaved { Full, Other }

/** The sealed calendar on the disk, with the version before it. The new one is written whole and really on the disk before it takes
 *  the old one's place, in one step: at no moment there is none. Twin of the same rule in store.py. */
internal object Saved {
    fun before(sealed: File) = File(sealed.parentFile, sealed.nameWithoutExtension + ".vorige.lical")

    /** Throws when it could not be written; the version so far stays then. [damaged]: that one cannot be read – it is put aside, not kept as the one before. */
    fun write(sealed: File, data: ByteArray, damaged: Boolean, put: (File, ByteArray) -> Unit) {
        sealed.parentFile?.mkdirs()
        val new = File(sealed.parentFile, sealed.name + ".tmp")
        try {
            put(new, data)
            if (sealed.exists()) {
                if (damaged) { if (!sealed.renameTo(File(sealed.parentFile, "${sealed.nameWithoutExtension}.beschaedigt-${System.currentTimeMillis()}.lical"))) throw IOException("rename") }
                else keep(sealed)
            }
            if (!new.renameTo(sealed)) throw IOException("rename")
        } catch (error: Exception) {
            new.delete()
            throw error
        }
    }

    /** A copy of the version so far, with its time. No room for it: saving goes on, an older one stays. */
    private fun keep(sealed: File) {
        val second = File(sealed.parentFile, before(sealed).name + ".tmp")
        val done = runCatching { through(second, sealed.readBytes()); second.setLastModified(sealed.lastModified()); second.renameTo(before(sealed)) }.getOrDefault(false)
        if (!done) second.delete()
    }

    fun through(file: File, data: ByteArray) = FileOutputStream(file).use { it.write(data); it.fd.sync() }

    fun why(error: Throwable): NotSaved {
        val full = generateSequence(error) { it.cause }.take(5).any { cause ->
            (cause as? android.system.ErrnoException)?.errno.let { it == android.system.OsConstants.ENOSPC || it == android.system.OsConstants.EDQUOT && it != 0 } ||
                "ENOSPC" in cause.message.orEmpty()
        }
        return if (full) NotSaved.Full else NotSaved.Other
    }
}
