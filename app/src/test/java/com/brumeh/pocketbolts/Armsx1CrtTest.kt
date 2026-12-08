package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.emulators.Armsx1
import com.brumeh.pocketbolts.shaders.SlangFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Armsx1CrtTest {
    private val tree = mapOf(
        "shaders_slang/retro crisis/1440p Flat/RC GDV-NTSC - PlayStation - Clean.slangp" to """
            #reference "../../crt/crt-guest-advanced-ntsc.slangp"
            gamma_out = "2.4"
            """.trimIndent(),
        "shaders_slang/crt/crt-guest-advanced-ntsc.slangp" to """
            shaders = 2
            shader0 = shaders/guest/advanced/stock.slang
            filter_linear0 = false
            alias0 = "StockPass"
            shader1 = "shaders/guest/advanced/ntsc/ntsc-pass1.slang"
            scale_type1 = source
            textures = "SamplerLUT1;SamplerLUT2"
            SamplerLUT1 = "shaders/guest/advanced/lut/trinitron-lut.png"
            SamplerLUT2 = shaders/guest/advanced/lut/inv-trinitron-lut.png
            """.trimIndent(),
        "shaders_slang/crt/shaders/guest/advanced/stock.slang" to "#version 450\n#include \"../../../../include/compat_macros.inc\"\n",
        "shaders_slang/crt/shaders/guest/advanced/ntsc/ntsc-pass1.slang" to "#version 450\n",
        "shaders_slang/include/compat_macros.inc" to "// macros\n",
    )

    @Test fun aPresetNeedsItsReferencesShadersIncludesAndTextures() {
        val start = "shaders_slang/retro crisis/1440p Flat/RC GDV-NTSC - PlayStation - Clean.slangp"
        val needed = SlangFiles.needed(start) { tree[it] }
        assertEquals(
            setOf(
                start,
                "shaders_slang/crt/crt-guest-advanced-ntsc.slangp",
                "shaders_slang/crt/shaders/guest/advanced/stock.slang",
                "shaders_slang/crt/shaders/guest/advanced/ntsc/ntsc-pass1.slang",
                "shaders_slang/crt/shaders/guest/advanced/lut/trinitron-lut.png",
                "shaders_slang/crt/shaders/guest/advanced/lut/inv-trinitron-lut.png",
                "shaders_slang/include/compat_macros.inc",
            ),
            needed,
        )
        assertEquals("a/c/d", SlangFiles.normalize("a/b/../c/./d"))
    }

    @Test fun shaderChainGoesIntoConfigGlobalAndKeepsTheRest() {
        val prefs = """<map>
    <string name="config.global">{&quot;touch.visibilityMode&quot;:0,&quot;shaderChainParams&quot;:{}}</string>
    <boolean name="setupComplete" value="true" />
</map>"""
        val preset = "/storage/emulated/0/ARMSX1/shaders/shaders_slang/retro crisis/1440p Flat/RC GDV-NTSC - PlayStation - Clean.slangp"
        val out = Armsx1.shaderChain(prefs, preset)
        val json = Regex("""<string name="config\.global">(.*?)</string>""").find(out)!!.groupValues[1].replace("&quot;", "\"").replace("&amp;", "&")
        val global = Json.parseToJsonElement(json).jsonObject
        assertTrue(global.getValue("shaderChainEnabled").jsonPrimitive.boolean)
        assertEquals(preset, global.getValue("shaderChainPreset").jsonPrimitive.content)
        assertEquals("0", global.getValue("touch.visibilityMode").jsonPrimitive.content)
        assertTrue("setupComplete" in out)
        assertFalse("<string name=\"config.global\">{\"" in out) // still XML-escaped
    }
}
