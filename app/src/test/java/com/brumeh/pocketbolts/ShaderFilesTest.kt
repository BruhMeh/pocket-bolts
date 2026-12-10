package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.shaders.ShaderPlan
import com.brumeh.pocketbolts.shaders.SlangFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShaderFilesTest {
    private val pt = "shaders_slang/handheld/shaders/pixel_transparency"

    /** The pack's pixel transparency preset as it is now (5 passes, pt-0-shadow-cache first). */
    private val stockPt = """
        shaders = 5
        shader0 = ../../handheld/shaders/pixel_transparency/pt-0-shadow-cache.slang
        shader1 = ../../handheld/shaders/pixel_transparency/grids/lcd-grid-v2/cache_x.slang
        shader2 = ../../handheld/shaders/pixel_transparency/grids/lcd-grid-v2/cache_y.slang
        shader3 = ../../handheld/shaders/pixel_transparency/grids/lcd-grid-v2/input.slang
        shader4 = ../../handheld/shaders/pixel_transparency/grids/lcd-grid-v2/pixel_transparency.slang
    """.trimIndent()

    private val newPassFiles = listOf(
        "$pt/pt-0-shadow-cache.slang", "$pt/grids/lcd-grid-v2/cache_x.slang", "$pt/grids/lcd-grid-v2/cache_y.slang",
        "$pt/grids/lcd-grid-v2/input.slang", "$pt/grids/lcd-grid-v2/pixel_transparency.slang",
    )
    private val colourFiles = listOf(
        "shaders_slang/handheld/shaders/color/lut/GBC-LUT.slang", "shaders_slang/handheld/shaders/color/gbc-color.slang",
        "shaders_slang/handheld/shaders/color/lut/gbc-grey1.png", "shaders_slang/handheld/shaders/color/lut/gbc-grey2.png",
    )

    /** A shaders folder: our presets, the stock preset, and [files] of the pack (text "x"). */
    private fun folder(files: List<String>): Map<String, String> =
        ShaderPlan.ownPresets() + ("shaders_slang/presets/pixel_transparency/pixel_transparency-lcd-grid-v2.slangp" to stockPt) + files.associateWith { "x" }

    private fun missing(f: Map<String, String>, vararg presets: String) = SlangFiles.missing(presets.toList(), f::get, f::containsKey)

    @Test fun anOlderPackLacksThePassesOurGameBoyPresetsName() {
        // An older pack: pixel transparency without pt-0-shadow-cache and grids/lcd-grid-v2 (seen on the VERT).
        val old = folder(colourFiles + "$pt/pixel_transparency.slang")
        assertEquals(newPassFiles.toSet(), missing(old, ShaderPlan.GB_PRESET))
        assertTrue(missing(old, ShaderPlan.GBC_PRESET).containsAll(newPassFiles))
        // A current pack: nothing missing.
        val current = folder(newPassFiles + colourFiles)
        assertEquals(emptySet<String>(), missing(current, ShaderPlan.GB_PRESET, ShaderPlan.GBC_PRESET))
        // A preset that is itself missing is reported too.
        assertEquals(setOf("shaders_slang/handheld/lcd3x.slangp"), missing(current, "shaders_slang/handheld/lcd3x.slangp"))
    }
}
