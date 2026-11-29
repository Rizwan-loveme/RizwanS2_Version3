package com.srizwan.win11

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.Log
import com.junkfood.seal.SealInit
import com.srizwan.win11.parallel.DaemonSetting
import com.srizwan.win11.parallel.InstallInBoxSetting
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.app.configuration.ClientConfiguration
import java.io.File

/**
 * Starts the BlackBox engine, then logging + crash capture before any Activity / Service / Receiver runs.
 *
 * This class also runs in every virtual-app process (":black", ":p0", ...), so the engine is attached
 * in attachBaseContext (before anything else). Logging and the crash handler are only for the launcher's
 * own process: a crash inside a cloned app must not show this launcher's crash screen.
 *
 * The built-in J2ME app (:j2me, J2ME Loader) runs each Java game in its own process (":midlet"). That process is
 * neither the launcher nor an engine process, so BlackBox is NOT attached there (it would treat the process as a
 * cloned app and hook the system services). It only gets J2ME's own start-up (crash dialog, saved theme).
 *
 * The built-in MAME app (:mame, MAME4droid) runs all its screens in its own process (":mame", see mame/README.md step 4).
 * Like ":midlet" it is neither the launcher nor an engine process, so nothing is started there at all: no BlackBox attach
 * (it would hook the system services of the emulator), no J2ME start-up, no launcher log / crash handler (step 7).
 *
 * Debug / crash capture (CrashLog.kt, CrashActivity.kt): in the launcher process the log and the crash handler start in the FIRST lines of attachBaseContext (before the
 * BlackBox engine and before any content provider), so a crash during start-up is recorded and shown on screen by CrashActivity (own process ":crash", which this class
 * leaves alone completely, like ":mame"). The next start also reports native crashes / ANRs / "never reached the first screen" (CrashLog.checkPreviousRunAsync).
 *
 * The built-in Seal downloader (:seal, package com.junkfood.seal) runs in the launcher's own process: SealInit.init(this) is called at the end of
 * onCreate (launcher process only). Seal has no Application of its own and no second crash handler: the launcher's crash handler covers it.
 */
class App : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Debug step 1: log + crash handler before anything else can fail (launcher process only).
        val launcher = isLauncherProcess()
        if (launcher) {
            try {
                AppLog.init(base)
                AppLog.sessionStart(currentProcessName())
                AppLog.installCrashHandler()
                CrashLog.beginRun(base)
                AppLog.i("BOOT", "attachBaseContext: log + crash handler ready | ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | ABI ${Build.SUPPORTED_ABIS.joinToString()}")
            } catch (e: Throwable) {
                Log.e("App", "early debug init failed", e)
            }
        }
        if (isCrashProcess()) return // the crash screen must not start any engine
        if (isMameProcess()) return // step 7: MAME has no need of the Win11 engines
        if (isMidletProcess()) {
            ru.playsoftware.j2meloader.EmulatorApplication.attachMidletProcess(this)
            return
        }
        // J2ME screens in the launcher process need the Application (Room database, MIDlet list); nothing else happens here.
        stage(launcher, "J2ME attach")
        try {
            ru.playsoftware.j2meloader.EmulatorApplication.attach(this)
        } catch (e: Throwable) {
            Log.e("App", "J2ME attach failed", e)
            if (launcher) AppLog.e("App", "J2ME attach failed", e)
        }
        stage(launcher, "BlackBox attach")
        try {
            BlackBoxCore.get().doAttachBaseContext(base, object : ClientConfiguration() {
                override fun getHostPackageName(): String = base.packageName
                // the "background service" switch on the Parallel screen (read again on every call)
                override fun isEnableDaemonService(): Boolean = DaemonSetting.isEnabled(base)
                // part 31: the "install inside the box" switch on the Parallel screen (read in the cloned app's process)
                override fun isInstallInsideBox(): Boolean = InstallInBoxSetting.isEnabled(base)
                // Never upload logcat to any server.
                override fun getLogSenderChatId(): String = ""
            })
            stage(launcher, "BlackBox attach done")
        } catch (e: Throwable) {
            Log.e("App", "engine attach failed", e)
            if (launcher) AppLog.e("App", "engine attach failed", e)
        }
        // BlackBoxCore replaced the crash handler when its class loaded (and swallows exceptions): ours goes back on top.
        if (launcher) AppLog.installCrashHandler()
    }

    override fun onCreate() {
        super.onCreate()
        if (isCrashProcess() || isMameProcess() || isMidletProcess()) return
        val launcher = isLauncherProcess()
        stage(launcher, "Application.onCreate start")
        try {
            BlackBoxCore.get().doCreate()
            stage(launcher, "BlackBox doCreate done")
        } catch (e: Throwable) {
            Log.e("App", "engine create failed", e)
            if (launcher) AppLog.e("App", "engine create failed", e)
        }
        if (!launcher) return
        AppLog.init(this)
        AppLog.installCrashHandler()
        installLifecycleLog()
        // Debug: how did the previous run end? (native crash / ANR / never reached the first screen) Runs in the background; the report opens as soon as a screen is visible.
        CrashLog.checkPreviousRunAsync(this)
        // Terminal step 9: the terminal screen must know at once whether it is the home screen (Back handling), also after a process restart.
        try { ThemeManager.syncHost(this) } catch (e: Throwable) { AppLog.e("App", "theme sync failed", e) }
        // Terminal step 10: the terminal's `win11` command switches the launcher theme through this.
        try { ThemeManager.registerHostSwitcher() } catch (e: Throwable) { AppLog.e("App", "theme switcher failed", e) }
        // Terminal step 11: the terminal's `pinned` / `builtin` / `files` ... commands and its hidden-apps list use the launcher's lists through this.
        try { TerminalShare.register(this) } catch (e: Throwable) { AppLog.e("App", "terminal share failed", e) }
        AppLog.i("App", "process start | ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        // Seal (:seal, part 4): MMKV, Koin, download folders, notification channels; the yt-dlp engine unpacks in the background.
        // A failure here must never stop the launcher, so it is only logged.
        try {
            SealInit.init(this) { AppLog.e("Seal", "yt-dlp engine init failed", it) }
        } catch (e: Throwable) {
            AppLog.e("App", "Seal init failed", e)
        }
        AppLog.i("BOOT", "Application.onCreate finished")
    }

    /** Breadcrumb in the log (launcher process only; other processes do not write the launcher's log file). */
    private fun stage(launcher: Boolean, msg: String) {
        if (launcher) AppLog.i("BOOT", msg)
    }

    /** Logs every activity lifecycle step (class names only): the log then shows how far the screen got before a crash. The first resumed screen counts as "started fine". */
    private fun installLifecycleLog() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var firstResume = true
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                AppLog.installCrashHandler() // T-UI threads / the engine may have replaced it again
                AppLog.d("Life", "${activity.javaClass.simpleName} created")
            }
            override fun onActivityStarted(activity: Activity) { AppLog.d("Life", "${activity.javaClass.simpleName} started") }
            override fun onActivityResumed(activity: Activity) {
                AppLog.installCrashHandler()
                AppLog.d("Life", "${activity.javaClass.simpleName} resumed")
                CrashLog.uiVisible = true
                if (firstResume) {
                    firstResume = false
                    AppLog.i("BOOT", "first screen on top: ${activity.javaClass.name}")
                    CrashLog.markUiReady(this@App)
                }
                CrashLog.showPendingIfVisible(this@App)
            }
            override fun onActivityPaused(activity: Activity) { CrashLog.uiVisible = false; AppLog.d("Life", "${activity.javaClass.simpleName} paused") }
            override fun onActivityStopped(activity: Activity) { AppLog.d("Life", "${activity.javaClass.simpleName} stopped") }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) { AppLog.d("Life", "${activity.javaClass.simpleName} destroyed") }
        })
    }

    /** true in the crash / debug screen process (process name == package name + ":crash"; CrashActivity has android:process=":crash"). */
    private fun isCrashProcess(): Boolean = currentProcessName() == "$packageName:crash"

    /** true in the J2ME game process (process name == package name + ":midlet"). */
    private fun isMidletProcess(): Boolean = currentProcessName() == "$packageName:midlet"

    /** true in the MAME process (process name == package name + ":mame"; every activity of :mame has android:process=":mame"). */
    private fun isMameProcess(): Boolean = currentProcessName() == "$packageName:mame"

    private fun currentProcessName(): String? = try {
        if (Build.VERSION.SDK_INT >= 28) getProcessName()
        else File("/proc/self/cmdline").readText().trim { it <= ' ' || it == '\u0000' }
    } catch (_: Throwable) { null }

    /** true in the launcher's main process (process name == package name), false in engine / cloned-app processes. */
    private fun isLauncherProcess(): Boolean {
        val name = currentProcessName()
        return name == null || name == packageName
    }
}
