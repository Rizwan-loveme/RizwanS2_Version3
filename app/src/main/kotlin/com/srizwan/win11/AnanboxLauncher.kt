package com.srizwan.win11

import android.content.Intent
import android.os.Build
import android.widget.Toast

// Built-in Ananbox = the :ananbox module (Android container, see ananbox/README.md and NOTICE-Ananbox.md). Own process ":ananbox".
// Opened from: the Start menu (section "ananbox"), the Home screen icon, the terminal and rizwans2://ananbox.

private const val AN_LOGT = "Ananbox"

/** The name the built-in Ananbox app is shown under. */
internal const val ANANBOX_NAME = "Ananbox"

/** Upstream supports Android 11+; the module and its bundled ROM are arm64 only. */
internal fun isAnanboxSupported(): Boolean =
    Build.VERSION.SDK_INT >= 30 &&
        Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

/** Opens Ananbox (its own task, its own process). */
internal fun MainActivity.openAnanbox() {
    if (!isAnanboxSupported()) {
        Toast.makeText(this, "$ANANBOX_NAME needs a 64-bit ARM phone with Android 11+", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        startActivity(
            Intent().setClassName(this, "com.github.ananbox.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Throwable) {
        AppLog.e(AN_LOGT, "cannot open Ananbox", e)
        Toast.makeText(this, "$ANANBOX_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
