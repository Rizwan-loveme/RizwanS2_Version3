package com.srizwan.win11

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.os.Build
import android.view.accessibility.AccessibilityEvent

/**
 * Tiny accessibility service (no XML config; set up in code) whose only job is to
 * perform the global actions Android allows launchers to trigger:
 * lock screen (API 28+), take screenshot (API 28+) and the system power dialog (API 21+, Android 5.0 and up).
 */
class PowerService : AccessibilityService() {

    companion object {
        @Volatile var instance: PowerService? = null
            private set

        val isEnabled: Boolean get() = instance != null

        fun lock(): Boolean =
            Build.VERSION.SDK_INT >= 28 &&
                instance?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        /** One-tap system screenshot (Android 9+). Needs this accessibility service enabled. */
        fun screenshot(): Boolean =
            Build.VERSION.SDK_INT >= 28 &&
                instance?.performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) == true

        // FIX: GLOBAL_ACTION_POWER_DIALOG exists since Android 5.0 (API 21), not only 12 (API 31).
        fun powerDialog(): Boolean =
            Build.VERSION.SDK_INT >= 21 &&
                instance?.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG) == true
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppLog.i("PowerService", "connected")
        instance = this
        serviceInfo = AccessibilityServiceInfo().apply {
            eventTypes = 0
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        }
    }

    // ── Hold Volume Up → desktop ──
    private val keyHandler = Handler(Looper.getMainLooper())
    private var trackingVolumeUp = false
    private var longPressDone = false
    private val openDesktop = Runnable {
        longPressDone = true
        try {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(VolumeShortcut.EXTRA_OPEN_DESKTOP, true)
            )
        } catch (e: Exception) {
            AppLog.w("PowerService", "cannot open desktop", e)
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_VOLUME_UP) return false
        val audio = getSystemService(AudioManager::class.java) ?: return false

        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount > 0) return trackingVolumeUp
            // Leave the key alone when off, with the screen off, or while ringing / in a call.
            val screenOn = getSystemService(PowerManager::class.java)?.isInteractive == true
            if (!VolumeShortcut.isEnabled(this) || !screenOn || audio.mode != AudioManager.MODE_NORMAL) return false
            trackingVolumeUp = true
            longPressDone = false
            keyHandler.postDelayed(openDesktop, VolumeShortcut.HOLD_MS)
            return true
        }

        if (!trackingVolumeUp) return false
        trackingVolumeUp = false
        keyHandler.removeCallbacks(openDesktop)
        // Short press: raise the volume as usual.
        if (!longPressDone && !event.isCanceled) {
            audio.adjustSuggestedStreamVolume(
                AudioManager.ADJUST_RAISE, AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI
            )
        }
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        keyHandler.removeCallbacks(openDesktop)
        instance = null
        super.onDestroy()
    }
}
