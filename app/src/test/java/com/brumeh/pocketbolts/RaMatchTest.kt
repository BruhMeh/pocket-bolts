package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.achievements.HashedGame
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
}
