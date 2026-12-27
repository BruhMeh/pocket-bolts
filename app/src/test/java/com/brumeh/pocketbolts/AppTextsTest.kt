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

    @Test fun armsx2sCopyQuestionInItsLanguages() {
        // As ARMSX2 3.0.5 writes them (I18n.kt for English, i18n/pt-BR.json and es.json).
        val (key, en) = com.brumeh.pocketbolts.automation.ArmsxGuide.COPY_ASK
        assertEquals("Copy your data to the new folder?", AppTexts.ENGLISH.t(key, en))
        assertEquals("Copiar seus dados para a nova pasta?", AppTexts(mapOf(key to "Copiar seus dados para a nova pasta?")).t(key, en))
        assertEquals("¿Copiar tus datos a la nueva carpeta?", AppTexts(mapOf(key to "¿Copiar tus datos a la nueva carpeta?")).t(key, en))
        val (wKey, wEn) = com.brumeh.pocketbolts.automation.ArmsxGuide.COPY_WORKING
        assertEquals("setup.copy.working" to "Preparing the new data folder…", wKey to AppTexts.ENGLISH.t(wKey, wEn))
    }

    @Test fun armsx2sRestoreQuestionAndConfirm() {
        // As ARMSX2 3.0.6 writes them (I18n.kt for English, i18n/pt-BR.json), the question with its count filled in.
        val (key, en) = com.brumeh.pocketbolts.automation.ArmsxPrefsRoute.ASKS
        val asks = AppTexts.ENGLISH.pattern(key, en)
        assertTrue(asks.matches("The archive contains 2 validated files. Existing matching files will be replaced, including any saved settings and memory cards in the archive. This device’s data folder, BIOS selection and game folders will stay selected. The app will restart after restoration. Continue?"))
        assertFalse(asks.matches("Restore app data"))
        val (cKey, cEn) = com.brumeh.pocketbolts.automation.ArmsxPrefsRoute.CONFIRM
        assertEquals("action.import" to "Import", cKey to AppTexts.ENGLISH.t(cKey, cEn))
        assertEquals("Importar", AppTexts(mapOf(cKey to "Importar")).t(cKey, cEn))
    }

    @Test fun armsx2sDriverOfferAndItsDecline() {
        // As ARMSX2 3.0.5 and 3.0.6 write them (I18n.kt for English, i18n/pt-BR.json).
        val route = com.brumeh.pocketbolts.automation.ArmsxPrefsRoute
        val (key, en) = route.OFFER_CURRENT
        assertTrue(AppTexts.ENGLISH.pattern(key, en).matches("In use now: malisx2 0.6.2 (Mali-G57)"))
        assertFalse(AppTexts.ENGLISH.pattern(key, en).matches("A newer GPU driver is out"))
        assertTrue(AppTexts(mapOf(key to "Em uso agora: %s")).pattern(key, en).matches("Em uso agora: malisx2 0.6.2"))
        val (nKey, nEn) = route.OFFER_NOT_NOW
        assertEquals("driverOffer.notNow" to "Not now", nKey to AppTexts.ENGLISH.t(nKey, nEn))
        assertEquals("Agora não", AppTexts(mapOf(nKey to "Agora não")).t(nKey, nEn))
    }
}
