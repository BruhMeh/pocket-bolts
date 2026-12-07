package com.brumeh.pocketbolts.achievements

/** RetroAchievements' hash of a game file, computed by rcheevos itself (native, see src/main/cpp). */
object RaHash {
    init {
        System.loadLibrary("rahash")
    }

    /** The hash RetroAchievements knows the game by, or null when the file cannot be hashed for [console]. */
    @JvmStatic external fun hash(console: Int, path: String): String?

    /** The same for a game already in memory (a cartridge taken out of a zip). */
    @JvmStatic external fun hashBytes(console: Int, data: ByteArray): String?
}
