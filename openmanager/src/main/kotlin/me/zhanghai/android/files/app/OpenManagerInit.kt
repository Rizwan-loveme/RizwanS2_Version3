// Win11 code (not upstream): start-up of the built-in OpenManager module, see openmanager/README.md.
package me.zhanghai.android.files.app

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.util.Log

/** OpenManager's own settings file, so that no key collides with the launcher's or Amaze's default preferences. */
object OpenManagerPrefs {
    @JvmStatic
    fun get(context: Context): SharedPreferences =
        context.getSharedPreferences("${context.packageName}_openmanager", Context.MODE_PRIVATE)
}

/**
 * Does what upstream's AppProvider does at process start, called from the launcher's App.onCreate (launcher process only).
 * Every step is guarded: a failure only costs that feature of OpenManager, never the launcher.
 */
object OpenManagerInit {
    private const val TAG = "OpenManagerInit"
    private var initialized = false
    private var firstScreenDone = false

    @JvmStatic
    @Synchronized
    fun init(app: Application) {
        if (initialized) return
        initialized = true
        attachOpenManagerApplication(app)
        CrashHandler.attach(app)
        appInitializers.forEach { initializer ->
            try {
                initializer()
            } catch (e: Throwable) {
                Log.e(TAG, "start-up step failed", e)
            }
        }
    }

    /** Called by AppActivity before the first OpenManager screen is attached. */
    internal fun onFirstScreen() {
        if (!initialized || firstScreenDone) return
        firstScreenDone = true
        try {
            runOpenManagerFirstScreenInitializers()
        } catch (e: Throwable) {
            Log.e(TAG, "first-screen start-up failed", e)
        }
    }
}
