package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.achievements.HashedGame
import com.brumeh.pocketbolts.achievements.MyGame
import com.brumeh.pocketbolts.achievements.RaConsoles
import com.brumeh.pocketbolts.achievements.RaGame
import com.brumeh.pocketbolts.achievements.RaMatch
import com.brumeh.pocketbolts.achievements.RaProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class RaMatchTest {
    @Test fun localHashesBecomeGamesWithProgress() {
        val hashed = listOf(
            HashedGame("/r/gba/Zelda.gba", 5, 1, 1, "AAAA"),
            HashedGame("/r/gba/Zelda (Rev 1).gba", 5, 1, 1, "bbbb"), // same game, other revision
            HashedGame("/r/gba/Hack.gba", 5, 1, 1, "cccc"), // unknown to RA
            HashedGame("/r/gba/Broken.gba", 5, 1, 1, null),
            HashedGame("/r/psx/FF7.m3u", 12, 1, 1, "dddd"),
        )
        val lists = mapOf(
            5 to listOf(RaGame(1, "Zelda", 5, NumAchievements = 40, Hashes = listOf("aaaa", "BBBB"))),
            12 to listOf(RaGame(2, "Final Fantasy VII", 12, NumAchievements = 80, Hashes = listOf("dddd"))),
        )
        val mine = RaMatch.myGames(hashed, lists, listOf(RaProgress(2, NumAwarded = 40, NumAwardedHardcore = 0)))
        assertEquals(listOf("Final Fantasy VII", "Zelda"), mine.map { it.game.Title })
        assertEquals(40, mine[0].awarded)
        assertEquals(0, mine[1].awarded)
    }

    @Test fun pcEngineDiscsAndFdsHaveTheirOwnConsoles() {
        assertEquals(76, RaConsoles.of("pcengine", "Game.chd"))
        assertEquals(8, RaConsoles.of("pcengine", "Game.pce"))
        assertEquals(81, RaConsoles.of("nes", "Zelda.fds"))
        assertEquals(null, RaConsoles.of("switch", "Game.nsp"))
    }

    private fun game(id: Int, title: String, console: String, total: Int, awarded: Int, last: String? = null) =
        MyGame(RaGame(id, title, ConsoleName = console, NumAchievements = total), "/r/$title", awarded, 0, last)

    @Test fun sectionsOrderByNewestUnlockAndFoldTheRestBySystem() {
        val games = listOf(
            game(1, "Zelda", "Game Boy Advance", 40, 12, "2026-12-01 10:00:00"),
            game(2, "Metroid", "Game Boy Advance", 30, 3, "2026-12-07 21:14:03"),
            game(3, "Crash", "PlayStation", 26, 26, "2026-11-02 09:00:00"),
            game(4, "Tetris", "Game Boy", 10, 10, "2026-12-05 08:00:00"),
            game(5, "wario", "Game Boy Advance", 50, 0),
            game(6, "Asterix", "Game Boy Advance", 20, 0),
            game(7, "Spyro", "PlayStation", 30, 0),
        )
        val s = RaMatch.sections(games)
        assertEquals(listOf("Metroid", "Zelda"), s.inProgress.map { it.game.Title })
        assertEquals(listOf("Tetris", "Crash"), s.completed.map { it.game.Title })
        assertEquals(listOf("Game Boy Advance", "PlayStation"), s.notStarted.keys.toList())
        assertEquals(listOf("Asterix", "wario"), s.notStarted.getValue("Game Boy Advance").map { it.game.Title })
    }

    @Test fun freshProgressReplacesTheOld() {
        val old = listOf(game(1, "Zelda", "Game Boy Advance", 40, 12, "2026-12-01 10:00:00"), game(2, "Metroid", "Game Boy Advance", 30, 0))
        val now = RaMatch.withProgress(old, listOf(RaProgress(2, NumAwarded = 5, NumAwardedHardcore = 5, MostRecentAwardedDate = "2026-12-08 08:00:00")))
        assertEquals(0, now.first { it.game.ID == 1 }.awarded)
        assertEquals(5, now.first { it.game.ID == 2 }.awardedHardcore)
        assertEquals("2026-12-08 08:00:00", now.first { it.game.ID == 2 }.lastAwarded)
    }
}
