package com.brumeh.retrosetup.emulators

import android.content.Context
import com.brumeh.retrosetup.bios.EmuFileKind
import com.brumeh.retrosetup.bios.EmulatorFiles
import com.brumeh.retrosetup.shell.Apk
import com.brumeh.retrosetup.shell.Privilege
import com.brumeh.retrosetup.shell.ShellManager
import com.brumeh.retrosetup.shell.sq
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The PS3 system software ARMSX3 installs in its first setup, from Sony's own update server. The
 * list names the current full image (`…/image/us/<date>_<id>/PS3UPDAT.PUP`, 206 197 916 bytes for
 * 4.93); the servers answer on plain HTTP only (network_security_config allows these hosts).
 */
object Ps3Firmware {
    const val LIST = "http://fus01.ps3.update.playstation.net/update/ps3/list/us/ps3-updatelist.txt"

    /** 4.93's size: shown until the server's own answer arrives. */
    const val APPROX_SIZE = 206_197_916L

    /** Room the download needs besides the file (it is moved, not copied, into place). */
    private const val MARGIN = 16L shl 20

    fun needs(size: Long?) = (size ?: APPROX_SIZE) + MARGIN

    /** The full image's address in the update list (not the PS3PATCH.PUP incremental one). */
    fun imageUrl(list: String): String? = Regex("""CDN=(http[^;\s]*/PS3UPDAT\.PUP)""").find(list)?.groupValues?.get(1)

    /** A PUP starts with "SCEUF". */
    fun isPup(head: ByteArray) = head.size >= 5 && String(head, 0, 5, Charsets.US_ASCII) == "SCEUF"

    /** The image's size from a HEAD request, null when the server does not say. Blocking. */
    fun size(): Long? = com.brumeh.retrosetup.download {
        val url = imageUrl(Apk.get(LIST)) ?: throw com.brumeh.retrosetup.DownloadFailed()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply { requestMethod = "HEAD"; connectTimeout = 15_000; readTimeout = 15_000 }
        try { conn.contentLengthLong.takeIf { it > 0 } } finally { conn.disconnect() }
    }

    /**
     * Downloads the image to our own folder, checks it, then moves it to where ARMSX3's file browser
     * looks: a cut download never leaves a broken PS3UPDAT.PUP there. Returns its path.
     */
    suspend fun fetch(context: Context, shell: ShellManager, onProgress: (Float?) -> Unit): String = withContext(Dispatchers.IO) {
        val url = com.brumeh.retrosetup.download { imageUrl(Apk.get(LIST)) } ?: throw com.brumeh.retrosetup.DownloadFailed()
        val expected = size()
        val tmp = File(context.getExternalFilesDir(null), "staging/PS3UPDAT.PUP.part")
        try {
            Apk.download(url, tmp, onProgress)
            onProgress(null)
            val head = ByteArray(5).also { b -> tmp.inputStream().use { it.read(b) } }
            val len = tmp.length()
            if (!isPup(head) || (expected != null && len != expected)) throw com.brumeh.retrosetup.DownloadFailed()
            val target = EmulatorFiles.target(EmuFileKind.PS3_FIRMWARE, Standalone.ARMSX3, "PS3UPDAT.PUP")
            // Same volume: a rename with all-files access; else uid shell moves it (and reports its size).
            val moved = tmp.renameTo(File(target)) ||
                (shell.status.value.hasShell && shell.exec(Privilege.SHELL, "mv -f ${sq(tmp.path)} ${sq(target)} && stat -c %s ${sq(target)}").output.trim() == len.toString()) ||
                runCatching { tmp.copyTo(File(target), overwrite = true).length() == len }.getOrDefault(false)
            if (!moved) throw com.brumeh.retrosetup.DownloadFailed()
            target
        } finally {
            tmp.delete()
        }
    }
}
