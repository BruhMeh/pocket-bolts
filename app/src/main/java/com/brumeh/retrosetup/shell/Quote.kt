package com.brumeh.retrosetup.shell

/** Single-quotes [s] for sh. */
fun sq(s: String): String = "'" + s.replace("'", "'\\''") + "'"
