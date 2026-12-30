package com.brumeh.pocketbolts.retroarch

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * What Bolts last wrote into RetroArch's files: per file (retroarch.cfg, a core's override or options file, by its path
 * under the config folder) each key and its value, the keys the person chose to keep, and RetroArch's first install time
 * when it was written. Compared with what a file holds now, it tells a value the person changed from Bolts' own.
 */
@Serializable
data class WrittenRecord(
    val installTime: Long = 0,
    val files: Map<String, Map<String, String>> = emptyMap(),
    val kept: Map<String, Set<String>> = emptyMap(),
) {
    /**
     * Whether it still describes this RetroArch: written for the same install ([installTime]), and at least one of the
     * retroarch.cfg values it holds that differ from RetroArch's default is still in [cfg]. RetroArch installed again,
     * its data cleared or another config put back would otherwise make every setting look changed. Defaults are not
     * counted: a fresh retroarch.cfg holds some of Bolts' values by chance.
     */
    fun holds(installTime: Long, cfg: Map<String, String>): Boolean {
        if (this.installTime != installTime) return false
        val ours = files[CFG].orEmpty().filter { (k, v) -> RetroArchDefaults.ANDROID[k]?.let { it != v.trim() } == true }
        // None to go by (only Looks' keys written, say): it cannot tell, so it holds for this install.
        return ours.isEmpty() || ours.any { (k, v) -> cfg[k]?.trim() == v.trim() }
    }

    /** Without sign-in keys, which an older version could record from an import. */
    fun withoutSignIns() = copy(files = files.mapValues { it.value - com.brumeh.pocketbolts.backup.Backup.SIGN_IN_KEYS })

    companion object {
        const val CFG = "retroarch.cfg"
    }
}

/** RetroArch's own defaults on Android for keys Bolts writes into retroarch.cfg (config.def.h and configuration.c, 1.21.0). */
object RetroArchDefaults {
    val ANDROID = mapOf(
        "video_driver" to "gl",
        "run_ahead_frames" to "1",
        "run_ahead_secondary_instance" to "true",
        "rewind_enable" to "false",
        "audio_latency" to "128",
        "audio_rewind_mute" to "false",
        "input_overlay_enable" to "true",
        "sort_savefiles_by_content_enable" to "false",
        "sort_savestates_by_content_enable" to "false",
        "savestate_auto_index" to "false",
        "savestate_auto_load" to "false",
        "savestate_auto_save" to "false",
        "savestate_max_keep" to "0",
        "quit_on_close_content" to "0",
        "quit_press_twice" to "true",
        "quick_menu_show_shaders" to "true",
        "video_shader_enable" to "false",
        "video_shader_preset_save_reference_enable" to "true",
        "auto_shaders_enable" to "true",
        "enable_device_vibration" to "false",
    )
}

/** The [WrittenRecord] in [file] (the app's own storage). */
class WrittenRecords(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): WrittenRecord = runCatching { json.decodeFromString(WrittenRecord.serializer(), file.readText()) }.getOrDefault(WrittenRecord())

    /**
     * The record while it [WrittenRecord.holds] for this RetroArch; one that no longer does is dropped. [cfg] null (it could
     * not be read) says nothing either way: the record stays for this install.
     */
    fun current(installTime: Long, cfg: Map<String, String>?): WrittenRecord {
        val r = load()
        if (r.files.isEmpty() && r.kept.isEmpty()) return r
        if (cfg == null) return r.takeIf { it.installTime == installTime } ?: WrittenRecord()
        if (r.holds(installTime, cfg)) return r
        drop()
        return WrittenRecord()
    }

    /**
     * [values] written into [target]: added to what was recorded for it, or replacing it when the [whole] file was written.
     * A record from another install starts again. Sign-in keys are never recorded.
     */
    fun remember(target: String, values: Map<String, String>, installTime: Long, whole: Boolean = false) {
        val old = load().let { if (it.installTime == installTime) it.withoutSignIns() else WrittenRecord(installTime) }
        val written = values - com.brumeh.pocketbolts.backup.Backup.SIGN_IN_KEYS
        val next = old.copy(files = old.files + (target to (if (whole) written else old.files[target].orEmpty() + written)))
        file.parentFile?.mkdirs()
        writeSafely(file, json.encodeToString(WrittenRecord.serializer(), next).toByteArray(), theirs = false)
    }

    /**
     * [keys] of [target] are the person's from now on: Bolts leaves them as RetroArch has them. The marks belong to
     * [installTime]: a record of another install (or none yet) starts again with them, so the next write keeps them.
     */
    fun keep(target: String, keys: Set<String>, installTime: Long) = update { old ->
        val r = if (old.installTime == installTime) old else WrittenRecord(installTime)
        r.copy(kept = r.kept + (target to (r.kept[target].orEmpty() + keys)))
    }

    /** [keys] of [target] (null: all of its) are Bolts' again; [target] null clears every mark. */
    fun unkeep(target: String? = null, keys: Set<String>? = null) = update { r ->
        r.copy(kept = when {
            target == null -> emptyMap()
            keys == null -> r.kept - target
            else -> (r.kept + (target to (r.kept[target].orEmpty() - keys))).filterValues { it.isNotEmpty() }
        })
    }

    /** The values and marks of every file [back] names as [old] holds them, the others' as they are now. Nothing when [old] is of another install. */
    fun putBack(old: WrittenRecord, installTime: Long, back: (String) -> Boolean) {
        if (old.installTime != installTime) return
        update { now ->
            val r = if (now.installTime == installTime) now else WrittenRecord(installTime)
            r.copy(files = r.files.filterKeys { !back(it) } + old.files.filterKeys(back), kept = r.kept.filterKeys { !back(it) } + old.kept.filterKeys(back))
        }
    }

    private fun update(change: (WrittenRecord) -> WrittenRecord) {
        val next = change(load())
        file.parentFile?.mkdirs()
        writeSafely(file, json.encodeToString(WrittenRecord.serializer(), next).toByteArray(), theirs = false)
    }

    /** Forgets every value and kept mark: RetroArch's old config put back. */
    fun drop() {
        file.delete()
    }

}
