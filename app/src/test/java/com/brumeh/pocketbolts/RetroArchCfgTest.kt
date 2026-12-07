package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import org.junit.Assert.assertEquals
import org.junit.Test

class RetroArchCfgTest {
    private val cfg = """
        # user comment
        video_driver = "gl"
        menu_driver = "xmb"
        cheevos_token = "secret"
    """.trimIndent() + "\n"

    @Test fun replacesInPlaceKeepsOthersAndAppendsMissing() {
        val out = RetroArchCfg.merge(cfg, linkedMapOf("menu_driver" to "ozone", "video_driver" to "vulkan", "rewind_enable" to "true"))
        assertEquals(
            "# user comment\nvideo_driver = \"vulkan\"\nmenu_driver = \"ozone\"\ncheevos_token = \"secret\"\nrewind_enable = \"true\"\n",
            out,
        )
    }

    @Test fun parseReadsQuotedAndBareValues() {
        val m = RetroArchCfg.parse("a = \"1\"\nb=2\n# c = \"3\"\n")
        assertEquals(mapOf("a" to "1", "b" to "2"), m)
    }

    @Test fun mergeIsIdempotent() {
        val v = mapOf("video_driver" to "vulkan")
        val once = RetroArchCfg.merge(cfg, v)
        assertEquals(once, RetroArchCfg.merge(once, v))
    }
}
