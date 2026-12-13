package com.srizwan.win11

import android.content.Intent
import android.widget.Toast

// =====================================================================
// Built-in QuickBall = the :quickball module (chayanforyou/QuickBall, GPL-3.0; sources fetched at build time,
// see quickball/README.md and NOTICE-QuickBall.md). It runs in its own process (":quickball").
// Opened from: the Start menu (section "quickball"), the Home screen icon, the terminal and rizwans2://quickball.
// =====================================================================

private const val QB_LOGT = "QuickBall"

/** The name the built-in QuickBall app is shown under. */
internal const val QUICKBALL_NAME = "Quick Ball"

/** Opens QuickBall's settings screen (the ball itself is switched on there). */
internal fun MainActivity.openQuickBall() {
    try {
        startActivity(
            Intent().setClassName(this, "io.github.chayanforyou.quickball.ui.MainActivity")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Throwable) {
        AppLog.e(QB_LOGT, "cannot open QuickBall", e)
        Toast.makeText(this, "$QUICKBALL_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
