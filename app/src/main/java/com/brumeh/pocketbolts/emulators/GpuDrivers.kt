package com.brumeh.pocketbolts.emulators

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One step of a menu path inside an emulator: its own text for [key] where Bolts reads its texts, else [en]. */
@Serializable
data class PathStep(val key: String? = null, val en: String)

/**
 * An emulator with its own driver download. [ownPick]: its list already offers the driver for the
 * chip (ARMSX); [guided]: Bolts' guided setup installs it; [thenPick]: the download does not select it;
 * [api]: the setting that must be on Vulkan for the path's driver section to show.
 */
@Serializable
data class DriverEmulator(
    val path: List<PathStep>,
    val armsxTexts: Boolean = false,
    val ownPick: Boolean = false,
    val guided: Boolean = false,
    val thenPick: Boolean = false,
    val api: PathStep? = null,
) {
    /** The driver section on the way to the download, the path's last step. */
    val section get() = path[path.size - 2]
}

/**
 * A GPU Bolts has picks for, matched by chip names ([soc], as [com.brumeh.pocketbolts.device.DeviceTier]
 * matches them) before the GL renderer ([renderer]): the G3x Gen 2's renderer says Adreno 740, a
 * name a real Adreno 740 also gives. [picks]: per emulator, the driver as its list names it; null
 * keeps the system driver.
 */
@Serializable
data class GpuEntry(
    val key: String,
    val name: String,
    val chip: String,
    /** The driver family for the Emulators tile: "Turnip", "malisx2". */
    val family: String,
    val soc: List<String> = emptyList(),
    val renderer: List<String> = emptyList(),
    val picks: Map<String, String?> = emptyMap(),
) {
    /** Whether any of the [installed] emulators has a driver to fetch; if not, the system driver is the answer. */
    fun hasPick(installed: Collection<String>): Boolean = installed.any { picks[it] != null }
}

/** The picks table, assets/gpu_drivers.json: it ships with app updates, so a better pick is one line. */
@Serializable
data class GpuDrivers(
    val emulators: Map<String, DriverEmulator> = emptyMap(),
    /** Emulators that take a custom driver but have no download of their own. */
    val noDownload: List<String> = emptyList(),
    val gpus: List<GpuEntry> = emptyList(),
) {
    /** The entry for a chip known by [socNames] (SOC_MODEL, board, hardware) and GL [renderer]; null when Bolts has none. */
    fun match(socNames: List<String>, renderer: String?): GpuEntry? {
        val names = socNames.map { it.lowercase() }
        return gpus.firstOrNull { g -> g.soc.any { s -> names.any { n -> n == s || (s.length > 3 && n.contains(s)) } } }
            ?: renderer?.let { r -> gpus.firstOrNull { g -> g.renderer.any { r.contains(it, ignoreCase = true) } } }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): GpuDrivers = json.decodeFromString(serializer(), text)

        fun load(context: Context): GpuDrivers =
            runCatching { parse(context.assets.open("gpu_drivers.json").bufferedReader().use { it.readText() }) }.getOrDefault(GpuDrivers())

        /**
         * The custom driver Eden uses, from its config.ini: the file name of `driver_path` without
         * its extension, or "" for the system driver. Null when the key is not there.
         */
        fun edenDriver(config: String): String? = config.lines()
            .firstOrNull { it.substringBefore('=').trim() == "driver_path" }
            ?.substringAfter('=')?.trim()?.trim('"')
            ?.substringAfterLast('/')?.substringBeforeLast('.')
    }
}

/** What Android says about this GPU. */
object Gpu {
    /** Chip names as DeviceTier reads them. */
    fun socNames(): List<String> = listOfNotNull(
        if (android.os.Build.VERSION.SDK_INT >= 31) android.os.Build.SOC_MODEL else null,
        android.os.Build.BOARD, android.os.Build.HARDWARE, android.os.Build.DEVICE,
    )

    /** The GL renderer string ("Adreno (TM) 650", "Mali-G57 MC2"), from a 1x1 offscreen context; null if none. */
    val renderer: String? by lazy { runCatching { readRenderer() }.getOrNull() }

    private fun readRenderer(): String? {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        if (!EGL14.eglInitialize(display, version, 0, version, 1)) return null
        // No eglTerminate: the display is shared with the app's own rendering.
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE,
        )
        if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) return null
        val context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        val surface = EGL14.eglCreatePbufferSurface(display, configs[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        return try {
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) null else GLES20.glGetString(GLES20.GL_RENDERER)
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
            EGL14.eglDestroyContext(display, context)
        }
    }
}
