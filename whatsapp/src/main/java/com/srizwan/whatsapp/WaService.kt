package com.srizwan.whatsapp

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service that keeps the WhatsApp Web page (held by [WaWeb]) alive while the screen is closed, so the page can keep its connection
 * and hand message notifications to Android. Stopped from the notice's "Exit" button or the menu's "Exit".
 */
class WaService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_EXIT) {
            WaWeb.destroy()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            WaNotifier.ensureChannels(this)
            ServiceCompat.startForeground(
                this, WaNotifier.SERVICE_ID, WaNotifier.serviceNotification(this),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
            )
            // The page lives in the process; make sure it exists (it loads web.whatsapp.com when created).
            WaWeb.obtain(applicationContext)
        } catch (e: Throwable) {
            // Starting a foreground service can be refused (app in the background on some phones): nothing else to do.
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    private fun stopForegroundCompat() {
        try { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) } catch (_: Throwable) {}
    }

    companion object {
        const val ACTION_EXIT = "com.srizwan.whatsapp.EXIT"

        @Volatile
        var running = false
            private set

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, WaService::class.java))
            } catch (_: Throwable) {
            }
        }

        fun stop(ctx: Context) {
            try { ctx.stopService(Intent(ctx, WaService::class.java)) } catch (_: Throwable) {}
        }
    }
}
