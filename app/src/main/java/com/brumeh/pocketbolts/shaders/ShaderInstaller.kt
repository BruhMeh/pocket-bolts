package com.brumeh.pocketbolts.shaders

import com.brumeh.pocketbolts.R
import android.content.Context
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.shell.Apk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Puts the shader packs on shared storage and writes per-system presets into RetroArch's config
 * folder. Needs all-files access (RetroArch.grantOwnStorage).
 */
class ShaderInstaller(private val context: Context, private val retroArch: RetroArch) {
    private val root = File(ShaderPlan.ROOT)
    private val slang = File(root, "shaders_slang")

    private companion object {
        /** Files the downloaded packs lack: no reason to download them again. */
        const val KEY_GAPS = "shader_pack_gaps"
    }

    /** The official pack ships pixel_transparency; RetroArch 1.22.2's bundled copy does not. */
    fun packsInstalled() = File(slang, "handheld/shaders/pixel_transparency").isDirectory &&
        File(slang, "retro crisis").isDirectory

    /**
     * Makes sure every file [presets] (paths under the shaders folder) reference is there: the packs
     * are downloaded when missing, and again when a pack already there is too old for them (a
     * RetroArch-updated or older pack lacks newer passes). Our own presets are written first, as
     * they reference the pack. Files still missing after a fresh download are a gap in the packs
     * themselves: remembered, so they never cause another download (RetroArch then uses no filter there).
     */
    suspend fun ensureFiles(presets: Collection<String>, onProgress: (String, Float?) -> Unit) {
        retroArch.grantOwnStorage()
        val prefs = context.getSharedPreferences("setup", 0)
        val known = prefs.getStringSet(KEY_GAPS, emptySet()).orEmpty()
        fun missing() = SlangFiles.missing(presets, { File(root, it).takeIf(File::isFile)?.readText() }, { File(root, it).isFile })
        val before = withContext(Dispatchers.IO) { writeOwnPresets(); missing() }
        if (packsInstalled() && (before - known).isEmpty()) return
        if (before.isNotEmpty()) android.util.Log.i("Bolts", "shader files missing, downloading the packs again: ${before.take(5)}")
        installPacks(onProgress)
        val after = withContext(Dispatchers.IO) { missing() }
        if (after.isNotEmpty()) android.util.Log.w("Bolts", "shader files missing after the download: ${after.take(5)}")
        prefs.edit().putStringSet(KEY_GAPS, after).apply()
    }

    /** Downloads the official slang pack and Retro Crisis, both from their own sources. */
    suspend fun installPacks(onProgress: (String, Float?) -> Unit) = withContext(Dispatchers.IO) {
        retroArch.grantOwnStorage()
        val cache = File(context.externalCacheDir, "shaders").apply { mkdirs() }
        val slangZip = File(cache, "shaders_slang.zip")
        try {
            Apk.download(ShaderPlan.SLANG_ZIP, slangZip) { onProgress(context.getString(R.string.progress_dl_shaders), it) }
            onProgress(context.getString(R.string.progress_unpack_shaders), null)
            // Unpacked over an earlier copy: only what is new or larger counts.
            com.brumeh.pocketbolts.Space.ensure(slang, com.brumeh.pocketbolts.Space.unzipped(slangZip) { File(slang, it) })
            unzip(slangZip, slang) { it }
        } finally {
            slangZip.delete()
        }

        val rcUrl = com.brumeh.pocketbolts.shell.Github.latest(ShaderPlan.RC_REPO).assets
            .first { it.name.endsWith(".zip") }.browser_download_url
        val rcZip = File(cache, "retro-crisis.zip")
        // The zip holds "retro crisis/<resolution>/…" plus macOS leftovers.
        val rcName = { name: String -> name.takeUnless { "__MACOSX" in it || it.endsWith(".DS_Store") } }
        try {
            Apk.download(rcUrl, rcZip) { onProgress(context.getString(R.string.progress_dl_rc), it) }
            com.brumeh.pocketbolts.Space.ensure(slang, com.brumeh.pocketbolts.Space.unzipped(rcZip) { n -> rcName(n)?.let { File(slang, it) } })
            unzip(rcZip, slang, rcName)
        } finally {
            rcZip.delete()
        }
    }

    /**
     * Writes [choice] as presets. Files we wrote before are replaced or removed; a user's own preset
     * in the way is kept as `<name>.before-pocketbolts` first. [page]: the Filters page's own press, which takes its
     * retroarch.cfg keys back from the person's kept ones; inside a setup they stay kept.
     */
    suspend fun apply(choice: Map<String, ShaderOption>, tier: com.brumeh.pocketbolts.retroarch.Tier, page: Boolean = false) {
        retroArch.grantOwnStorage()
        val configDir = File(retroArch.configDir())
        withContext(Dispatchers.IO) {
            writeOwnPresets()
            installGlsl()
            for ((path, preset) in ShaderPlan.files(choice, tier)) {
                com.brumeh.pocketbolts.retroarch.writeOwnFile(File(configDir, path), preset?.let(ShaderPlan::referencePreset))
            }
        }
        // Slang presets need Vulkan (or glcore): the plain "gl" driver only loads GLSL and silently
        // falls back to no filter (seen on the Pocket S).
        val keys = mapOf(
            "video_driver" to "vulkan",
            "video_shader_dir" to ShaderPlan.ROOT,
            "video_shader_enable" to "true",
            "auto_shaders_enable" to "true",
        )
        retroArch.applyConfig(keys, taken = if (page) keys.keys else emptySet())
    }

    /**
     * The few GLSL presets and shaders cores on the "gl" driver need (ShaderPlan.GLSL_FILES), each
     * fetched once; a cut download never leaves a broken file in place.
     */
    private fun installGlsl() {
        for (f in ShaderPlan.GLSL_FILES) {
            val out = File(root, "shaders_glsl/$f")
            if (out.exists()) continue
            val part = File(out.path + ".part").apply { parentFile!!.mkdirs() }
            Apk.download(ShaderPlan.GLSL_BASE + f, part) {}
            if (!part.renameTo(out)) part.delete()
        }
    }

    /** The presets our per-system presets point at (the handheld looks). */
    fun writeOwnPresets() {
        for ((path, text) in ShaderPlan.ownPresets()) File(root, path).apply { parentFile!!.mkdirs() }.writeText(text)
        ShaderPlan.removeOldOwnFolder(root)
    }

    /** Extracts [zip] into [dest]; [rename] maps or drops (null) each entry name. */
    private fun unzip(zip: File, dest: File, rename: (String) -> String?) {
        val base = dest.canonicalPath + File.separator
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            generateSequence { z.nextEntry }.forEach { e ->
                val name = rename(e.name) ?: return@forEach
                val out = File(dest, name)
                // Zip slip: never write outside dest.
                if (!out.canonicalPath.startsWith(base)) return@forEach
                if (e.isDirectory) out.mkdirs() else {
                    out.parentFile!!.mkdirs()
                    out.outputStream().use { z.copyTo(it) }
                }
            }
        }
    }
}
