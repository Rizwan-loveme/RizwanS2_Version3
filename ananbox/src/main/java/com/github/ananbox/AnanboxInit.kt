// Win11 code (not upstream): start-up of the built-in Ananbox.
package com.github.ananbox

import android.app.Application
import android.content.Context
import android.os.Build
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.File

object AnanboxInit {

    /** True in Ananbox's process (process name == package name + ":ananbox"). */
    @JvmStatic
    fun isAnanboxProcess(packageName: String, processName: String?): Boolean = processName == "$packageName:ananbox"

    /** Everything of the container lives here: files/ananbox. */
    @JvmStatic
    fun dataDir(context: Context): File = File(context.filesDir, "ananbox").apply { mkdirs() }

    /** Upstream targets SDK 28; the app targets higher, so the hidden ActivityManager reflection needs an exemption. */
    @JvmStatic
    fun init(app: Application) {
        if (Build.VERSION.SDK_INT >= 28) HiddenApiBypass.addHiddenApiExemptions("Landroid/")
    }
}
