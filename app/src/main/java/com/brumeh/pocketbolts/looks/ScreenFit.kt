package com.brumeh.pocketbolts.looks

import com.brumeh.pocketbolts.retroarch.Catalog
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

/**
 * How each system fills this panel. Fit is a rule on the panel's real size, not a table per device:
 * whole-pixel scale ×k where it fills at least [THRESHOLD] of the full height, else full height in
 * the console's shape. RetroArch only; the standalones keep their own aspect settings.
 */
object ScreenFit {
    /** A system's frame: lines drawn and the shape the core reports. */
    data class Frame(val height: Int, val aspect: Double)

    /** The game's rectangle as a share of the panel's width and height, centred. */
    data class Placement(val width: Double, val height: Double)

    const val THRESHOLD = 0.85

    private const val TV = 4.0 / 3

    /** 2D systems with a fixed frame. NES is 240 lines, 224 with the overscan cropped. */
    val frames: Map<String, Frame> = mapOf(
        "nes" to Frame(240, TV),
        "snes" to Frame(224, TV),
        "megadrive" to Frame(224, TV),
        "segacd" to Frame(224, TV),
        "sega32x" to Frame(224, TV),
        "pcengine" to Frame(224, TV),
        "mastersystem" to Frame(192, TV),
        "gb" to Frame(144, 10.0 / 9),
        "gbc" to Frame(144, 10.0 / 9),
        "gamegear" to Frame(144, 10.0 / 9),
        "gba" to Frame(160, 1.5),
        "atarilynx" to Frame(102, 160.0 / 102),
        "ngp" to Frame(152, 160.0 / 152),
        "wonderswan" to Frame(144, 224.0 / 144),
        "virtualboy" to Frame(224, 384.0 / 224),
    )

    /**
     * Always full height: PlayStation games switch resolution (×k would jump between scenes), and
     * these cores render above 1×, where a whole-pixel factor means nothing.
     */
    val alwaysFull = setOf("psx", "n64", "psp", "dreamcast", "nds")

    /** [system]'s frame in core [lib] (null: the system's own): what the core really draws where that is known. */
    fun frame(system: String, crop: Boolean, lib: String? = null): Frame? =
        lib?.let { drawn(system, it, crop) } ?: if (system == "nes" && crop) Frame(224, TV) else frames[system]

    /**
     * The lines and shape a core really draws (read in each core's source), where they differ from [frames]:
     * NES and Master System pixels are 8:7 wide, Mega Drive's 320 columns 32:35; the crop off shows the
     * overscan (Genesis Plus GX `full`: 14 more columns a side). Cores not listed keep [frames]; so does
     * PicoDrive's Mega Drive, 320 or 256 wide by game.
     */
    private fun drawn(system: String, lib: String, crop: Boolean): Frame? {
        fun par(width: Int, lines: Int, par: Double) = Frame(lines, width * par / lines)
        val nes = 8.0 / 7
        val h40 = 32.0 / 35
        return when (lib) {
            "mesen", "fceumm", "nestopia" -> par(256, if (crop) 224 else 240, nes)
            "snes9x" -> if (crop) null else Frame(239, TV)
            // bsnes: 8:7 pixels; its overscan option shows 240 lines (crop off) or hides them to 224.
            "bsnes" -> par(256, if (crop) 224 else 240, nes)
            "genesis_plus_gx" -> when (system) {
                "megadrive", "segacd" -> if (crop) par(320, 224, h40) else par(348, 240, h40)
                "mastersystem" -> if (crop) par(256, 192, nes) else par(284, 240, nes)
                "gamegear" -> if (crop) Frame(144, TV) else par(284, 240, nes)
                else -> null
            }
            "picodrive" -> if (system == "sega32x") Frame(224, 320.0 / 224) else null
            // A fixed 240-line window: aspect 1.2 × 243 / lines.
            "mednafen_pce_fast" -> Frame(240, 1.2 * 243 / 240)
            "mednafen_pce" -> par(256, 240, nes)
            else -> null
        }
    }

    /** The largest whole factor that fits [w]×[h], or 0. */
    private fun factor(f: Frame, w: Int, h: Int): Int = min(h / f.height, floor(w / (f.height * f.aspect)).toInt())

    /** The height of the full-height picture: the panel's, or less where the panel is narrower than the shape. */
    private fun fullHeight(f: Frame, w: Int, h: Int): Double = min(h.toDouble(), w / f.aspect)

    /** Fit's whole-pixel factor for [system] in core [lib] on a [w]×[h] panel, or null for full height. */
    fun integer(system: String, w: Int, h: Int, crop: Boolean, lib: String? = null): Int? {
        if (system in alwaysFull) return null
        val f = frame(system, crop, lib) ?: return null
        val k = factor(f, w, h)
        return k.takeIf { it >= 1 && it * f.height >= THRESHOLD * fullHeight(f, w, h) }
    }

    /** Where [system]'s picture sits under [aspect]; null for a system without a fixed frame. */
    fun placement(system: String, aspect: Aspect, w: Int, h: Int, crop: Boolean, lib: String? = null): Placement? {
        if (aspect == Aspect.STRETCHED) return Placement(1.0, 1.0)
        val f = frame(system, crop, lib) ?: return null
        val k = when (aspect) {
            Aspect.FIT -> integer(system, w, h, crop, lib)
            else -> factor(f, w, h).takeIf { it >= 1 && system !in alwaysFull }
        }
        val drawn = k?.let { (it * f.height).toDouble() } ?: fullHeight(f, w, h)
        return Placement(drawn * f.aspect / w, drawn / h)
    }

    /** The panel is within 5 % of 4:3, where Stretched draws most systems as Fit does. */
    fun nearTv(w: Int, h: Int) = abs(w.toDouble() / h / TV - 1) <= 0.05

    /** Sharp pixels leaves some 2D system under 90 % of its full height on this panel. */
    fun sharpLeavesBorders(w: Int, h: Int, crop: Boolean) = frames.keys.any { s ->
        val p = placement(s, Aspect.SHARP, w, h, crop) ?: return@any false
        val f = frame(s, crop)!!
        p.height * h < 0.9 * fullHeight(f, w, h)
    }

    /**
     * Per-system override files (`<core>/<system>.cfg`, RetroArch's content-folder overrides, read
     * for games in ROMs/<system>) for every core that runs the system: Fit turns whole pixels on
     * where the rule gives ×k for what that core draws, Sharp pixels turns them off where full height stays.
     */
    fun files(aspect: Aspect, w: Int, h: Int, crop: Boolean): Map<String, String> =
        Catalog.systems.flatMap { s ->
            coreList(s.id).mapNotNull { c ->
                screen(s.id, aspect, w, h, crop, c.lib)?.let { on -> "${c.configDir}/${s.id}.cfg" to "${RetroArch.OWN_MARK}\n${RetroArchCfg.format(KEY, "$on")}\n" }
            }
        }.toMap()

    const val KEY = "video_scale_integer"

    /** [system]'s whole-pixel setting under [aspect]: true or false where it differs from the global one, else null. */
    private fun screen(system: String, aspect: Aspect, w: Int, h: Int, crop: Boolean, lib: String? = null): Boolean? = when (aspect) {
        Aspect.FIT -> true.takeIf { integer(system, w, h, crop, lib) != null }
        Aspect.SHARP -> false.takeIf { system in alwaysFull }
        Aspect.STRETCHED -> null
    }

    /**
     * The same setting at core level (`<core>/<core>.cfg`, read for games in any folder) for each core
     * that runs one system only, so games outside ROMs/<system> get it too; null takes the line out.
     * A core shared by several systems (Genesis Plus GX, Gambatte, mGBA…) keeps the per-folder files
     * only. That file also holds the profile's per-core tuning: only this line is merged in ([withScreen]).
     */
    fun coreLevel(aspect: Aspect, w: Int, h: Int, crop: Boolean): Map<String, Boolean?> =
        singleSystemCores.entries.associate { (dir, system) ->
            "$dir/$dir.cfg" to screen(system, aspect, w, h, crop, coreList(system).first { it.configDir == dir }.lib)
        }

    /** Core folder → its only system, for cores no other system uses on any tier. */
    val singleSystemCores: Map<String, String> = Catalog.systems.flatMap { s -> cores(s.id).map { it to s.id } }
        .groupBy({ it.first }, { it.second }).filterValues { it.distinct().size == 1 }.mapValues { it.value.first() }

    /** [old] (our core override, null when there is none of ours) with the screen line set to [on] or taken out; null when nothing is left. */
    fun withScreen(old: String?, on: Boolean?): String? {
        val base = old ?: "${RetroArch.OWN_MARK}\n"
        val out = if (on == null) RetroArchCfg.without(base, setOf(KEY)) else RetroArchCfg.merge(base, mapOf(KEY to "$on"))
        return out?.takeIf { RetroArchCfg.parse(it).isNotEmpty() }
    }

    /**
     * Sets the screen line of each core file in [lines] under [dir] (null: taken out). In our file it is set or taken out; a
     * person's own file is written into (their keys stay, our line goes on top, a copy of theirs is kept the first time),
     * only when there is a line to write. A screen line already theirs, or one they [kept], is written only by the Looks
     * page's own press ([page]); inside a setup it stays. Only that key is recorded, and nothing in a file of ours without a record: [recorded] reads a file's record and
     * [remember] (target, values, whole) changes it. Returns the files where the line was written.
     */
    fun writeCoreLevel(
        dir: java.io.File, lines: Map<String, Boolean?>, kept: Map<String, Set<String>>, page: Boolean,
        recorded: (String) -> Map<String, String>?, remember: (String, Map<String, String>, Boolean) -> Unit,
    ): Set<String> {
        val written = mutableSetOf<String>()
        for ((path, on) in lines) {
            val f = java.io.File(dir, path)
            val now = f.takeIf { it.isFile }?.readText()
            val ours = now != null && com.brumeh.pocketbolts.retroarch.Marks.ours(now)
            if (!ours && on == null) continue
            if (KEY in kept[path].orEmpty() && !page) continue
            val text = if (now != null && !ours) {
                if (KEY in RetroArchCfg.parse(now) && !page) continue
                RetroArch.OWN_MARK + "\n" + RetroArchCfg.merge(now, mapOf(KEY to "$on"))
            } else withScreen(now, on)
            com.brumeh.pocketbolts.retroarch.writeOwnFile(f, text)
            // An older setup's file has no record: this line alone would make the tuning beside it look like the person's.
            if (on != null) { if (!ours || recorded(path) != null) remember(path, mapOf(KEY to "$on"), false); written += path }
            else recorded(path)?.let { remember(path, it - KEY, true) }
        }
        return written
    }

    /** The profile's new core override [text], keeping the screen line [old] (our previous file) had. */
    fun keepScreen(old: String?, text: String): String =
        old?.let { RetroArchCfg.parse(it)[KEY] }?.let { RetroArchCfg.merge(text, mapOf(KEY to it)) } ?: text

    /**
     * Every path [files] can write, to take the old ones away before writing new ones. Not ScummVM's: shared storage does not
     * tell scummvm.cfg from the core's own ScummVM.cfg, and [files] writes none for it.
     */
    fun allPaths(): Set<String> =
        Catalog.systems.flatMap { s -> cores(s.id).filterNot { it.equals(s.id, ignoreCase = true) }.map { "$it/${s.id}.cfg" } }.toSet()

    private fun cores(system: String): List<String> = coreList(system).map { it.configDir }.distinct()

    private fun coreList(system: String): List<com.brumeh.pocketbolts.retroarch.Core> =
        Catalog.systems.first { it.id == system }.let { s -> com.brumeh.pocketbolts.retroarch.Tier.entries.flatMap(s::cores) }.distinctBy { it.lib }

    /**
     * Each core's options for the overscan TVs hid, from its option list: on crops it, off shows it.
     * Mesen shows it by default; FCEUmm, Nestopia, Snes9x, Beetle PSX and SwanStation crop by default.
     */
    val crop: Map<String, Pair<Map<String, String>, Map<String, String>>> = mapOf(
        "mesen" to (mapOf("mesen_overscan_up" to "8px", "mesen_overscan_down" to "8px") to mapOf("mesen_overscan_up" to "None", "mesen_overscan_down" to "None")),
        "fceumm" to (mapOf("fceumm_overscan_v_top" to "8", "fceumm_overscan_v_bottom" to "8") to mapOf("fceumm_overscan_v_top" to "0", "fceumm_overscan_v_bottom" to "0")),
        "nestopia" to (mapOf("nestopia_overscan_v_top" to "8", "nestopia_overscan_v_bottom" to "8") to mapOf("nestopia_overscan_v_top" to "0", "nestopia_overscan_v_bottom" to "0")),
        "snes9x" to (mapOf("snes9x_overscan" to "enabled") to mapOf("snes9x_overscan" to "disabled")),
        "bsnes" to (mapOf("bsnes_ppu_overscan_v" to "8") to mapOf("bsnes_ppu_overscan_v" to "0")),
        "genesis_plus_gx" to (mapOf("genesis_plus_gx_overscan" to "disabled") to mapOf("genesis_plus_gx_overscan" to "full")),
        "pcsx_rearmed" to (mapOf("pcsx_rearmed_show_overscan" to "disabled") to mapOf("pcsx_rearmed_show_overscan" to "auto")),
        "mednafen_psx_hw" to (mapOf("beetle_psx_hw_crop_overscan" to "smart") to mapOf("beetle_psx_hw_crop_overscan" to "disabled")),
        "mednafen_psx" to (mapOf("beetle_psx_crop_overscan" to "smart") to mapOf("beetle_psx_crop_overscan" to "disabled")),
        "swanstation" to (mapOf("swanstation_Display_CropMode" to "Borders") to mapOf("swanstation_Display_CropMode" to "None")),
    )

    /**
     * [opt] (a core's options file) without the overscan lines Looks writes for [lib]; null when
     * nothing else is left, so the file can go. The core then uses its own default again.
     */
    fun withoutCrop(opt: String, lib: String): String? =
        com.brumeh.pocketbolts.retroarch.RetroArchCfg.without(opt, crop[lib]?.let { it.first.keys + it.second.keys }.orEmpty())

    fun cropOptions(lib: String, on: Boolean): Map<String, String> = crop[lib]?.let { if (on) it.first else it.second }.orEmpty()

    /** This device's panel in landscape, as RetroArch draws on it (the whole display, immersive). */
    fun panel(context: android.content.Context): Pair<Int, Int> {
        val b = context.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
        return maxOf(b.width(), b.height()) to minOf(b.width(), b.height())
    }
}
