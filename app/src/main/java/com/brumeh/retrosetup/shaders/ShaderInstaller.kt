package com.brumeh.retrosetup.shaders

import android.content.Context
import com.brumeh.retrosetup.retroarch.RetroArch
import com.brumeh.retrosetup.shell.Apk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Puts the shader packs on shared storage and writes per-system presets into RetroArch's config
 * folder. Needs all-files access (RetroArch.grantOwnStorage).
 */
class ShaderInstaller(private val context: Context, private val retroArch: RetroArch) {
    private val root = File(ShaderPlan.ROOT)
    private val slang = File(root, "shaders_slang")

    /** The official pack ships pixel_transparency; RetroArch 1.22.2's bundled copy does not. */
    fun packsInstalled() = File(slang, "handheld/shaders/pixel_transparency").isDirectory &&
        File(slang, "retro crisis").isDirectory

    /** Downloads the official slang pack and Retro Crisis, both from their own sources. */
    suspend fun installPacks(onProgress: (String, Float?) -> Unit) = withContext(Dispatchers.IO) {
        retroArch.grantOwnStorage()
        val cache = File(context.externalCacheDir, "shaders").apply { mkdirs() }
        val slangZip = File(cache, "shaders_slang.zip")
        Apk.download(ShaderPlan.SLANG_ZIP, slangZip) { onProgress("Downloading shaders", it) }
        onProgress("Unpacking shaders", null)
        unzip(slangZip, slang) { it }
        slangZip.delete()

        val rcUrl = json.decodeFromString(Release.serializer(), Apk.get(ShaderPlan.RC_RELEASE_API)).assets
            .first { it.name.endsWith(".zip") }.browser_download_url
        val rcZip = File(cache, "retro-crisis.zip")
        Apk.download(rcUrl, rcZip) { onProgress("Downloading Retro Crisis", it) }
        // The zip holds "retro crisis/<resolution>/…" plus macOS leftovers.
        unzip(rcZip, slang) { name -> name.takeUnless { "__MACOSX" in it || it.endsWith(".DS_Store") } }
        rcZip.delete()
    }

    /**
     * Writes [choice] as presets. Files we wrote before are replaced or removed; a user's own preset
     * in the way is kept as `<name>.before-retrosetup` first.
     */
    suspend fun apply(choice: Map<String, ShaderOption>, tier: com.brumeh.retrosetup.retroarch.Tier) {
        retroArch.grantOwnStorage()
        val configDir = File(retroArch.configDir())
        withContext(Dispatchers.IO) {
            writeOwnPresets()
            for ((path, preset) in ShaderPlan.files(choice, tier)) {
                val file = File(configDir, path)
                val ours = file.exists() && ShaderPlan.MARK in file.readText()
                if (file.exists() && !ours) {
                    val keep = File(file.path + ".before-retrosetup")
                    if (!keep.exists()) file.renameTo(keep)
                }
                if (preset == null) {
                    if (ours) file.delete()
                } else {
                    file.parentFile!!.mkdirs()
                    file.writeText(ShaderPlan.referencePreset(preset))
                }
            }
        }
        // Slang presets need Vulkan (or glcore): the plain "gl" driver only loads GLSL and silently
        // falls back to no filter (seen on the Pocket S).
        retroArch.applyConfig(
            mapOf(
                "video_driver" to "vulkan",
                "video_shader_dir" to ShaderPlan.ROOT,
                "video_shader_enable" to "true",
                "auto_shaders_enable" to "true",
            ),
        )
    }

    /** The presets our per-system presets point at (the Game Boy look). */
    fun writeOwnPresets() = File(root, ShaderPlan.GB_PRESET).apply { parentFile!!.mkdirs() }.writeText(ShaderPlan.gbPreset())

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

    private companion object {
        val json = Json { ignoreUnknownKeys = true }

        @Serializable
        data class Release(val assets: List<Asset> = emptyList())

        @Serializable
        data class Asset(val name: String, val browser_download_url: String)
    }
}
