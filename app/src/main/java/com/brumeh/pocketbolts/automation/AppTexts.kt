package com.brumeh.pocketbolts.automation

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * Another app's words in the language it shows them in, so a guided setup reads its screens on a
 * device that is not in English. [t] gives the text for a key, the English one when the app has no
 * translation. The device language is the system's, not Bolts' own per-app choice.
 */
class AppTexts(private val texts: Map<String, String>) {
    fun t(key: String, en: String): String = texts[key]?.takeIf { it.isNotBlank() } ?: en

    /** A text that holds a value ("Backup saved: %s.") as a pattern a whole label must match. */
    fun pattern(key: String, en: String): Regex =
        Regex(t(key, en).split(PLACEHOLDER).joinToString(".*") { Regex.escape(it.trim()) }.ifEmpty { ".*" } + ".*", RegexOption.DOT_MATCHES_ALL)

    companion object {
        val ENGLISH = AppTexts(emptyMap())

        /** A value in a text: %s, %d, %1\$s. */
        private val PLACEHOLDER = Regex("""\s*%(\d+\$)?[sd]\s*""")

        private fun deviceLocale(): Locale = Resources.getSystem().configuration.locales[0]

        /**
         * An ARMSX app (ARMSX1/2/3 share one frontend): English is in its code, every other language a
         * flat key → text JSON in its APK's assets/i18n/<code>.json, picked from the device language.
         */
        fun armsx(context: Context, pkg: String): AppTexts = runCatching {
            val assets = context.createPackageContext(pkg, 0).assets
            val code = armsxCode(assets.list("i18n").orEmpty().map { it.removeSuffix(".json") }, deviceLocale())
                ?: return ENGLISH
            val json = Json.parseToJsonElement(assets.open("i18n/$code.json").bufferedReader().use { it.readText() }).jsonObject
            AppTexts(json.mapValues { it.value.jsonPrimitive.content })
        }.getOrDefault(ENGLISH)

        /** ARMSX's choice of language file for [locale] among [available] codes; null = English. */
        fun armsxCode(available: Collection<String>, locale: Locale): String? {
            val lang = locale.language.lowercase()
            if (lang == "en") return null
            if (lang == "pt") return "pt-BR".takeIf { it in available }
            if (lang == "zh") {
                val traditional = locale.script.equals("Hant", true) || locale.country.uppercase() in setOf("TW", "HK", "MO")
                return (if (traditional) "zh-TW" else "zh-CN").takeIf { it in available }
            }
            return available.firstOrNull { it.substringBefore('-').equals(lang, ignoreCase = true) }
        }

        /** The system file picker's own strings (DocumentsUI, Google's or AOSP's), in the device language. */
        fun picker(context: Context): AppTexts {
            val pkg = context.packageManager.resolveActivity(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 0)?.activityInfo?.packageName
                ?: return ENGLISH
            return resources(context, pkg, PICKER_KEYS)
        }

        /** [names] from [pkg]'s string resources in the device language (Android apps such as Azahar); a plural gives its "one" text. */
        fun resources(context: Context, pkg: String, names: List<String>): AppTexts = runCatching {
            val config = Configuration(Resources.getSystem().configuration)
            val res = context.createPackageContext(pkg, 0).createConfigurationContext(config).resources
            fun s(name: String) = res.getIdentifier(name, "string", pkg).takeIf { it != 0 }?.let(res::getString)
                ?: res.getIdentifier(name, "plurals", pkg).takeIf { it != 0 }?.let { res.getQuantityString(it, 1) }
            AppTexts(names.mapNotNull { k -> s(k)?.let { k to it } }.toMap())
        }.getOrDefault(ENGLISH)

        /** DocumentsUI string names (same in its AOSP and Google builds). */
        private val PICKER_KEYS = listOf("drawer_open", "open_tree_button", "allow", "menu_save")
    }
}
