package com.brumeh.pocketbolts.shell

/** Single-quotes [s] for sh. */
fun sq(s: String): String = "'" + s.replace("'", "'\\''") + "'"

/**
 * Shell suffix for a file just written into another app's Android/data [folder]: a root shell gives
 * it (and [file]'s folder) the folder's owner; uid shell cannot chown, so the file is made readable
 * and writable by all (the app is neither its owner nor in its group, ext_data_rw) and a folder
 * shell made is opened too. Measured on the Pocket Block: Cemu (u0_a97) is not in ext_data_rw.
 */
fun ownedLike(folder: String, file: String): String {
    val dir = sq(file.substringBeforeLast('/'))
    return " && { chown $(stat -c %u:%g ${sq(folder)}) $dir ${sq(file)} 2>/dev/null || { chmod 666 ${sq(file)}; chmod 2777 $dir; } 2>/dev/null; true; }"
}

/**
 * Shell suffix, run as root, for a file just created in another app's private data: its folder's
 * owner, mode 600 and the folder's SELinux label. restorecon can leave out the app's MLS categories
 * (seen on the Pocket DS), so the label is copied.
 */
fun ownedLikePrivate(file: String): String {
    val dir = sq(file.substringBeforeLast('/'))
    return "; chown $(stat -c %u:%g $dir) ${sq(file)}; chmod 600 ${sq(file)}; chcon $(ls -dZ $dir | cut -d' ' -f1) ${sq(file)}"
}
