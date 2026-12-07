package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.automation.AppTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppTextsTest {
    private val codes = listOf("ar", "de", "es", "pt-BR", "zh-CN", "zh-TW", "ja")

    @Test fun armsxPicksItsLanguageFile() {
        assertNull(AppTexts.armsxCode(codes, Locale.US))
        assertEquals("pt-BR", AppTexts.armsxCode(codes, Locale("pt", "PT")))
        assertEquals("es", AppTexts.armsxCode(codes, Locale("es", "MX")))
        assertEquals("zh-TW", AppTexts.armsxCode(codes, Locale("zh", "TW")))
        assertEquals("zh-CN", AppTexts.armsxCode(codes, Locale.SIMPLIFIED_CHINESE))
        assertNull(AppTexts.armsxCode(codes, Locale("fi")))
    }

    @Test fun translatedOrEnglish() {
        val t = AppTexts(mapOf("setup.button.next" to "Próximo", "blank" to ""))
        assertEquals("Próximo", t.t("setup.button.next", "Next"))
        assertEquals("Let's Go", t.t("setup.button.letsGo", "Let's Go"))
        assertEquals("OK", t.t("blank", "OK"))
    }

    @Test fun placeholdersMatchAnyValue() {
        val en = AppTexts.ENGLISH.pattern("app.backup.imported", "Restored %s. Restarting…")
        assertTrue(en.matches("Restored 12 files. Restarting…"))
        assertFalse(en.matches("Backup failed: x"))
        val pt = AppTexts(mapOf("app.backup.exported" to "%1\$s salvo.")).pattern("app.backup.exported", "Backup saved: %s.")
        assertTrue(pt.matches("ARMSX1-backup.zip salvo."))
    }
}
