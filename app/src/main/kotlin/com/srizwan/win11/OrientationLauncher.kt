package com.srizwan.win11

import android.content.Intent
import android.widget.Toast

// Built-in Orientation = the :orientation module (OHMAE Ryosuke, MIT), see NOTICE-Orientation.md.
// Opened from: the Start menu / Home screen (section "orientation"), the terminal and rizwans2://orientation.

/** The name the built-in Orientation app is shown under. */
internal const val ORIENTATION_NAME = "Orientation"

internal fun MainActivity.openOrientation() {
    try {
        startActivity(
            Intent(this, net.mm2d.orientation.view.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Throwable) {
        AppLog.e("Orientation", "cannot open Orientation", e)
        Toast.makeText(this, "$ORIENTATION_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
