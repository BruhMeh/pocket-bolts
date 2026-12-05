package com.brumeh.retrosetup

import android.app.Application
import com.brumeh.retrosetup.retroarch.RetroArch
import com.brumeh.retrosetup.shell.ShellManager
import com.brumeh.retrosetup.shell.ShizukuInstaller

/** Manual DI: one instance of each service for the whole app. */
class RetroSetupApp : Application() {
    lateinit var shell: ShellManager
        private set
    lateinit var shizukuInstaller: ShizukuInstaller
        private set
    lateinit var retroArch: RetroArch
        private set

    override fun onCreate() {
        super.onCreate()
        shell = ShellManager(this)
        shizukuInstaller = ShizukuInstaller(this, shell)
        retroArch = RetroArch(this, shell)
    }
}
