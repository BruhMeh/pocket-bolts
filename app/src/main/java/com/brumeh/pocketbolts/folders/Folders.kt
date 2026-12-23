package com.brumeh.pocketbolts.folders

import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import com.brumeh.pocketbolts.retroarch.Catalog

/** A place the user can keep games on: internal storage or an SD card. */
data class Volume(val label: String, val path: String, val removable: Boolean)

/** Where games, BIOS, saves and states live. Each one can be moved on its own. */
data class Folders(val roms: String, val bios: String, val saves: String, val states: String) {

    /** retroarch.cfg keys for these folders. */
    fun retroArchKeys(): Map<String, String> = linkedMapOf(
        "system_directory" to bios,
        "savefile_directory" to saves,
        "savestate_directory" to states,
        "rgui_browser_directory" to roms,
    )

    /** Every folder to create, with one ROMs/<system> folder per system (ES-DE names). */
    /** The folders to make; a games folder for each of [systems] (default: every system). */
    fun toCreate(systems: List<String> = (Catalog.systems.map { it.id } + com.brumeh.pocketbolts.emulators.Standalone.systems).distinct()): List<String> =
        listOf(bios, "$bios/${com.brumeh.pocketbolts.bios.Bios.PS2_BIOS_DIR.trimEnd('/')}", saves, states) + systems.map { "$roms/$it" }

    /**
     * The folders in retroarch.cfg ([cfg]) that writing these would replace and that someone chose: a path that is not
     * the new one, not Bolts' last ([saved]), not empty or "default", not RetroArch's own place. Key, now, new.
     */
    fun replaced(cfg: Map<String, String>, saved: Folders?): List<Triple<String, String, String>> {
        val ours = saved?.retroArchKeys().orEmpty()
        return retroArchKeys().mapNotNull { (key, new) ->
            val now = cfg[key]?.trim()?.trimEnd('/').orEmpty()
            val same = { p: String? -> p != null && p.trimEnd('/') == now }
            if (same(new) || same(ours[key]) || retroArchsOwn(key, now)) null else Triple(key, now, new)
        }
    }

    companion object {
        fun under(root: String) = Folders("$root/ROMs", "$root/BIOS", "$root/Saves", "$root/States")

        /** RetroArch's own places on a first run: nothing someone picked. The browser starts at a storage root. */
        private fun retroArchsOwn(key: String, path: String) =
            path.isEmpty() || path == "default" || path == "/storage/emulated/0/RetroArch" || path.startsWith("/storage/emulated/0/RetroArch/") ||
                path.startsWith("/data/") || "/Android/data/com.retroarch" in path ||
                (key == "rgui_browser_directory" && Regex("/storage/(emulated/0|[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})").matches(path))

        /** Internal storage first, then SD cards. */
        fun volumes(context: Context): List<Volume> =
            context.getSystemService(StorageManager::class.java).storageVolumes
                .mapNotNull { v ->
                    val dir = v.directory ?: return@mapNotNull null
                    Volume(v.getDescription(context), dir.path, v.isRemovable)
                }
                .sortedBy { it.removable }

        /**
         * Path of a folder picked with ACTION_OPEN_DOCUMENT_TREE on the external storage provider:
         * "primary:Games" is internal storage, "1A2B-3C4D:Games" an SD card. Downloads' own shortcut
         * names a real folder as "raw:<path>". Null for anything else (cloud providers, MediaStore ids).
         */
        fun pathOf(treeUri: Uri): String? {
            val id = DocumentsContract.getTreeDocumentId(treeUri)
            return when (treeUri.authority) {
                "com.android.externalstorage.documents" -> pathOfDocId(id)
                "com.android.providers.downloads.documents" -> rawPath(id)
                else -> null
            }
        }

        fun rawPath(docId: String): String? = docId.takeIf { it.startsWith("raw:/") }?.removePrefix("raw:")?.trimEnd('/')

        fun pathOfDocId(docId: String): String? {
            val volume = docId.substringBefore(':', "").ifEmpty { return null }
            val rest = docId.substringAfter(':').trim('/')
            val base = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
            return if (rest.isEmpty()) base else "$base/$rest"
        }
    }
}
