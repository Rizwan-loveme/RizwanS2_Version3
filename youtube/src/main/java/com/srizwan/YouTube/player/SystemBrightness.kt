package com.srizwan.YouTube.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Brightness swipes change the phone's own brightness ("Modify system settings" permission). */
object SystemBrightness {

    /**
     * Writes [value] (0..1) to the system and returns the brightness the window must use: -1 (= follow the
     * system) when written, else [value] (this window only). Without the permission its settings page opens once.
     */
    fun apply(context: Context, value: Float): Float {
        if (Settings.System.canWrite(context)) {
            val ok = runCatching {
                val r = context.contentResolver
                // auto brightness would overwrite the chosen value
                Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                Settings.System.putInt(r, Settings.System.SCREEN_BRIGHTNESS, Math.round(value * 255f))
            }.isSuccess
            return if (ok) -1f else value
        }
        val prefs = context.getSharedPreferences("system_brightness", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("asked", false)) {
            prefs.edit().putBoolean("asked", true).apply()
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
                        // NO_USER_ACTION: opening this page must not push the video into the popup
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                )
            }
        }
        return value
    }
}
