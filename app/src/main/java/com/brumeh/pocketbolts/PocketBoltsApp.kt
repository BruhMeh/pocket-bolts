package com.brumeh.pocketbolts

import android.app.Application
import com.brumeh.pocketbolts.retroarch.RetroArch
import com.brumeh.pocketbolts.shell.ShellManager
import com.brumeh.pocketbolts.shell.ShizukuInstaller

/** Manual DI: one instance of each service for the whole app. */
class PocketBoltsApp : Application() {
    lateinit var shell: ShellManager
        private set
    lateinit var shizukuInstaller: ShizukuInstaller
        private set
    lateinit var retroArch: RetroArch
        private set
    lateinit var updater: com.brumeh.pocketbolts.update.AppUpdater
        private set
    /** Move my library: shared by its page and its foreground service. */
    val mover by lazy { com.brumeh.pocketbolts.folders.MoveRunner(this) }

    override fun onCreate() {
        super.onCreate()
        shell = ShellManager(this)
        shizukuInstaller = ShizukuInstaller(this, shell)
        retroArch = RetroArch(this, shell)
        updater = com.brumeh.pocketbolts.update.AppUpdater(this, shell)
        // Before anything can install: an APK still here is a leftover.
        kotlin.concurrent.thread { retroArch.clearStagedApks() }
    }
}
