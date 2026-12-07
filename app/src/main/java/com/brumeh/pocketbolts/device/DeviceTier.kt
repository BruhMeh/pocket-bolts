package com.brumeh.pocketbolts.device

import android.os.Build
import com.brumeh.pocketbolts.retroarch.Tier

/**
 * Power tier from the SoC name. AYANEO firmwares report SoCs in different props (the MICRO 2 says
 * only "kona"), so every name we can read is matched.
 * shortcut: a keyword table; move to the per-model devices.json copied from Pocket Nuts when it lands.
 */
object DeviceTier {
    private val max = listOf("pineapple", "sm8650", "sun", "sm8750", "canoe", "sm8850", "mt6989", "mt6991", "mt6993")
    private val high = listOf("kalama", "sg8275", "sm8550", "cliffs", "palawan", "sm8635", "mt6985")
    private val mid = listOf(
        "msmnile", "sm8150", "kona", "sm8250", "sm8350", "lahaina", "taro", "sm8450", "cape", "sm8475",
        "mt6893", "mt6895", "mt6983", "sm7325", "sm7450",
    )

    fun of(socNames: List<String>): Tier {
        val names = socNames.map { it.lowercase() }
        return when {
            names.any { n -> max.any { n == it || n.contains(it) && it.length > 3 } } -> Tier.MAX
            names.any { n -> high.any { n == it || n.contains(it) && it.length > 3 } } -> Tier.HIGH
            names.any { n -> mid.any { n == it || n.contains(it) && it.length > 3 } } -> Tier.MID
            else -> Tier.LOW
        }
    }

    fun current(): Tier = of(
        listOfNotNull(
            if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else null,
            Build.BOARD,
            Build.HARDWARE,
            Build.DEVICE,
        ),
    )
}
