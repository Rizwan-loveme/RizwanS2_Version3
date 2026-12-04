package com.srizwan.win11

import android.content.Intent
import android.widget.Toast
import me.zhanghai.android.files.app.OpenManagerInit

// =====================================================================
// Built-in OpenManager app = the :openmanager module (uamo11/OpenManager, package me.zhanghai.android.files, GPL-3.0; sources fetched at build time,
// see openmanager/README.md and NOTICE-OpenManager.md).
// Opened from: the Start menu (section "openmanager"), the Home screen icon, the terminal and the deep link rizwans2://openmanager.
// =====================================================================

private const val OM_LOGT = "OpenManager"

/** The name the built-in OpenManager app is shown under (Start menu, Home screen, terminal, toasts). */
internal const val OPENMANAGER_NAME = "OpenManager"

/** Opens OpenManager's dual-pane explorer. Starts the module first if the launcher's start-up did not (idempotent). */
internal fun MainActivity.openOpenManager() {
    try {
        OpenManagerInit.init(application)
        startActivity(Intent(this, me.zhanghai.android.files.filelist.FileListActivity::class.java))
    } catch (e: Throwable) {
        AppLog.e(OM_LOGT, "cannot open OpenManager", e)
        Toast.makeText(this, "$OPENMANAGER_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
