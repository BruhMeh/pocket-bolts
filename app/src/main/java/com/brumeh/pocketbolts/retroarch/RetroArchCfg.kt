package com.brumeh.pocketbolts.retroarch

/**
 * RetroArch's config format (retroarch.cfg, core .opt files): one `key = "value"` per line.
 * Only the keys we manage are touched; every other line, comment and order stays as it was, so a
 * user's own setup survives.
 */
object RetroArchCfg {
    private val line = Regex("""^\s*([A-Za-z0-9_]+)\s*=\s*"?(.*?)"?\s*$""")

    fun parse(text: String): Map<String, String> =
        text.lineSequence().mapNotNull { l -> line.matchEntire(l)?.let { it.groupValues[1] to it.groupValues[2] } }.toMap()

    /** [text] without the lines of [keys]; null when nothing else is left (the file can go). */
    fun without(text: String, keys: Set<String>): String? {
        if (keys.isEmpty()) return text
        val kept = text.lines().filterNot { it.substringBefore('=').trim() in keys }
        return kept.joinToString("\n").takeIf { kept.any(String::isNotBlank) }
    }

    /** [text] with each key of [values] replaced in place, or appended when missing. */
    fun merge(text: String, values: Map<String, String>): String {
        val pending = values.toMutableMap()
        val out = text.lines().dropLastWhile { it.isEmpty() }.map { l ->
            val key = line.matchEntire(l)?.groupValues?.get(1)
            if (key != null && key in pending) format(key, pending.remove(key)!!) else l
        }
        return (out + values.keys.filter { it in pending }.map { format(it, pending.getValue(it)) })
            .joinToString("\n", postfix = "\n")
    }

    fun format(key: String, value: String) = "$key = \"$value\""
}
