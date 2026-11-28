package com.srizwan.win11

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast

// =====================================================================
// Clone App = the :clonelib module (decompiled com.pengyou.cloneapp, classes / res / assets / native libraries from the CloneApp repo, see docs/CLONELIB.md).
// Opened from: Start menu > user menu > "Clone App" (Win11Shell.showUserMenu, between Settings and Launcher theme). It is a menu item, not a theme card.
// The entry screen is started with an EXPLICIT intent built from a class NAME (no compile-time reference), so :app still builds when :clonelib is empty,
// and the menu item is only shown when the merged manifest really contains the activity (isCloneAppAvailable).
// The clone's own Application class (com.bly.chaosapp.application.BLYApplication) does NOT run: this app keeps its own App.kt. If the clone screen closes at once,
// read the log (AppLog / DebugLogActivity) first: a missing initialisation of that class is the most likely reason.
// =====================================================================

private const val CLONE_LOGT = "CloneApp"

/** The name shown in the UI. */
internal const val CLONE_NAME = "Clone App"

/** Real entry screen of the original app (the 10 disguise aliases in its manifest point to this activity). */
private const val CLONE_ENTRY = "com.pengyou.cloneapp.SplashActivity"

/** True when the merged manifest of this build contains the clone's entry activity (the CloneApp repo was checked out and merged). */
internal fun isCloneAppAvailable(ctx: Context): Boolean = try {
    ctx.packageManager.getActivityInfo(ComponentName(ctx.packageName, CLONE_ENTRY), 0)
    true
} catch (_: PackageManager.NameNotFoundException) {
    false
} catch (_: Throwable) {
    false
}

/** Opens the clone app's start screen in its own task. A short toast says why when it cannot start. */
internal fun Context.openCloneApp() {
    try {
        startActivity(
            Intent().setClassName(packageName, CLONE_ENTRY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Throwable) {
        AppLog.e(CLONE_LOGT, "cannot open $CLONE_ENTRY", e)
        Toast.makeText(applicationContext, "$CLONE_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
