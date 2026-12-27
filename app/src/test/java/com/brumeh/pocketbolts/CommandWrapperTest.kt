package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.shell.CommandWrapper
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CommandWrapperTest {
    @Test fun theExitCodeComesFromTheMarker() {
        val m = CommandWrapper.newMarker()
        assertEquals(3, CommandWrapper.result("out\n\n${m}3\n", m, false).exitCode)
        assertEquals(-1, CommandWrapper.result("out\n", m, false).exitCode)
    }

    /** A bare `exit` ends the wrapper's shell before the marker, so every such command reads as -1. */
    @Test fun noCommandEndsTheWrappersShell() {
        val exit = Regex("""(^|[;&|{"]|\bthen|\belse|\bdo)\s*exit\b(?!\s*=)""")
        val found = File("src/main/java").walk().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().mapIndexedNotNull { i, line -> if (!line.trimStart().startsWith("*") && !line.trimStart().startsWith("//") && exit.containsMatchIn(line)) "${f.name}:${i + 1}" else null }
        }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
