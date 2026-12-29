package com.brumeh.pocketbolts.folders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import com.brumeh.pocketbolts.MainActivity
import com.brumeh.pocketbolts.PocketBoltsApp
import com.brumeh.pocketbolts.R
import com.brumeh.pocketbolts.folders.MoveRunner.Action
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Runs each step of Move my library that writes (copy, switch, going back, deleting the new copy, cancel)
 * in the foreground, with a notification, so Android does not stop it when Bolts is left or the screen is off.
 */
class LibraryMoveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val mover get() = (application as PocketBoltsApp).mover

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.getStringExtra(ACTION)?.let { runCatching { Action.valueOf(it) }.getOrNull() }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.move_title), NotificationManager.IMPORTANCE_LOW))
        // On every start, even one that waits for the step before it: Android ends the app otherwise.
        startForeground(ID, note(action ?: Action.RUN, 0), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        val before = job
        job = scope.launch {
            before?.join()
            if (action != null) {
                var last = -1
                // The work runs in the runner's scope: this service going away does not cut it short.
                mover.launch(action) { p -> if (p != last) { last = p; nm.notify(ID, note(action, p)) } }.join()
            }
            // Only the last start stops the service; its notification goes with it.
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    /** Android 15 ends a data sync service after 6 hours: the copy stops at the next file, as Stop does. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        mover.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // Destroyed with a step still running: the copy stops at the next file and the phase ends as the disk says.
        if (job?.isActive == true) mover.stop()
        scope.cancel()
        super.onDestroy()
    }

    private fun note(action: Action, percent: Int): Notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle(
            when (action) {
                Action.RUN -> getString(R.string.move_notification, percent)
                Action.USE_NEW -> getString(R.string.move_switching)
                Action.BACK -> getString(R.string.move_going_back)
                Action.DELETE_NEW -> getString(R.string.move_deleting_new)
                Action.CANCEL -> getString(R.string.move_cancelling)
                Action.PREPARE_DELETE -> getString(R.string.move_preparing)
                Action.DELETE_OLD -> getString(R.string.move_full_check)
            },
        )
        .apply { if (action == Action.RUN) setProgress(100, percent, false) else setProgress(0, 0, true) }
        .setOngoing(true)
        // As the app's icon: the window already open comes back, not a second one over it.
        .setContentIntent(PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP) ?: Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .build()

    companion object {
        private const val CHANNEL = "library_move"
        private const val ID = 186_1
        private const val ACTION = "action"

        fun start(context: Context, action: Action) {
            context.startForegroundService(Intent(context, LibraryMoveService::class.java).putExtra(ACTION, action.name))
        }
    }
}
