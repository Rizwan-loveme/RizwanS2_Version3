package com.srizwan.win11

import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Hold Volume Up to open the Win11 desktop. The key itself is caught in [PowerService]. */
object VolumeShortcut {
    const val PREFS = "app_state"
    const val KEY_ENABLED = "volume_up_desktop"
    const val EXTRA_OPEN_DESKTOP = "open_desktop"
    const val HOLD_MS = 800L

    /** Set while the battery "Allow" dialog is open, so the Accessibility step follows it. */
    @Volatile var setupPending = false

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    fun menuTitle(context: Context): String = when {
        !isEnabled(context) -> "Volume Up hold: Off"
        !PowerService.isEnabled -> "Volume Up hold: Finish setup"
        else -> "Volume Up hold: On"
    }
}

/** Menu tap: turns the shortcut off when it is fully working, otherwise turns it on and runs the setup. */
internal fun MainActivity.toggleVolumeShortcut() {
    if (VolumeShortcut.isEnabled(this) && PowerService.isEnabled) {
        VolumeShortcut.setEnabled(this, false)
        Toast.makeText(this, "Volume Up shortcut is off", Toast.LENGTH_SHORT).show()
        return
    }
    VolumeShortcut.setEnabled(this, true)
    // Step 1: the system "Let app always run in background?" dialog. Step 2 runs from onResume().
    VolumeShortcut.setupPending = true
    if (!askBatteryOptimization()) continueVolumeShortcutSetup()
}

/** Step 2: the Accessibility switch, if it is still off. */
internal fun MainActivity.continueVolumeShortcutSetup() {
    if (!VolumeShortcut.setupPending) return
    VolumeShortcut.setupPending = false
    if (PowerService.isEnabled) {
        Toast.makeText(this, "Hold Volume Up to open the desktop", Toast.LENGTH_LONG).show()
        return
    }
    W11Dialog.Builder(this)
        .setTitle("Enable Volume Up shortcut")
        .setMessage("Turn on \"Win11 Power and Lock\" in Accessibility settings. " +
            "It watches the Volume Up button to open the desktop. It does not read your screen.")
        .setPositiveButton("Open settings") { _, _ ->
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (e: Exception) {
                AppLog.w("VolumeShortcut", "cannot open accessibility settings", e)
            }
        }
        .setNegativeButton("Cancel", null)
        .show()
}
