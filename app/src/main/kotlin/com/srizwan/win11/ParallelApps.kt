package com.srizwan.win11

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.srizwan.win11.Toast
import top.niunaijun.blackbox.BlackBoxCore
import java.util.concurrent.Executors

/**
 * Used by the Settings switch "Black box (default opener)" (Notifications > Apps, see AppControl.kt):
 * a tap in Start opens the app's copy inside BlackBox (user 0). The copy is made the first time.
 */
object ParallelApps {

    private val io = Executors.newSingleThreadExecutor()

    /** [onFail] runs on the main thread when the app could not be started in the black box. */
    fun open(ctx: Context, pkg: String, label: String, onFail: (() -> Unit)? = null): Boolean {
        val appCtx = ctx.applicationContext
        val main = Handler(Looper.getMainLooper())
        fun toast(msg: String) = main.post { Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show() }
        fun fail(msg: String) {
            toast("$label: $msg")
            if (onFail != null) main.post { onFail() }
        }
        io.execute {
            try {
                val core = BlackBoxCore.get()
                if (!core.isInstalled(pkg, 0)) {
                    toast("Preparing $label in the black box...")
                    val result = core.installPackageAsUser(pkg, 0)
                    if (!result.success) {
                        fail(result.msg ?: "install failed")
                        return@execute
                    }
                }
                if (!core.launchApk(pkg, 0)) fail("could not start in the black box")
            } catch (e: Throwable) {
                AppLog.e("ParallelApps", "open $pkg failed", e)
                fail("can't open in the black box")
            }
        }
        return true
    }
}
