package com.srizwan.win11

import android.content.Intent
import android.os.Build
import android.widget.Toast

// Built-in AOSP Pocket = the :aosppocket module (Android guest, see aosppocket/README.md and NOTICE-AOSPPocket.md). Own process ":pocket".
// Opened from: the Start menu (section "aosppocket"), the Home screen icon, the terminal and rizwans2://aosppocket.

private const val AP_LOGT = "AospPocket"

/** The name the built-in AOSP Pocket app is shown under. */
internal const val AOSPPOCKET_NAME = "AOSP Pocket"

/** Upstream needs Android 9+; the libraries are arm64 only. */
internal fun isAospPocketSupported(): Boolean =
    Build.VERSION.SDK_INT >= 28 &&
        Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

/** Opens Pocket Manager (its own task, its own process). */
internal fun MainActivity.openAospPocket() {
    if (!isAospPocketSupported()) {
        Toast.makeText(this, "$AOSPPOCKET_NAME needs a 64-bit ARM phone with Android 9+", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        startActivity(
            Intent().setClassName(this, "dev.kreijstal.aosppocket.runtime.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Throwable) {
        AppLog.e(AP_LOGT, "cannot open AOSP Pocket", e)
        Toast.makeText(this, "$AOSPPOCKET_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
