package com.brumeh.pocketbolts.device

import android.content.Context
import android.os.Build
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class DeviceMatch(
    /** `ro.product.model`: needed when device/product names are generic. */
    val model: List<String> = emptyList(),
    val device: List<String> = emptyList(),
    val product: List<String> = emptyList(),
    /** Prefixes of `ro.build.display.id`, required when set (KPA and Air Mini are both "GT78-VN"). */
    val build: List<String> = emptyList(),
)

@Serializable
data class DeviceProfile(
    val id: String,
    val name: String,
    val match: DeviceMatch,
    val form: String? = null,
    /**
     * Analog sticks the body has (0, 1 or 2). Pads such as the Xbox 360 driver always declare
     * stick axes, so this cannot be read from Android. Null = not known yet.
     */
    val sticks: Int? = null,
    /**
     * AYANEO's Root Script can start Shizuku as root here (no app root, SELinux Permissive). Not on
     * Enforcing firmwares (MT6785: Air Mini, Konkr Pocket Advance), where its starter is denied.
     */
    val rootScript: Boolean = false,
    /**
     * The main screen's panel (display 0), "oled" or "lcd". Missing or any other value counts as OLED, so
     * frames draw their discreet strength. Pocket DS: its top screen; this says nothing about the bottom one.
     */
    val panel: String? = null,
) {
    /** Held sideways: every body but the upright ones. Its panel may still be portrait-native (MICRO 2). */
    val landscape: Boolean get() = form != null && form != "vertical"
}

data class DeviceInfo(val model: String, val device: String, val product: String, val buildDisplay: String) {
    companion object {
        fun current() = DeviceInfo(Build.MODEL, Build.DEVICE, Build.PRODUCT, Build.DISPLAY)
    }
}

/** Known handhelds (assets/devices.json, matching rules from Pocket Nuts). */
@Serializable
data class DeviceCatalog(val version: Int, val profiles: List<DeviceProfile>) {

    /** Model beats device beats product; a profile that lists build prefixes needs one and wins. */
    fun find(info: DeviceInfo): DeviceProfile? =
        profiles.mapNotNull { p -> score(p.match, info)?.let { p to it } }.maxByOrNull { it.second }?.first

    private fun score(m: DeviceMatch, info: DeviceInfo): Int? {
        if (m.build.isNotEmpty() && m.build.none { info.buildDisplay.startsWith(it, ignoreCase = true) }) return null
        val identity = when {
            m.model.any { it.equals(info.model, ignoreCase = true) } -> 3
            m.device.any { it.equals(info.device, ignoreCase = true) } -> 2
            m.product.any { it.equals(info.product, ignoreCase = true) } -> 1
            else -> return null
        }
        return identity + if (m.build.isNotEmpty()) 10 else 0
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): DeviceCatalog = json.decodeFromString(serializer(), text)

        /** This device's profile, null for models not in the list. */
        fun thisDevice(context: Context): DeviceProfile? =
            parse(context.assets.open("devices.json").use { it.readBytes().decodeToString() }).find(DeviceInfo.current())
    }
}
