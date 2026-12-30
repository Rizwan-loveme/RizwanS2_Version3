package com.srizwan.win11

import android.content.Intent
import android.os.Build
import android.widget.Toast

// Built-in Renjana = the :renjana module (josskixg/renjana, Apache-2.0), its own processes. Start menu, terminal, rizwans2://renjana.

internal const val RENJANA_NAME = "Renjana"

/** Renjana needs Android 10 (API 29) and ARM (its Pine hook library). */
internal fun isRenjanaSupported(): Boolean = Build.VERSION.SDK_INT >= 29 && Build.SUPPORTED_ABIS.any { it.startsWith("arm") }

internal fun MainActivity.openRenjana() {
    if (!isRenjanaSupported()) {
        Toast.makeText(this, "$RENJANA_NAME needs Android 10+ on an ARM phone", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        startActivity(Intent().setClassName(this, "com.fesu.renjana.ui.MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Throwable) {
        AppLog.e("Renjana", "cannot open Renjana", e)
        Toast.makeText(this, "$RENJANA_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
