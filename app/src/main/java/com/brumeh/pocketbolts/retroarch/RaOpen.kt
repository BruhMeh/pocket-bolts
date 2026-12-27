package com.brumeh.pocketbolts.retroarch

/**
 * Whether RetroArch is open, from `dumpsys activity activities`: an activity of its package still in the activity
 * history with a live process. A process alone is not open (its documents provider runs after any file picker), nor a
 * task left in recents whose process is gone (its record shows `app=null`), nor an activity that is finishing.
 */
object RaOpen {
    // Android 11 prints "Hist #0:", Android 13 "Hist  #0:".
    private val record = Regex("""Hist\s+#\d+:\s+ActivityRecord\{\S+ u\d+ ([\w.]+)/""")

    fun live(dump: String, pkg: String): Boolean {
        var ours = false
        var app = false
        var gone = false
        fun found() = ours && app && !gone
        for (line in dump.lineSequence()) {
            val t = line.trim()
            val head = record.find(t)
            if (head != null || t.startsWith("* Task{") || t.startsWith("* TaskRecord{") || t.startsWith("Task{")) {
                if (found()) return true
                ours = head?.groupValues?.get(1) == pkg
                app = false
                gone = false
                continue
            }
            if (!ours) continue
            if (t.startsWith("app=ProcessRecord{")) app = true
            if (t.startsWith("app=null")) app = false
            if ("finishing=true" in t || "state=DESTROYED" in t || "state=FINISHING" in t) gone = true
        }
        return found()
    }
}
