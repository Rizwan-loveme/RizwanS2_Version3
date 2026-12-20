package com.srizwan.win11

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.srizwan.chooser.data.ChooserFileProvider
import java.io.File

/**
 * APK install for the Files app: straight to the system package installer, no "Open with" sheet, no Intent.createChooser
 * and no OEM resolver (TranResolver / ResolverActivity).
 *
 *  1. The file is checked ([PackageManager.getPackageArchiveInfo]); a broken / non-APK file gets a toast and nothing starts.
 *  2. "Install unknown apps" for this app is checked ([PackageManager.canRequestPackageInstalls]). When it is off, a dialog sends the user to the
 *     system page of THIS app; when the user comes back the install continues by itself (one-shot lifecycle callback).
 *  3. Main path: a [PackageInstaller] session. The APK is written into the session and committed; the system answers with
 *     STATUS_PENDING_USER_ACTION and its own install confirmation screen is started. No intent resolution is involved at all.
 *  4. Fallback (only when the session could not be created / written): an explicit `ACTION_INSTALL_PACKAGE` to the system installer
 *     component found with queryIntentActivities (system app first). Never a chooser.
 */
object ApkInstaller {

    private const val APK_MIME = "application/vnd.android.package-archive"

    /** An install waiting for the "Install unknown apps" switch. One at a time. */
    private var pending: File? = null
    private var resumeHook: Application.ActivityLifecycleCallbacks? = null

    fun isApk(name: String): Boolean = name.endsWith(".apk", ignoreCase = true)

    /** True for a file name ending in .apk or for the APK mime type (a download can be saved without the extension). */
    fun isApk(name: String, mime: String?): Boolean = isApk(name) || APK_MIME.equals(mime?.trim(), ignoreCase = true)

    /**
     * Install from a download: [path] (a real file path, when the download has one) is used as it is; otherwise the content behind [uri]
     * (MediaStore / SAF) is copied to the app cache first (off the main thread) and installed from there.
     */
    fun installDownload(activity: Activity, uri: Uri?, path: String?, fileName: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        val real = path?.takeIf { it.startsWith("/") }?.let { File(it) }?.takeIf { it.isFile && it.canRead() }
        if (real != null) { install(activity, real); return }
        if (uri == null) { toast(activity, "File not available"); return }
        if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null && f.isFile) { install(activity, f); return }
        }
        Thread {
            val copy = try {
                val dir = File(activity.cacheDir, "apk_install").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }          // earlier copies are not needed any more
                val safe = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app" }
                val out = File(dir, if (isApk(safe)) safe else "$safe.apk")
                val input = activity.contentResolver.openInputStream(uri) ?: throw java.io.FileNotFoundException(uri.toString())
                input.use { i -> out.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
                out
            } catch (e: Exception) {
                AppLog.e("ApkInstaller", "download could not be read", e)
                null
            }
            activity.runOnUiThread {
                if (copy == null) toast(activity, "File not available") else install(activity, copy)
            }
        }.start()
    }

    fun install(activity: Activity, file: File) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (!file.isFile || !file.canRead()) {
            toast(activity, "File not available")
            return
        }
        val info = try {
            @Suppress("DEPRECATION")
            activity.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        } catch (e: Exception) { null }
        if (info == null) {
            toast(activity, "Not a valid APK file")
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            askUnknownSources(activity, file)
            return
        }
        startInstall(activity, file)
    }

    // ── "Install unknown apps" ───────────────────────────────────────────────

    private fun askUnknownSources(activity: Activity, file: File) {
        W11Dialog.Builder(activity)
            .setTitle("Allow install")
            .setMessage("To install ${file.name}, allow this app to install apps. Turn the switch on, then come back.")
            .setPositiveButton("Settings") { _, _ ->
                pending = file
                watchForReturn(activity)
                try {
                    activity.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName))
                    )
                } catch (e: Exception) {
                    clearPending(activity)
                    toast(activity, "Cannot open the install permission page")
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /** One-shot: the first time an activity of this app is resumed after the settings page, the waiting install is started (or dropped). */
    private fun watchForReturn(activity: Activity) {
        val app = activity.application
        resumeHook?.let { app.unregisterActivityLifecycleCallbacks(it) }
        var leftApp = false
        val hook = object : Application.ActivityLifecycleCallbacks {
            override fun onActivityPaused(a: Activity) { leftApp = true }
            override fun onActivityResumed(a: Activity) {
                if (!leftApp) return                      // the resume of the dialog / activity that started the settings page
                app.unregisterActivityLifecycleCallbacks(this)
                resumeHook = null
                val f = pending
                pending = null
                if (f == null || a.isFinishing || a.isDestroyed) return
                if (Build.VERSION.SDK_INT < 26 || a.packageManager.canRequestPackageInstalls()) startInstall(a, f)
                else toast(a, "Install permission not allowed")
            }
            override fun onActivityCreated(a: Activity, s: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, s: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        }
        resumeHook = hook
        app.registerActivityLifecycleCallbacks(hook)
    }

    private fun clearPending(activity: Activity) {
        pending = null
        resumeHook?.let { activity.application.unregisterActivityLifecycleCallbacks(it) }
        resumeHook = null
    }

    // ── install ──────────────────────────────────────────────────────────────

    private fun startInstall(activity: Activity, file: File) {
        val app = activity.applicationContext
        Thread {
            val ok = try {
                commitSession(activity, app, file)
                true
            } catch (e: Exception) {
                AppLog.e("ApkInstaller", "session install failed, using the system installer intent", e)
                false
            }
            if (!ok) activity.runOnUiThread { systemInstallerIntent(activity, file) }
        }.start()
    }

    private fun commitSession(activity: Activity, app: Context, file: File) {
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        val action = app.packageName + ".APK_INSTALL_RESULT." + id
        try {
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite("base.apk", 0, file.length()).use { out ->
                        input.copyTo(out, 64 * 1024)
                        session.fsync(out)
                    }
                }
                val receiver = ResultReceiver(activity, app)
                ContextCompat.registerReceiver(app, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(app, id, Intent(action).setPackage(app.packageName), flags)
                try {
                    session.commit(pi.intentSender)
                } catch (e: Exception) {
                    try { app.unregisterReceiver(receiver) } catch (_: Exception) { }
                    throw e
                }
            }
        } catch (e: Exception) {
            try { installer.abandonSession(id) } catch (_: Exception) { }
            throw e
        }
    }

    /** Receives the session result: starts the system confirmation screen, reports success / failure, then removes itself. */
    private class ResultReceiver(private val activity: Activity, private val app: Context) : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33)
                        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    if (confirm == null) { finish("Install failed"); return }
                    try {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        if (!activity.isFinishing && !activity.isDestroyed) activity.startActivity(confirm)
                        else app.startActivity(confirm)
                    } catch (e: Exception) {
                        AppLog.e("ApkInstaller", "confirm screen could not be started", e)
                        finish("Install failed")
                    }
                    // stay registered: the final status (success / failure / user cancelled) comes next
                }
                PackageInstaller.STATUS_SUCCESS -> finish("Installed")
                PackageInstaller.STATUS_FAILURE_ABORTED -> finish(null)      // the user pressed Cancel: nothing to report
                else -> {
                    val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    finish(if (msg.isNullOrBlank()) "Install failed" else "Install failed: $msg")
                }
            }
        }

        private fun finish(message: String?) {
            try { app.unregisterReceiver(this) } catch (_: Exception) { }
            if (message != null) toast(app, message)
        }
    }

    // ── fallback: explicit system installer component (never a chooser) ──────

    private fun systemInstallerIntent(activity: Activity, file: File) {
        if (activity.isFinishing || activity.isDestroyed) return
        try {
            val uri = ChooserFileProvider.uriFor(activity, file)
            val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                setDataAndType(uri, APK_MIME)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, false)
                putExtra(Intent.EXTRA_RETURN_RESULT, false)
            }
            val target = systemInstaller(activity, intent)
            if (target != null) intent.component = target
            activity.startActivity(intent)
        } catch (e: Exception) {
            AppLog.e("ApkInstaller", "system installer could not be started", e)
            toast(activity, "Cannot start the installer")
        }
    }

    /** The system package installer that handles [intent]: a system app (not this app) first; null = let the system pick its one default. */
    private fun systemInstaller(ctx: Context, intent: Intent): ComponentName? {
        val list = try {
            ctx.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        } catch (e: Exception) { emptyList() }
        val system = list.firstOrNull {
            val ai = it.activityInfo
            ai != null && ai.packageName != ctx.packageName && ai.exported &&
                (ai.applicationInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0 &&
                !ai.name.contains("Resolver", ignoreCase = true)
        }?.activityInfo ?: return null
        return ComponentName(system.packageName, system.name)
    }

    private fun toast(ctx: Context, msg: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }
    }
}
