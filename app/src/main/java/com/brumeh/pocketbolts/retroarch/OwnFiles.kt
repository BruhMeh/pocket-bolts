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

    /** A write in progress beside its file: no emulator loads it, export leaves it out, the next write removes a leftover one. */
    const val TEMP = ".pocketbolts-tmp"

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

    /** Where the next copy of [file] goes: the first name, or one number past the highest copy. */
    fun next(file: File): File {
        val dir = file.absoluteFile.parentFile!!
        val copies = copies(file)
        if (copies.isEmpty()) return File(dir, file.name + KEEP)
        return File(dir, "${file.name}$KEEP-${copies.maxOf { number(it.name, file.name) ?: 1 } + 1}")
    }

    private fun number(name: String, of: String): Int? =
        name.removePrefix("$of$KEEP-").takeIf { it != name && it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()

    fun isTemp(name: String) = name.endsWith(TEMP)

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

/** Moves [from] over [to], replacing it in one step. */
fun moveOver(from: File, to: File): Boolean =
    runCatching { java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); true }.getOrDefault(false)

/**
 * Writes [bytes] to [file] so the file there is never cut or lost: the bytes go whole into a temp file beside it, then the
 * file there is set aside when it is the person's ([theirs]), then the temp takes its place. On any failure (a full disk)
 * the file there is back where it was and neither the temp nor a new copy is left. Returns where the person's file was kept.
 */
fun writeSafely(
    file: File,
    bytes: ByteArray,
    theirs: Boolean,
    keep: (File, File) -> Boolean = ::moveOrCopy,
    move: (File, File) -> Boolean = ::moveOver,
): Aside? {
    file.parentFile!!.mkdirs()
    val tmp = File(file.path + Marks.TEMP)
    tmp.delete()
    var aside: Aside? = null
    try {
        tmp.writeBytes(bytes)
        if (theirs) aside = setAside(file, keep)
        if (!move(tmp, file)) throw java.io.IOException("could not put ${file.path} in place")
        return aside
    } catch (e: Exception) {
        tmp.delete()
        // Set aside by a rename: it comes back; by a checked copy: the copy goes.
        aside?.takeIf { it.made }?.copy?.let { if (file.exists()) it.delete() else it.renameTo(file) }
        throw e
    }
}

/**
 * Writes [text] to [file] when not null, or removes it. Only files this app marked are ever
 * deleted; a user's own file in the way is set aside first ([writeSafely]), and left alone on removal.
 * With [keepEdits], one of ours that the person changed since is set aside too: it differs from the keys Bolts last
 * [written] there, or, with no record of them, the write would change it.
 */
fun writeOwnFile(file: File, text: String?, keepEdits: Boolean = false, written: Map<String, String>? = null) {
    val now = file.takeIf { it.isFile }?.readText()
    val ours = now != null && Marks.ours(now)
    if (text == null) {
        if (ours) file.delete()
        return
    }
    // Edited, and this write changes a value in it: a file holding only kept or added keys is not copied on every write.
    val edited = keepEdits && ours && RetroArchCfg.parse(now!!) != RetroArchCfg.parse(text) && (written?.let { RetroArchCfg.parse(now) != it } ?: true)
    writeSafely(file, text.toByteArray(), theirs = !ours || edited)
}

/**
 * Removes our [file] and puts back the person's newest kept copy in its place (a rename, else a copy checked by content,
 * which leaves the copy too); a person's own file there stays. A copy of our own file that they edited stays a copy: it
 * still carries our mark, so put back it would be taken for ours again.
 */
fun removeOwnFile(file: File, rename: (File, File) -> Boolean = File::renameTo) {
    writeOwnFile(file, null)
    if (!file.exists()) Marks.copies(file).lastOrNull { !Marks.ours(it.readText()) }?.let { moveOrCopy(it, file, rename) }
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
