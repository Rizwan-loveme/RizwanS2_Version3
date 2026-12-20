package com.srizwan.whatsapp

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After the phone boots: start the background service when the user switched "Start after phone restart" on. */
class WaBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val a = intent?.action ?: return
        if (a != Intent.ACTION_BOOT_COMPLETED && !a.endsWith("QUICKBOOT_POWERON")) return
        if (WaPrefs.keepAlive(context) && WaPrefs.startOnBoot(context)) WaService.start(context)
    }
}
