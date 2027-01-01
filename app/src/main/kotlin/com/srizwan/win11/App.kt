package com.srizwan.win11

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import com.junkfood.seal.SealInit
import com.snatik.storage.app.StorageStudioInit
import dagger.hilt.android.HiltAndroidApp
import fulguris.FulgurisInit
import me.zhanghai.android.files.app.OpenManagerInit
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
 * The built-in Amaze File Manager (:amaze, package com.amaze.filemanager) needs this class to BE its Application: Amaze casts getApplication() to its AppConfig in many places,
 * so App extends AppConfig (AppConfig -> GlideApplication -> MultiDexApplication -> Application). The patched AppConfig (amaze/tools/prepare-upstream.py) only stores the instance in
 * onCreate and starts its databases / SSH / SMB set-up lazily the first time Amaze is used, and ACRA is not started, so every other process and screen starts as before.
 *
 * The built-in Seal downloader (:seal, package com.junkfood.seal) runs in the launcher's own process: SealInit.init(this) is called at the end of
 * onCreate (launcher process only). Seal has no Application of its own and no second crash handler: the launcher's crash handler covers it.
 *
 * The built-in Fulguris browser (:fulguris, package fulguris) runs in its own processes (":fulguris", ":fulguris_incognito"). It needs this class to be a Hilt
 * application (@HiltAndroidApp). In those processes only Fulguris is started (FulgurisInit): no BlackBox, no J2ME, no launcher log / crash handler.
 *
 * The built-in QuickBall floating ball (:quickball) runs in its own process (":quickball"). Nothing of the launcher is started there.
 *
 * The built-in Podroid (:podroid, a Linux VM) runs in its own process (":podroid"). It needs this class to be the Hilt application; only PodroidInit is started there.
 */
@HiltAndroidApp
class App : com.amaze.filemanager.application.AppConfig() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        if (isMameProcess()) return // step 7: MAME has no need of the Win11 engines
        if (isShizukuProcess()) return // Shizuku user service of OpenManager / Storage Studio: no engines in the shell process
        if (isFulgurisProcess()) return // Fulguris browser: its own process, no engines
        if (isQuickBallProcess()) return // QuickBall: its own process, no engines
        if (isPodroidProcess()) return // Podroid: its own process, no engines
        if (isAnanboxProcess()) return // Ananbox: its own process, no engines
        if (isPocketProcess()) return // AOSP Pocket: its own process, no engines
        if (isRenjanaProcess()) return // Renjana: its own processes, no BlackBox hooks
        if (isHeadquarterProcess()) return // Headquarter: its own process, no engines
        if (isMidletProcess()) {
            ru.playsoftware.j2meloader.EmulatorApplication.attachMidletProcess(this)
            return
        }
        // J2ME screens in the launcher process need the Application (Room database, MIDlet list); nothing else happens here.
        ru.playsoftware.j2meloader.EmulatorApplication.attach(this)
        com.onebitmonochrome.blacksbbox.app.App.attach(this, base)
    }

    override fun onCreate() {
        super.onCreate()
        if (isFulgurisProcess()) {
            try {
                FulgurisInit.init(this)
            } catch (e: Throwable) {
                Log.e("App", "Fulguris init failed", e)
            }
            return
        }
        if (isPodroidProcess()) {
            // Podroid (:podroid): the hidden-API exemption and the extraction of its VM files (what upstream's Application does). Only that runs in its process.
            try {
                com.excp.podroid.PodroidInit.init(this)
            } catch (e: Throwable) {
                Log.e("App", "Podroid init failed", e)
            }
            return
        }
        if (isAnanboxProcess()) {
            try {
                com.github.ananbox.AnanboxInit.init(this)
            } catch (e: Throwable) {
                Log.e("App", "Ananbox init failed", e)
            }
            return
        }
        if (isPocketProcess()) {
            try {
                com.srizwan.pocket.PocketInit.init(this)
            } catch (e: Throwable) {
                Log.e("App", "AOSP Pocket init failed", e)
            }
            return
        }
        if (isRenjanaProcess()) {
            try {
                com.fesu.renjana.RenjanaInit.init(this)
            } catch (e: Throwable) {
                Log.e("App", "Renjana init failed", e)
            }
            return
        }
        if (isHeadquarterProcess()) {
            // a process using WebView next to the main process needs its own data directory
            if (Build.VERSION.SDK_INT >= 28) {
                try { android.webkit.WebView.setDataDirectorySuffix("headquarter") }
                catch (e: Throwable) { Log.e("App", "Headquarter WebView suffix failed", e) }
            }
            return
        }
        if (isMameProcess() || isMidletProcess() || isShizukuProcess() || isQuickBallProcess()) return
        com.onebitmonochrome.blacksbbox.app.App.create()
        if (!isLauncherProcess()) return
        AppLog.init(this)
        AppLog.installCrashHandler()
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
        // Storage Studio (:storagestudio, step 3): Koin module, Coil 3 image loader, privilege manager, app-event log. Must come AFTER SealInit (SealInit starts Koin only if nobody has).
        // API 28+ only (the call returns at once below that). A failure here must never stop the launcher, so it is only logged.
        try {
            StorageStudioInit.init(this)
        } catch (e: Throwable) {
            AppLog.e("App", "Storage Studio init failed", e)
        }
        // Orientation (:orientation): restores the running control, widgets and receivers. A failure must never stop the launcher.
        try {
            net.mm2d.orientation.OrientationInit.init(this)
        } catch (e: Throwable) {
            AppLog.e("App", "Orientation init failed", e)
        }
        // OpenManager (:openmanager): what its AppProvider does upstream (file system providers, settings, themes, notification channels).
        // A failure here must never stop the launcher, so it is only logged.
        try {
            OpenManagerInit.init(this)
        } catch (e: Throwable) {
            AppLog.e("App", "OpenManager init failed", e)
        }
    }

    /** true in the J2ME game process (process name == package name + ":midlet"). */
    private fun isMidletProcess(): Boolean = currentProcessName() == "$packageName:midlet"

    /** true in a Shizuku user-service process (process name == package name + ":shizuku"). */
    private fun isShizukuProcess(): Boolean = currentProcessName() == "$packageName:shizuku"

    /** true in the Fulguris processes (":fulguris", ":fulguris_incognito"). */
    private fun isFulgurisProcess(): Boolean = FulgurisInit.isFulgurisProcess(packageName, currentProcessName())

    /** true in the Podroid process (process name == package name + ":podroid"). */
    private fun isPodroidProcess(): Boolean = com.excp.podroid.PodroidInit.isPodroidProcess(packageName, currentProcessName())

    /** true in the Ananbox process (process name == package name + ":ananbox"). */
    private fun isAnanboxProcess(): Boolean = com.github.ananbox.AnanboxInit.isAnanboxProcess(packageName, currentProcessName())

    /** true in the AOSP Pocket process (process name == package name + ":pocket"). */
    private fun isPocketProcess(): Boolean = com.srizwan.pocket.PocketInit.isPocketProcess(packageName, currentProcessName())

    /** true in Renjana's processes. */
    private fun isRenjanaProcess(): Boolean = com.fesu.renjana.RenjanaInit.isRenjanaProcess(packageName, currentProcessName())

    /** true in the Headquarter process (process name == package name + ":headquarter"). */
    private fun isHeadquarterProcess(): Boolean = currentProcessName() == "$packageName:headquarter"

    /** true in the QuickBall process (process name == package name + ":quickball"). */
    private fun isQuickBallProcess(): Boolean = currentProcessName() == "$packageName:quickball"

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
