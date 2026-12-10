package com.brumeh.pocketbolts.shaders

/**
 * The files a slang preset needs, to copy just those (not the 85 MB pack) to another app that
 * reads RetroArch's slang format. Paths are relative to a shaders root (RetroArch/shaders) and are
 * resolved the way RetroArch does: relative to the file that names them.
 */
object SlangFiles {
    private val directive = Regex("""^\s*#(?:reference|include)\s+"([^"]+)"""", RegexOption.MULTILINE)
    private val assignment = Regex("""^\s*[\w.]+\s*=\s*"?([^"\r\n]+?)"?\s*$""")
    private val TEXT = setOf("slangp", "slang", "inc", "h", "glsl")
    private val FILES = TEXT + setOf("png", "jpg", "jpeg", "bmp", "tga")

    /** [start] and everything it references, transitively; [read] gives a text file's content, null when missing. */
    fun needed(start: String, read: (String) -> String?): Set<String> {
        val out = linkedSetOf<String>()
        val queue = ArrayDeque(listOf(normalize(start)))
        while (queue.isNotEmpty()) {
            val file = queue.removeFirst()
            if (!out.add(file)) continue
            val ext = file.substringAfterLast('.', "").lowercase()
            if (ext !in TEXT) continue
            val text = read(file) ?: continue
            val dir = file.substringBeforeLast('/', "")
            for (ref in refs(text, ext)) if (!ref.startsWith("/")) queue += normalize(if (dir.isEmpty()) ref else "$dir/$ref")
        }
        return out
    }

    /**
     * Files [presets] need, walked as [needed] does, that are not there ([read] gives null): an older
     * pack lacks passes newer presets name (pixel transparency's pt-0-shadow-cache, for one).
     */
    fun missing(presets: Collection<String>, read: (String) -> String?, exists: (String) -> Boolean): Set<String> =
        presets.flatMap { needed(it, read) }.filterNot(exists).toSet()

    /** What one file names: #reference and #include in any of them; in a preset, also its shaderN and texture paths. */
    fun refs(text: String, ext: String): List<String> = buildList {
        directive.findAll(text).forEach { add(it.groupValues[1]) }
        if (ext == "slangp") for (line in text.lines()) {
            val value = assignment.find(line)?.groupValues?.get(1)?.trim() ?: continue
            // Only values that are files: "true", "source", "1.0" and pass aliases have no file extension.
            if (value.substringAfterLast('.', "").lowercase() in FILES) add(value)
        }
    }

    /** `a/b/../c/./d` → `a/c/d`. */
    fun normalize(path: String): String {
        val parts = ArrayDeque<String>()
        for (p in path.replace('\\', '/').split('/')) when (p) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeLast()
            else -> parts.addLast(p)
        }
        return parts.joinToString("/")
    }
}
