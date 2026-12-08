package com.brumeh.pocketbolts.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After this app was replaced by an update: the updater cleans up and reopens it if the update started here. */
class ReplacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        (context.applicationContext as? com.brumeh.pocketbolts.PocketBoltsApp)?.updater?.onReplaced()
    }
}
