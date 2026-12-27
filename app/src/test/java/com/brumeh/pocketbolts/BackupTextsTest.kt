package com.brumeh.pocketbolts

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The import's lines in one and many, in the three languages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupTextsTest {
    private fun q(id: Int, n: Int, vararg args: Any) = RuntimeEnvironment.getApplication().resources.getQuantityString(id, n, *args)

    @Test @Config(qualifiers = "en") fun english() {
        assertEquals("RetroArch stops seeing the file already here: the backup keeps saves in a folder per system. Undo the last import shows it again.", q(R.plurals.backup_hidden_by_system, 1, 1))
        assertEquals("RetroArch stops seeing the 7 files already here: the backup keeps saves without a folder per system. Undo the last import shows them again.", q(R.plurals.backup_hidden_flat, 7, 7))
        assertEquals("1 file already here was kept beside the new one as a .before-pocketbolts copy, in Saves.", q(R.plurals.backup_copies_kept, 1, 1, "Saves"))
        assertEquals("RetroArch no longer sees 3 files of this device; they are still in Saves. Undo the last import shows them again.", q(R.plurals.backup_out_of_sight, 3, 3, "Saves"))
    }

    @Test @Config(qualifiers = "pt-rBR") fun portuguese() {
        assertEquals("O RetroArch deixa de ver o arquivo que já está aqui: o backup guarda os saves sem pasta por sistema. Desfazer a última importação mostra esse arquivo de novo.", q(R.plurals.backup_hidden_flat, 1, 1))
        assertEquals("O RetroArch deixa de ver os 2 arquivos que já estão aqui: o backup guarda os saves numa pasta por sistema. Desfazer a última importação mostra esses arquivos de novo.", q(R.plurals.backup_hidden_by_system, 2, 2))
        assertEquals("2 arquivos que já estavam aqui ficaram ao lado dos novos como cópias .before-pocketbolts, em Saves e States.", q(R.plurals.backup_copies_kept, 2, 2, "Saves e States"))
        assertEquals("O RetroArch não vê mais o arquivo deste aparelho, que continua em Saves. Desfazer a última importação mostra esse arquivo de novo.", q(R.plurals.backup_out_of_sight, 1, 1, "Saves"))
    }

    @Test @Config(qualifiers = "es") fun spanish() {
        assertEquals("RetroArch deja de ver el archivo que ya está aquí: la copia guarda los saves en una carpeta por sistema. Deshacer la última importación lo vuelve a mostrar.", q(R.plurals.backup_hidden_by_system, 1, 1))
        assertEquals("1 archivo que ya estaba aquí quedó junto al nuevo como copia .before-pocketbolts, en Saves.", q(R.plurals.backup_copies_kept, 1, 1, "Saves"))
        assertEquals("RetroArch ya no ve 4 archivos de este dispositivo; siguen en Saves. Deshacer la última importación los vuelve a mostrar.", q(R.plurals.backup_out_of_sight, 4, 4, "Saves"))
    }
}
