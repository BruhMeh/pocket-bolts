package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.backup.deleteAfterFailure
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupExportTest {
    @Test fun aFailedExportDeletesOnlyAFileItLeftBroken() {
        // The picker's new file, still empty: it would pass for a backup.
        assertTrue(deleteAfterFailure(wasEmpty = true, opened = false))
        assertTrue(deleteAfterFailure(wasEmpty = true, opened = true))
        // An old backup the person chose to replace, opened (so emptied) before the failure.
        assertTrue(deleteAfterFailure(wasEmpty = false, opened = true))
        // The same backup when the failure came before it was opened: whole, it stays.
        assertFalse(deleteAfterFailure(wasEmpty = false, opened = false))
    }
}
