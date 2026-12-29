package com.brumeh.pocketbolts.screens

import org.robolectric.ParameterizedRobolectricTestRunner.Parameters

// The small shapes in Portuguese, whose texts are longer: a class each, as Gradle runs classes, not windows, side by side (-Pscreens=small).

class ScreensSmallMicro(size: Size, lang: String, scale: Float) : ScreensTest(size, lang, scale) {
    companion object { @JvmStatic @Parameters(name = "{0} {1} x{2}") fun smallMicro() = listOf(arrayOf<Any>(Size.MICRO, "pt-rBR", 1f)) }
}

class ScreensSmallBlock(size: Size, lang: String, scale: Float) : ScreensTest(size, lang, scale) {
    companion object { @JvmStatic @Parameters(name = "{0} {1} x{2}") fun smallBlock() = listOf(arrayOf<Any>(Size.BLOCK, "pt-rBR", 1f)) }
}

class ScreensSmallDmg(size: Size, lang: String, scale: Float) : ScreensTest(size, lang, scale) {
    companion object { @JvmStatic @Parameters(name = "{0} {1} x{2}") fun smallDmg() = listOf(arrayOf<Any>(Size.DMG, "pt-rBR", 1f)) }
}

class ScreensSmallVert(size: Size, lang: String, scale: Float) : ScreensTest(size, lang, scale) {
    companion object { @JvmStatic @Parameters(name = "{0} {1} x{2}") fun smallVert() = listOf(arrayOf<Any>(Size.VERT, "pt-rBR", 1f)) }
}
