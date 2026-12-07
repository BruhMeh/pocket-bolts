package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Eden
import com.brumeh.pocketbolts.emulators.Ini
import com.brumeh.pocketbolts.retroarch.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EdenTest {
    @Test fun standardApkFromTheFeed() {
        val feed = """{"tag_name":"v0.2.1","assets":[{"name":"Eden-Android-v0.2.1-legacy.apk","browser_download_url":"https://x/legacy.apk"},{"name":"Eden-Android-v0.2.1-standard.apk","browser_download_url":"https://x/standard.apk"}]}"""
        assertEquals("https://x/standard.apk", Eden.apkUrl(feed))
    }

    @Test fun valuesComeWithTheirDefaultFlagOff() {
        val ini = "[Overlay]\nshow_input_overlay\\default=true\nshow_input_overlay=true\n"
        val out = Ini.merge(ini, mapOf("Overlay" to Eden.recommended(Tier.LOW).getValue("Overlay")))
        assertEquals("[Overlay]\nshow_input_overlay\\default = false\nshow_input_overlay = false\n", out)
    }

    @Test fun playerOneByPositionWithAndroidAxes() {
        val profile = """
            input_b_btn = "96"
            input_a_btn = "97"
            input_y_btn = "99"
            input_x_btn = "100"
            input_l2_axis = "+6"
            input_up_btn = "h0up"
            input_l_x_plus_axis = "+0"
            input_l_y_plus_axis = "+1"
        """.trimIndent()
        val p = Eden.player1(0x045e, 0x028e, "Microsoft X-Box 360 pad", profile)
        val head = "engine:android,port:0,guid:000000000000028e000000000000045e"
        assertEquals("\"$head,button:97,display:Microsoft X-Box 360 pad 0\"", p["player_0_button_a"])
        assertEquals("\"$head,axis:17,threshold:0.5,invert:+,display:Microsoft X-Box 360 pad 0\"", p["player_0_button_zl"])
        assertEquals("\"$head,axis:16,threshold:0.5,invert:-,display:Microsoft X-Box 360 pad 0\"", p["player_0_button_dup"])
        assertEquals("\"$head,axis_x:0,axis_y:1,offset_x:0,offset_y:0,invert_x:+,invert_y:-,display:Microsoft X-Box 360 pad 0\"", p["player_0_lstick"])
        assertEquals("false", p["player_0_button_a\\default"])
        assertNull(p["player_0_rstick"])
    }
}
