package com.srizwan.win11

import android.content.Intent
import android.os.Environment
import android.widget.Toast
import java.io.File

// =====================================================================
// Built-in Amaze app = the :amaze module (Amaze File Manager, package com.amaze.filemanager, GPL-3.0-or-later; sources fetched at build time, see amaze/README.md).
// Opened from: the Start menu (section "amaze"), the Home screen icon and the deep link rizwans2://amaze (optional ?path=<folder on the shared storage>).
// It is a second, full-featured file manager next to the launcher's own "Files" screen: tabs, root, FTP server, SMB / SFTP, archives, encryption, trash bin.
// Amaze's MainActivity is singleInstance (its own task, like PPSSPP) and reads the folder to show from the "path" extra of the intent.
// =====================================================================

private const val AMAZE_LOGT = "Amaze"

/** Opens Amaze File Manager, in [path] when it is an existing folder on the shared storage (otherwise at its own start folder). */
internal fun MainActivity.openAmaze(path: String? = null) {
    try {
        val intent = Intent(this, com.amaze.filemanager.ui.activities.MainActivity::class.java)
        amazeSafeFolder(path)?.let { intent.putExtra("path", it) }
        startActivity(intent)
    } catch (e: Throwable) {
        AppLog.e(AMAZE_LOGT, "cannot open Amaze File Manager", e)
        Toast.makeText(this, "Amaze error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

/** Same rule as rizwans2://files?path=: only an existing folder inside the shared storage. null = open at Amaze's own start folder. */
internal fun amazeSafeFolder(path: String?): String? {
    if (path.isNullOrBlank()) return null
    return try {
        val dir = File(path)
        val root = Environment.getExternalStorageDirectory().canonicalPath
        if (dir.isDirectory && dir.canonicalPath.startsWith(root)) dir.canonicalPath else null
    } catch (_: Throwable) { null }
}
