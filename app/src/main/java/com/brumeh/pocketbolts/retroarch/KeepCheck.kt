package com.brumeh.pocketbolts.retroarch

/**
 * Before Bolts writes settings again: which of the values RetroArch has now it would replace although someone chose them.
 * Per key, three values: what is in effect now, what Bolts wrote there last (its [WrittenRecord], or rebuilt from the last
 * setup for setups made before the record), and what it is about to write.
 */
object KeepCheck {
    /** One setting that would change: in [file] ([WrittenRecord.CFG] or a core's file), [now] → [new]. */
    data class Changed(val file: String, val key: String, val now: String, val new: String)

    /**
     * Whether [key]'s value [now] (null: nothing in effect to lose) would be lost by writing [new]. With a [last] value
     * (recorded, or [rebuilt]): when it differs from both. With none (a first setup, a dropped record, a key Bolts never
     * wrote): when it differs from both [new] and RetroArch's [default], a default being nobody's choice. The [measured]
     * refresh rate can differ untouched: without a real record it is never listed.
     */
    fun listed(now: String?, new: String, last: String?, rebuilt: Boolean, default: String?, measured: Boolean): Boolean {
        val n = now?.trim() ?: return false
        if (n == new.trim()) return false
        if (measured && (last == null || rebuilt)) return false
        if (last != null) return n != last.trim()
        return default != null && n != default.trim()
    }

    /**
     * The settings [writes] (file → keys about to be written) would change, in order: retroarch.cfg first, then the
     * core files. [now] reads a file's keys (null: no file, so nothing to lose in it); a key missing from a core's .cfg
     * that is there is retroarch.cfg's value. [record] (held for this RetroArch) or else, key by key, [rebuilt] gives the last values; [kept] keys are the person's and
     * are not written at all; only [named] keys are ever listed (the rest is written as today).
     */
    fun changes(
        writes: Map<String, Map<String, String>>,
        now: (String) -> Map<String, String>?,
        record: WrittenRecord?,
        rebuilt: Map<String, Map<String, String>>?,
        named: Set<String>,
        defaults: Map<String, String> = RetroArchDefaults.ANDROID,
    ): List<Changed> {
        val cfg = now(WrittenRecord.CFG).orEmpty()
        val kept = record?.kept.orEmpty()
        return writes.entries.sortedBy { if (it.key == WrittenRecord.CFG) 0 else 1 }.flatMap { (file, keys) ->
            val there = now(file)
            keys.mapNotNull { (key, new) ->
                if (key !in named || key in kept[file].orEmpty()) return@mapNotNull null
                // A core file that is not there holds no per-core choice: nothing of the person's to lose there.
                val value = there?.get(key) ?: if (there != null && file.endsWith(".cfg") && file != WrittenRecord.CFG) cfg[key] else null
                val recorded = record?.files?.get(file)?.get(key)
                val last = recorded ?: rebuilt?.get(file)?.get(key)
                val isDefault = if (file == WrittenRecord.CFG || file.endsWith(".cfg")) defaults[key] else null
                if (listed(value, new, last, rebuilt = recorded == null, default = isDefault, measured = key == RefreshRate.KEY)) Changed(file, key, value!!.trim(), new) else null
            }
        }
    }

    /**
     * Whether [record] holds a whole setup: the core options, which every setup writes last. Without them (none, or one begun by
     * a sign-in, Controls or Looks) the last setup is [rebuilt]; with them a key it lacks was left alone on purpose.
     */
    fun hasSetup(record: WrittenRecord?): Boolean = record != null && CoreTuning.optionFiles.any { (file, options) ->
        options.keys.any { it in record.files[file].orEmpty() || it in record.kept[file].orEmpty() }
    }

    /**
     * What the last setup wrote, rebuilt for a setup made before the record: the profile at its power and Looks'
     * [looks] keys into retroarch.cfg, the core options, and each core's tuning file for the systems of [picks] (the saved
     * picks signature, "POWER|system:emulator,enabled,lib|…"). Null when the signature can't be read, or when none of its
     * retroarch.cfg values that differ from RetroArch's default is still in [cfg] (RetroArch installed again or cleared; [cfg] comes without
     * the keys a record already holds, which say nothing about that setup).
     */
    fun rebuilt(picks: String?, looks: Map<String, String>, cfg: Map<String, String>, defaults: Map<String, String> = RetroArchDefaults.ANDROID): Map<String, Map<String, String>>? {
        val parts = picks?.split('|') ?: return null
        val tier = Tier.entries.firstOrNull { it.name == parts.first() } ?: return null
        val cores = parts.drop(1).mapNotNull { p ->
            val system = Catalog.systems.firstOrNull { it.id == p.substringBefore(':') } ?: return@mapNotNull null
            val fields = p.substringAfter(':').split(',')
            if (fields.getOrNull(1) != "true") return@mapNotNull null
            val lib = fields.getOrNull(2)
            listOfNotNull(Tier.entries.flatMap(system::cores).firstOrNull { it.lib == lib }) + system.cores(tier)
        }.flatten().distinctBy { it.lib }
        val profile = BaseProfile.forTier(tier) + looks
        val ours = profile.filter { (k, v) -> defaults[k]?.let { it != v } == true }
        if (ours.none { (k, v) -> cfg[k]?.trim() == v }) return null
        return mapOf(WrittenRecord.CFG to profile) +
            CoreTuning.files(cores, tier).mapValues { (_, text) -> RetroArchCfg.parse(text) } + CoreTuning.optionFiles
    }
}
