package com.brumeh.pocketbolts

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Card texts fit their card at the narrowest column in every language: the app's own fonts, wrapped
 * greedily at word boundaries, as Compose wraps them. 1 unit = 1 dp (sp at font scale 1).
 */
class TextBudgetTest {
    private val res = File("src/main/res")

    // java.awt is in the test JVM but not on the Android unit-test compile classpath: reached by reflection.
    private val fontClass = Class.forName("java.awt.Font")
    private val frcClass = Class.forName("java.awt.font.FontRenderContext")
    private val frc = frcClass.getConstructor(Class.forName("java.awt.geom.AffineTransform"), java.lang.Boolean.TYPE, java.lang.Boolean.TYPE).newInstance(null, true, true)
    private fun font(file: String, size: Float): Any {
        val base = fontClass.getMethod("createFont", Integer.TYPE, File::class.java).invoke(null, 0 /* TRUETYPE_FONT */, File(res, "font/$file"))
        return fontClass.getMethod("deriveFont", java.lang.Float.TYPE).invoke(base, size)
    }
    private val bounds = fontClass.getMethod("getStringBounds", String::class.java, frcClass)

    private class Style(val font: Any, val tracking: Float)
    private val title = Style(font("chakra_petch_bold.ttf", 18f), 0f) // titleMedium
    private val body = Style(font("inter.ttf", 16f), 0.25f) // bodyMedium
    private val small = Style(font("inter.ttf", 14f), 0.4f) // bodySmall

    private class Budget(val keys: (String) -> Boolean, val style: Style, val width: Float, val lines: Int)

    private val setupDetails = setOf(
        "retroarch_missing", "retroarch_installed", "retroarch_no_sideload", "retroarch_play_store", "cores_detail",
        "folders_on_sd", "folders_on_internal", "controls_done", "controls_todo", "shaders_detail", "looks_detail",
        "bios_detail", "backup_detail",
    )
    private val budgets = listOf(
        // Setup step cards at 176 dp (2 columns on the VERT and the DMG).
        // step_report is About's panel title, not a Setup card.
        Budget({ it.startsWith("step_") && it != "step_report" }, title, 176f, 1),
        Budget({ it in setupDetails || listOf("access_", "setup_shizuku_", "first_run_", "profile_").any(it::startsWith) }, body, 176f, 2),
        // Looks' screen shape tiles: three a row from a 420 dp pane, else one; 150 dp of text at the narrowest.
        Budget({ it.startsWith("aspect_") && it.endsWith("_detail") }, small, 150f, 2),
        // Backup's Save and Load panels, side by side from a 576 dp pane.
        Budget({ it in setOf("backup_settings_detail", "backup_full_detail", "ui_backup_load_detail") }, body, 252f, 3),
    )

    private fun strings(dir: String): Map<String, String> =
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(File(res, "$dir/strings.xml").readText())
            .associate { it.groupValues[1] to it.groupValues[2].replace("\\\"", "\"").replace("\\'", "'").replace("&amp;", "&") }

    /** Each plural's "other" form, the longest. */
    private fun plurals(dir: String): Map<String, String> =
        Regex("""<plurals name="([^"]+)">.*?<item quantity="other">(.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(File(res, "$dir/strings.xml").readText())
            .associate { it.groupValues[1] to it.groupValues[2].replace("\\'", "'") }

    /** Format arguments at their longest realistic value. */
    private fun fill(s: String, arg: String = "1.22.2_GIT") = s.replace("%1\$s", arg).replace("%1\$d", "35")

    private fun width(style: Style, s: String): Float {
        val r = bounds.invoke(style.font, s, frc)
        return (r.javaClass.getMethod("getWidth").invoke(r) as Double).toFloat() + style.tracking * s.length
    }

    private fun lines(style: Style, text: String, max: Float): Int {
        var n = 1
        var line = ""
        for (word in text.split(' ')) {
            val next = if (line.isEmpty()) word else "$line $word"
            if (line.isNotEmpty() && width(style, next) > max) { n++; line = word } else line = next
        }
        return n
    }

    @Test fun wrapsLikeTheCard() {
        assertEquals(1, lines(body, "Map your buttons", 176f))
        assertEquals(3, lines(body, "one two three", width(body, "three")))
    }

    @Test fun filterRowsKeepTheNameWhole() {
        // Filters' rows on the Micro Classic: 261 dp, 229 dp of text inside the padding. With the value under the name
        // when both do not fit, the name keeps one whole line; the value wraps at words (three lines for the longest pt-BR and es ones).
        val row = 229f
        val over = mutableListOf<String>()
        com.brumeh.pocketbolts.retroarch.Catalog.systems.forEach { if (lines(body, it.name, row) > 1) over += "name ${it.name}" }
        for (dir in listOf("values", "values-pt-rBR", "values-es")) for ((key, text) in strings(dir))
            if ((key.startsWith("filter_") && !key.endsWith("_detail")) || key == "style_off") if (lines(body, "$text\u00A0\u00A0›", row) > 3 || text.split(' ').any { width(body, it) > row }) over += "$dir/$key: $text"
        assertEquals(emptyList<String>(), over)
    }

    @Test fun cardTextsFitTheirBudget() {
        val over = mutableListOf<String>()
        for (dir in listOf("values", "values-pt-rBR", "values-es")) {
            val all = strings(dir)
            for ((key, text) in all) for (b in budgets) if (b.keys(key)) {
                val n = lines(b.style, fill(text), b.width)
                if (n > b.lines) over += "$dir/$key: $n lines (max ${b.lines}): $text"
            }
            // "First: <step>" with the longest step a button can wait for.
            val first = listOf("step_access", "step_retroarch", "step_first_run").map { fill(all.getValue("setup_first"), all.getValue(it)) }
            first.forEach { if (lines(small, it, 176f) > 2) over += "$dir/setup_first: $it" }
            // Restore on the emulator card: 287 dp of text on the Micro Classic (535 dp page, 193 dp systems pane, list and panel padding), with the
            // longest label. The question is SemiBold, measured here in the regular weight.
            val card = 287f
            for ((key, max) in mapOf("confirm_emu_restore_ask" to 2, "confirm_emu_restore_detail" to 4, "emu_restored" to 2, "emu_restore_needs_root" to 2)) {
                val text = fill(all.getValue(key), "WatermelonDS")
                if (lines(body, text, card) > max) over += "$dir/$key: $text"
            }
            // About's Report panel on the MICRO 2: 468 dp of text, where the longer pt-BR and es texts left one word
            // on a third line and the page scrolled at arrival.
            val report = fill(all.getValue("about_this_device"), "AYANEO Pocket MICRO 2") + " " + all.getValue("report_detail_known")
            if (lines(body, report, 468f) > 2) over += "$dir/report_detail_known: $report"
            // The button, one line inside its 16 dp padding.
            if (lines(body, all.getValue("emu_restore"), card - 32f) > 1) over += "$dir/emu_restore"
            // Hotkeys' confirms (details capped at 3 lines): leaving, in the right pane; back to Bolts' buttons, in
            // the 177 dp side column of the Micro Classic.
            val hkPlural = Regex("""<plurals name="hk_leave_detail">.*?<item quantity="other">(.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
                .find(File(res, "$dir/strings.xml").readText())!!.groupValues[1].replace("%1\$d", "18")
            if (lines(body, hkPlural, card) > 3) over += "$dir/hk_leave_detail: $hkPlural"
            if (lines(body, all.getValue("hk_defaults_detail"), 177f) > 3) over += "$dir/hk_defaults_detail"
            // Duplicates' Summary on the same pane: the chips one line beside their check (about 50 dp of chip
            // padding and icon), the totals and the delete confirm. Counts and sizes at their longest.
            val plural = plurals(dir)
            fun dup(s: String) = s.replace("%1\$d", "1240").replace("%1\$s", "12,8 GB").replace("%2\$s", "12,8 GB")
            for (key in listOf("dup_to_holding", "dup_delete_now")) if (lines(small, all.getValue(key), card - 50f) > 1) over += "$dir/$key"
            for ((key, max) in mapOf("dup_can_go" to 2, "confirm_dup_delete_ask" to 2, "dup_delete_n" to 1, "dup_move_n" to 1)) {
                val text = dup(plural.getValue(key))
                if (lines(body, text, card - if (key.endsWith("_n")) 32f else 0f) > max) over += "$dir/$key: $text"
            }
            // Rename games' in-place confirms on the same pane: the question two lines, what it says three, buttons one.
            for ((key, max) in mapOf("ren_close_first" to 2, "ren_close_why" to 3, "ren_confirm_closing" to 2)) {
                val text = dup(all.getValue(key))
                if (lines(body, text, card) > max) over += "$dir/$key: $text"
            }
            if (lines(body, dup(plural.getValue("ren_confirm_ask")), card) > 2) over += "$dir/ren_confirm_ask"
            if (lines(body, dup(plural.getValue("ren_go")), card - 32f) > 1) over += "$dir/ren_go"
            for (key in listOf("ren_closed", "ren_rename", "ren_undo")) if (lines(body, all.getValue(key), card - 32f) > 1) over += "$dir/$key"
            for ((key, style) in mapOf("confirm_dup_gone_detail" to body, "dup_holding_detail" to small)) {
                val text = dup(all.getValue(key))
                if (lines(style, text, card) > 3) over += "$dir/$key: $text"
            }
        }
        assertEquals("Over budget:\n" + over.joinToString("\n"), emptyList<String>(), over)
    }
}
