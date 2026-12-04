package com.srizwan.win11

import android.content.Intent
import android.widget.Toast
import com.snatik.storage.app.StorageStudioInit

// =====================================================================
// Built-in Storage Studio app = the :storagestudio module (android-storage by sromku, package com.snatik.storage.app, Apache-2.0; sources fetched at build time,
// see storagestudio/README.md and NOTICE-StorageStudio.md).
// Opened from: the Start menu (section "storagestudio"), the Home screen icon and the deep link rizwans2://storagestudio (alias rizwans2://studio).
// It needs Android 9 (API 28): below that there is no Start menu entry, and a deep link / terminal command shows a short message.
// Its MainActivity is singleTop and has no intent filter for the launcher (only the Dropbox sign-in redirect), so nothing else can reach it by accident.
// =====================================================================

private const val STUDIO_LOGT = "StorageStudio"

/** The name the built-in Storage Studio app is shown under (Start menu, Home screen, terminal, toasts). */
internal const val STUDIO_NAME = "Storage Studio"

/** True when this phone can run Storage Studio (Android 9 / API 28 or newer, the minSdk of the module). */
internal fun isStorageStudioSupported(): Boolean = StorageStudioInit.isSupported

/** Opens Storage Studio (its own home screen). Starts it first if the launcher's start-up did not (idempotent). Below API 28 only a short message. */
internal fun MainActivity.openStorageStudio() {
    if (!isStorageStudioSupported()) {
        Toast.makeText(this, "$STUDIO_NAME needs Android 9 or newer", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        StorageStudioInit.init(application)
        startActivity(Intent(this, com.snatik.storage.app.MainActivity::class.java))
    } catch (e: Throwable) {
        AppLog.e(STUDIO_LOGT, "cannot open Storage Studio", e)
        Toast.makeText(this, "$STUDIO_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
