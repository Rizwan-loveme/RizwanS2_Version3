package com.srizwan.win11

import android.content.Intent
import android.widget.Toast

// Built-in Headquarter app = the :headquarter module (itsmebillah/headquarter, Apache-2.0), see headquarter/README.md.
// The module is only in builds that ran headquarter/tools/build-upstream.sh, so its activity is looked up by name.
// Opened from: Start menu, Home screen icon, terminal and rizwans2://headquarter (alias hq).

internal const val HEADQUARTER_NAME = "Headquarter"
private const val HQ_ACTIVITY = "com.headquarter.app.MainActivity"

internal fun isHeadquarterSupported(): Boolean = try {
    Class.forName(HQ_ACTIVITY, false, MainActivity::class.java.classLoader)
    true
} catch (_: Throwable) { false }

internal fun MainActivity.openHeadquarter() {
    if (!isHeadquarterSupported()) {
        Toast.makeText(this, "$HEADQUARTER_NAME is not included in this build", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        startActivity(Intent().setClassName(this, HQ_ACTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Throwable) {
        AppLog.e(HEADQUARTER_NAME, "cannot open Headquarter", e)
        Toast.makeText(this, "$HEADQUARTER_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
