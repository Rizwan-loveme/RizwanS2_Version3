// Win11 code (not upstream): start-up of the built-in Renjana.
package com.fesu.renjana

import android.app.Application

class RenjanaFileProvider : androidx.core.content.FileProvider()

object RenjanaInit {
    /** The launcher's applicationId, set in Renjana's processes. */
    @Volatile
    var hostPackage: String = "com.srizwan.win11"
        private set

    /** ":renjana", ":rj_container" and the guest processes ":rjp0" ... ":rjp9". */
    @JvmStatic
    fun isRenjanaProcess(packageName: String, processName: String?): Boolean =
        processName == "$packageName:renjana" || processName == "$packageName:rj_container" ||
            processName?.startsWith("$packageName:rjp") == true

    @JvmStatic
    fun init(app: Application) {
        hostPackage = app.packageName
        val renjana = RenjanaApplication()
        renjana.attach(app)
        renjana.onCreate()
    }
}
