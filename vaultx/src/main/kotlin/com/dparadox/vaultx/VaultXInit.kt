// Win11 code (not upstream): start-up of the built-in Vault X module, see vaultx/README.md.
package com.dparadox.vaultx

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import com.dparadox.vaultx.work.Notif
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Does what upstream's VaultXApp.onCreate does, but lazily: the launcher's App is the Application, so nothing of Vault X runs until a Vault X screen,
 * service or provider asks for the ServiceLocator ([sl]) or the launcher calls [init]. Upstream's code reaches the ServiceLocator through
 * `(application as VaultXApp).sl`; prepare-upstream.py turns every such access into `VaultXInit.sl(context)`.
 * Not installed: upstream's CrashLog handler (the launcher has its own; the saved-crash dialog of Vault X still shows native exits of the process).
 */
object VaultXInit {
    @Volatile
    private var locator: ServiceLocator? = null

    @Volatile
    private var loader: ImageLoader? = null

    /** Builds the ServiceLocator once and runs the start-up steps of VaultXApp.onCreate. Safe to call from any thread, any number of times. */
    @JvmStatic
    fun init(app: Application) {
        sl(app)
    }

    /** The one ServiceLocator of the process (upstream: VaultXApp.sl). */
    @JvmStatic
    fun sl(ctx: Context): ServiceLocator {
        locator?.let { return it }
        synchronized(this) {
            locator?.let { return it }
            val app = ctx.applicationContext as Application
            val created = ServiceLocator(app)
            locator = created
            startUp(app, created)
            return created
        }
    }

    /** Coil loader with the video-frame decoder (upstream's VaultXApp is the Coil ImageLoaderFactory; the launcher's Application is not). */
    @JvmStatic
    fun imageLoader(ctx: Context): ImageLoader {
        loader?.let { return it }
        synchronized(this) {
            loader?.let { return it }
            val created = ImageLoader.Builder(ctx.applicationContext)
                .components { add(VideoFrameDecoder.Factory()) }
                .crossfade(true)
                .build()
            loader = created
            return created
        }
    }

    private fun startUp(app: Application, sl: ServiceLocator) {
        // Channels + folders now live in the upload database: copy the old settings once.
        sl.scope.launch(Dispatchers.IO) { runCatching { com.dparadox.vaultx.data.db.BackupTargets.ensureSeeded(sl) } }
        val tdFlag = java.io.File(app.filesDir, "td_starting.flag")
        val tdWiped = java.io.File(app.filesDir, "td_wiped.flag")
        if (tdFlag.exists()) {
            tdFlag.delete()
            if (!tdWiped.exists()) {
                // TDLib aborts ("Wrong version ...") when its saved database was written by another TDLib version.
                java.io.File(app.filesDir, "tdlib").deleteRecursively()
                runCatching { tdWiped.writeText("1") }
                CrashLog.note(app, "TDLib crashed while starting (its saved data was incompatible). The old TDLib data was deleted: open Settings > Telegram and log in again.")
            } else {
                tdWiped.delete()
                CrashLog.note(app, "TDLib crashed again even with fresh data, so Telegram mode was switched back to Bot API.")
                sl.scope.launch(Dispatchers.IO) { runCatching { sl.settings.setTgMode("bot") } }
            }
        }
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(Notif.CH_TRANSFER, "Transfers", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(Notif.CH_SHARE, "Sharing", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(Notif.CH_PLAYBACK, "Music playback", NotificationManager.IMPORTANCE_LOW))
        }
        sl.scope.launch(Dispatchers.IO) {
            runCatching { sl.trash.autoClean() }
            runCatching { sl.db.shareDao().deactivateAll() }
        }
    }
}
