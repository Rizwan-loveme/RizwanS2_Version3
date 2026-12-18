package com.srizwan.win11

import android.content.Intent
import android.os.Build
import android.widget.Toast

// =====================================================================
// Built-in Podroid = the :podroid module (ExTV/Podroid, GPL-2.0-or-later; sources and the prebuilt VM files are fetched at build time,
// see podroid/README.md and NOTICE-Podroid.md). It runs in its own process (":podroid").
// Opened from: the Start menu (section "podroid"), the Home screen icon, the terminal and rizwans2://podroid.
// =====================================================================

private const val PD_LOGT = "Podroid"

/** The name the built-in Podroid app is shown under. */
internal const val PODROID_NAME = "Podroid"

/** Podroid's VM files (QEMU, kernel, rootfs) are AArch64: no entry on other phones. */
internal fun isPodroidSupported(): Boolean = Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

/** Opens Podroid (its own task, its own process). */
internal fun MainActivity.openPodroid() {
    if (!isPodroidSupported()) {
        Toast.makeText(this, "$PODROID_NAME needs a 64-bit ARM phone", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        // by class name: the launcher does not need to compile against Podroid's activity class
        startActivity(
            Intent().setClassName(this, "com.excp.podroid.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Throwable) {
        AppLog.e(PD_LOGT, "cannot open Podroid", e)
        Toast.makeText(this, "$PODROID_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
