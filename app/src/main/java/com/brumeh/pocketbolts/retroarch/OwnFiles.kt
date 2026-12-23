package com.brumeh.pocketbolts.retroarch

import android.content.Context
import android.media.MediaScannerConnection
import java.io.File

/**
 * How this app marks the files it writes, and the copies of the user's own files it keeps. The app
 * was called RetroSetup before: files written under those names are still recognised as ours.
 */
object Marks {
    const val MARK = "# Made by Pocket Bolts"
    const val OLD_MARK = "# Made by RetroSetup"
    const val KEEP = ".before-pocketbolts"
    const val OLD_KEEP = ".before-retrosetup"

    /** [text] is a file this app wrote, under either name. */
    fun ours(text: String) = MARK in text || OLD_MARK in text

    fun isMarkLine(line: String?) = line == MARK || line == OLD_MARK

    /** The first kept copy of the user's [file]: the one already there under either name, else the new name. */
    fun kept(file: File): File = listOf(KEEP, OLD_KEEP).map { File(file.path + it) }.firstOrNull { it.exists() } ?: File(file.path + KEEP)

    /** The kept copies of [file], oldest first: the first under either name, then `<name>.before-pocketbolts-2`, `-3`... */
    fun copies(file: File): List<File> {
        val dir = file.absoluteFile.parentFile ?: return emptyList()
        val first = listOf(KEEP, OLD_KEEP).map { File(dir, file.name + it) }.filter { it.isFile }
        val more = dir.listFiles().orEmpty().filter { it.isFile }.mapNotNull { f -> number(f.name, file.name)?.let { it to f } }.sortedBy { it.first }.map { it.second }
        return first + more
    }

    /** The newest kept copy of [file], or null. */
    fun newest(file: File): File? = copies(file).lastOrNull()

    /** Where the next copy of [file] goes: the first name, or one number past the highest copy. */
    fun next(file: File): File {
        val dir = file.absoluteFile.parentFile!!
        val copies = copies(file)
        if (copies.isEmpty()) return File(dir, file.name + KEEP)
        return File(dir, "${file.name}$KEEP-${copies.maxOf { number(it.name, file.name) ?: 1 } + 1}")
    }

    private fun number(name: String, of: String): Int? =
        name.removePrefix("$of$KEEP-").takeIf { it != name && it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()

    fun isKept(name: String) = name.endsWith(KEEP) || name.endsWith(OLD_KEEP) || Regex(Regex.escape(KEEP) + "-\\d+$").containsMatchIn(name)
}

/** A person's [file] could not be set aside, so nothing was written over it. */
class CantKeep(val file: File) : java.io.IOException("could not keep a copy of ${file.path}")

/** Where a person's file was set aside: [copy], new ([made]) or one already kept with the same bytes. */
data class Aside(val copy: File, val made: Boolean)

/**
 * Sets a person's [file] aside before a write over it: the first copy is never replaced, the next
 * ones are numbered, and bytes already kept in a copy make no new one. Null when there is no file.
 * Throws [CantKeep] when it could not be kept; the caller must then not write.
 */
fun setAside(file: File, keep: (File, File) -> Boolean = ::moveOrCopy): Aside? {
    if (!file.isFile) return null
    val bytes = file.readBytes()
    Marks.copies(file).lastOrNull { it.length() == bytes.size.toLong() && it.readBytes().contentEquals(bytes) }?.let { return Aside(it, false) }
    val to = Marks.next(file)
    if (!keep(file, to)) throw CantKeep(file)
    return Aside(to, true)
}

/** Renames [from] to [to]; where the rename fails, a copy checked byte for byte (the original stays). */
fun moveOrCopy(from: File, to: File, rename: (File, File) -> Boolean = File::renameTo): Boolean =
    rename(from, to) || runCatching { from.copyTo(to); to.readBytes().contentEquals(from.readBytes()) }.getOrDefault(false).also { if (!it) to.delete() }

/**
 * Writes [text] to [file] when not null, or removes it. Only files this app marked are ever
 * deleted; a user's own file in the way is set aside first ([setAside]), and left alone on removal.
 */
fun writeOwnFile(file: File, text: String?) {
    val ours = file.isFile && Marks.ours(file.readText())
    if (text == null) {
        if (ours) file.delete()
        return
    }
    if (!ours) setAside(file)
    file.parentFile!!.mkdirs()
    file.writeText(text)
}

/** Removes our [file] and puts back the person's newest kept copy in its place; a person's own file there stays. */
fun removeOwnFile(file: File) {
    writeOwnFile(file, null)
    if (!file.exists()) Marks.newest(file)?.renameTo(file)
}

/**
 * Deletes [files] from shared storage and has the media scanner drop their rows: a plain delete
 * left the MediaStore row of a zip an emulator saved through the file picker, so the picker's
 * Downloads kept listing the gone file.
 */
fun deleteShared(context: Context, vararg files: File) {
    files.forEach { it.delete() }
    MediaScannerConnection.scanFile(context, files.map { it.path }.toTypedArray(), null, null)
}
