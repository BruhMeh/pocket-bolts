package com.brumeh.pocketbolts.retroarch

/** How the settings [KeepCheck] lists are shown: one line per setting and values, its cores together. */
object KeepLines {
    /** A setting with the same values in [cores] (empty: retroarch.cfg, all games); [count] settings in all. */
    data class Line(val key: String, val cores: List<String>, val now: String, val new: String, val count: Int)

    /** Looks' settings, shown last. */
    val LOOKS = setOf("menu_driver", SettingNames.LOOKS_SHAPE, SettingNames.LOOKS_COLOURS, SettingNames.LOOKS_CROP, SettingNames.LOOKS_GB)

    /** One line per key and values, in order: retroarch.cfg, then the core files, their options, and Looks' settings. */
    fun group(changes: List<KeepCheck.Changed>): List<Line> {
        fun rank(c: KeepCheck.Changed) = when {
            c.key in LOOKS -> 3
            c.file == WrittenRecord.CFG -> 0
            c.file.endsWith(".opt") -> 2
            else -> 1
        }
        return changes.groupBy { Triple(it.key, it.now, it.new) to rank(it) }.entries
            .sortedBy { it.key.second }
            .map { (k, cs) ->
                // The Game Boy palette is one choice, whichever core has it.
                val cores = cs.filter { it.file != WrittenRecord.CFG && it.key != SettingNames.LOOKS_GB }.map { it.file.substringBefore('/') }.distinct()
                Line(k.first.first, cores, k.first.second, k.first.third, cs.size)
            }
    }

    /** At most four lines; more: the first three, and how many settings the rest hold (null when all show). */
    fun shown(lines: List<Line>): Pair<List<Line>, Int?> =
        if (lines.size <= 4) lines to null else lines.take(3) to lines.drop(3).sumOf { it.count }
}
