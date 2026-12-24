package com.brumeh.pocketbolts.retroarch

import com.brumeh.pocketbolts.controls.sameDevice
import java.io.File

/**
 * The controller profiles in RetroArch's shared autoconfig folder, which a person's own profiles saved from RetroArch's
 * menu share with ours. Nothing there is deleted unasked: a person's file stays as it is, or goes aside when it is for
 * the same pad as one of ours, so ours is the profile that fits that pad.
 */
object PadProfiles {
    /**
     * Writes [ours] (file name to text) into [dir] and adds each [official] profile whose name is missing there and that is
     * not for a pad one of ours or a person's own profile already fits. An official profile already there stays as it is, even when the download has a newer one:
     * it may be the person's own edit. Our older profile for the same pad (under another name too) gives way; a person's
     * profile for that pad goes aside ([setAside], `.before-pocketbolts`, which RetroArch does not load). Every write goes
     * through a temp file ([writeSafely]). Throws [CantKeep] when a person's file could not be kept; nothing is written over it.
     */
    fun install(dir: File, official: Map<String, String>, ours: Map<String, String>) {
        dir.mkdirs()
        val here = dir.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".cfg") }
        for (f in here) {
            if (f.name in ours) continue
            val text = f.readText()
            if (ours.values.none { sameDevice(text, it) }) continue
            if (Marks.ours(text)) f.delete()
            else {
                setAside(f)
                // A copy where the rename failed: the original must not stay beside ours for the same pad.
                if (f.exists()) f.delete()
            }
        }
        for ((name, text) in ours) {
            val f = File(dir, name)
            writeSafely(f, text.toByteArray(), theirs = f.isFile && !Marks.ours(f.readText()))
        }
        // Ours for another pad (the other controller mode) and a person's own profiles: an official one beside them would compete.
        val kept = here.filter { it.name !in ours && it.exists() }.map { it.name to it.readText() }
            .filter { (name, text) -> name !in official || Marks.ours(text) }.map { it.second }
        for ((name, text) in official) {
            val f = File(dir, name)
            if (f.exists() || (ours.values + kept).any { sameDevice(text, it) }) continue
            writeSafely(f, text.toByteArray(), theirs = false)
        }
    }
}
