package com.brumeh.pocketbolts.bios

import com.brumeh.pocketbolts.shell.Apk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Finds BIOS files by content (MD5), so a "PSX BIOS (USA).bin" left in Download still counts.
 * Needs all-files access (RetroArch.grantOwnStorage).
 */
class BiosScanner(private val cacheDir: File) {
    private val datFile get() = File(cacheDir, "System.dat")

    /** libretro's list of known dumps; downloaded once, then read from the cache. */
    suspend fun known(): List<KnownBios> = withContext(Dispatchers.IO) {
        if (!datFile.exists()) Apk.download(Bios.SYSTEM_DAT, datFile.apply { parentFile!!.mkdirs() }) {}
        Bios.parse(datFile.readText())
    }

    /**
     * MD5 of every candidate under [dirs] (absolute paths). Large files and other extensions are
     * skipped: no BIOS we check is bigger than a few MB, and hashing game images would take minutes.
     */
    suspend fun scan(dirs: List<String>, maxDepth: Int = 3): Map<String, List<String>> = withContext(Dispatchers.IO) {
        dirs.distinct().map(::File).filter { it.isDirectory }
            // Game folders hold hundreds of small zips: hashing them took minutes on the Pocket DS.
            .flatMap { root -> root.walkTopDown().maxDepth(maxDepth).onEnter { it == root || it.name.lowercase() !in SKIP_DIRS }.filter { f -> f.isFile && f.extension.lowercase() in EXTENSIONS && f.length() in 1..MAX_SIZE }.toList() }
            .distinctBy { it.canonicalPath }
            .groupBy({ md5(it) }, { it.path })
    }

    /** Copies a file found elsewhere into the BIOS folder under its expected name (never moves it). */
    suspend fun copyIn(source: String, biosDir: String, name: String) = withContext(Dispatchers.IO) {
        val target = File(biosDir, name)
        target.parentFile!!.mkdirs()
        File(source).copyTo(target, overwrite = true)
    }

    private fun md5(f: File): String {
        val d = MessageDigest.getInstance("MD5")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                d.update(buf, 0, n)
            }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val MAX_SIZE = 16L * 1024 * 1024
        /** Every BIOS we check has one of these; skips photos, music and documents. */
        val EXTENSIONS = setOf("bin", "rom", "img", "pce", "zip")
        val SKIP_DIRS = setOf("roms", "android", "saves", "states", "thumbnails")
    }
}
