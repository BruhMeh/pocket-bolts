package com.brumeh.retrosetup.retroarch

import java.io.File

/**
 * Writes [text] to [file] when not null, or removes it. Only files carrying [mark] are ever
 * deleted; a user's own file in the way is kept as `<name>.before-retrosetup` first.
 */
fun writeOwnFile(file: File, text: String?, mark: String) {
    val ours = file.exists() && mark in file.readText()
    if (file.exists() && !ours) {
        val keep = File(file.path + ".before-retrosetup")
        if (!keep.exists()) file.renameTo(keep)
    }
    if (text == null) {
        if (ours) file.delete()
    } else {
        file.parentFile!!.mkdirs()
        file.writeText(text)
    }
}
