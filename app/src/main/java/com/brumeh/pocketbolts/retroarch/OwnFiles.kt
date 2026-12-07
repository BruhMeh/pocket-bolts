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

    /** The kept copy of the user's [file]: the one already there under either name, else the new name. */
    fun kept(file: File): File = listOf(KEEP, OLD_KEEP).map { File(file.path + it) }.firstOrNull { it.exists() } ?: File(file.path + KEEP)

    fun isKept(name: String) = name.endsWith(KEEP) || name.endsWith(OLD_KEEP)
}

/**
 * Writes [text] to [file] when not null, or removes it. Only files this app marked are ever
 * deleted; a user's own file in the way is kept as `<name>.before-pocketbolts` first.
 */
fun writeOwnFile(file: File, text: String?) {
    val ours = file.exists() && Marks.ours(file.readText())
    if (file.exists() && !ours) {
        val keep = Marks.kept(file)
        if (!keep.exists()) file.renameTo(keep)
    }
    if (text == null) {
        if (ours) file.delete()
    } else {
        file.parentFile!!.mkdirs()
        file.writeText(text)
    }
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
