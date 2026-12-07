package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.controls.PadArt
import com.brumeh.pocketbolts.controls.Role
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PadArtTest {
    private val art = Json { ignoreUnknownKeys = true }
        .decodeFromString(PadArt.serializer(), File("src/main/assets/pads.json").readText())

    @Test fun everyFormDrawsEveryControlAndColour() {
        val roles = Role.entries.map { it.name.lowercase() }.toSet()
        for (name in listOf("wide", "square", "vertical", "dual", "generic")) {
            val form = art.form(name)
            assertEquals(name, 2, form.viewport.size)
            val used = form.parts.mapNotNull { it.role }.toSet()
            assertTrue("$name: unknown role in $used", roles.containsAll(used))
            assertEquals(name, setOf("up", "down", "left", "right", "north", "east", "south", "west", "select", "start", "l1", "l2", "r1", "r2", "l3", "r3"), used)
            for (p in form.parts) {
                listOfNotNull(p.fill?.takeIf { it != "screen" }, p.stroke).forEach { assertTrue("$name/${p.id}: $it", it in art.colors) }
            }
        }
    }

    @Test fun unknownFormsGetTheGenericPad() = assertEquals(art.forms.getValue("generic"), art.form(null))
}
