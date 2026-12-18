// Win11 code (not upstream): start-up of the built-in Podroid.
package com.excp.podroid

import android.app.Application

/**
 * Podroid runs in its own process (":podroid"). Upstream's Application (PodroidApplication: hidden-API exemption, extraction of the QEMU / kernel /
 * initrd / rootfs assets) is a plain object here; the launcher's App calls [init] in that process, from its onCreate.
 */
object PodroidInit {

    /** True in Podroid's process (process name == package name + ":podroid"). */
    @JvmStatic
    fun isPodroidProcess(packageName: String, processName: String?): Boolean = processName == "$packageName:podroid"

    @JvmStatic
    fun init(app: Application) {
        val podroid = PodroidApplication()
        podroid.attach(app)
        podroid.onCreate()
    }
}
