package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.looks.Aspect
import com.brumeh.pocketbolts.looks.GbPalette
import com.brumeh.pocketbolts.looks.MenuDriver
import com.brumeh.pocketbolts.retroarch.RetroArchCfg
import org.junit.Assert.assertEquals
import org.junit.Test

class LooksTest {
    @Test fun aspectIndices() {
        assertEquals("22", Aspect.FIT.cfg()["aspect_ratio_index"])
        assertEquals("true", Aspect.SHARP.cfg()["video_scale_integer"])
        assertEquals(Aspect.FIT, Aspect.saved("ORIGINAL"))
        assertEquals(Aspect.STRETCHED, Aspect.saved("STRETCHED"))
        assertEquals("24", Aspect.STRETCHED.cfg()["aspect_ratio_index"])
        assertEquals("false", Aspect.STRETCHED.cfg()["video_scale_integer"])
    }

    @Test fun paletteFollowsTheCore() {
        assertEquals("olive", GbPalette.POCKET.options("sameboy")["sameboy_mono_palette"])
        assertEquals("GB - Pocket", GbPalette.POCKET.options("gambatte")["gambatte_gb_internal_palette"])
        assertEquals(emptyMap<String, String>(), GbPalette.POCKET.options("mgba"))
    }

    @Test fun previewMapsTheFourShades() {
        // PyBoy's DMG frame: black, 0x55, 0x99, white.
        val frame = intArrayOf(0xFF000000.toInt(), 0xFF555555.toInt(), 0xFF999999.toInt(), 0xFFFFFFFF.toInt())
        val out = GbPalette.DMG.recolor(frame)
        assertEquals(GbPalette.DMG.preview.toList(), out.toList())
    }

    @Test fun rguiSkipsTheCustomTheme() {
        assertEquals(1, MenuDriver.RGUI.nextTheme(MenuDriver.RGUI.themes.lastIndex))
        assertEquals("1", MenuDriver.RGUI.cfg(0)["rgui_menu_color_theme"])
        assertEquals(0, MenuDriver.OZONE.nextTheme(13))
        assertEquals("glui", MenuDriver.MATERIALUI.cfg(3)["menu_driver"])
    }

    @Test fun theMenuRetroArchHas() {
        assertEquals(MenuDriver.XMB to 2, MenuDriver.inCfg(mapOf("menu_driver" to "xmb", "xmb_menu_color_theme" to "2")))
        // Its colours unknown, out of range, or RGUI's Custom (not offered): the menu alone.
        assertEquals(MenuDriver.OZONE to null, MenuDriver.inCfg(mapOf("menu_driver" to "ozone")))
        assertEquals(MenuDriver.OZONE to null, MenuDriver.inCfg(mapOf("menu_driver" to "ozone", "ozone_menu_color_theme" to "99")))
        assertEquals(MenuDriver.RGUI to null, MenuDriver.inCfg(mapOf("menu_driver" to "rgui", "rgui_menu_color_theme" to "0")))
        // No menu, or one Looks doesn't offer: nothing.
        assertEquals(null, MenuDriver.inCfg(emptyMap()))
        assertEquals(null, MenuDriver.inCfg(mapOf("menu_driver" to "stripes")))
    }
}
