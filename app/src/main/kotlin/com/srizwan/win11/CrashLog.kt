package com.srizwan.win11

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Debug helper for "the app opens white and closes" (no PC / no adb needed).
 *
 * Everything here is plain Android (no BlackBox, no Seal, no clone code, no app resources), so it also works when those parts are the reason for the crash.
 *
 *  1. App.attachBaseContext starts AppLog + the crash handler FIRST (before the BlackBox engine, before content providers, before Application.onCreate).
 *  2. A Java crash writes last_crash.txt + crash_history.txt and opens [CrashActivity] (own process ":crash", so it still works when the main process is dead).
 *  3. The next start looks at what the system says about the previous run (ApplicationExitInfo on Android 11+, a start marker below that) and at the system log of
 *     this app (logcat of our own UID is readable without any permission). Native crashes (SIGSEGV), ANRs and "died before the first screen" are caught this way.
 *  4. CrashActivity can save everything as ONE text file in Downloads ("Save ALL"), so it can be sent from any other phone / app.
 *
 * Files (Android/data/<package>/files/logs/ or the internal files/logs/ if that is not available):
 *   app.log / app.old.log   normal log (AppLog)
 *   last_crash.txt          the last Java crash (MainActivity shows it once as a dialog, then deletes it)
 *   crash_history.txt       every crash and every "previous run failed" report, newest at the bottom (kept up to 200 KB)
 *   startup_failure.txt     the last "previous run failed" report (native crash, ANR, died before first screen)
 */
object CrashLog {
    private const val TAG = "CrashLog"
    private const val PREFS = "crashlog_state"
    private const val MAX_HISTORY = 200_000

    const val EXTRA_REPORT = "crashlog_report"
    const val EXTRA_TITLE = "crashlog_title"

    fun tsFmt(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    // state of the PREVIOUS run, read once in beginRun()
    @Volatile private var prevStarted = false
    @Volatile private var prevUiOk = false
    @Volatile private var prevJavaCrash = false

    /** true while one of the launcher's own activities is on screen (set from the lifecycle callbacks in App). */
    @Volatile var uiVisible = false

    // ── paths ─────────────────────────────────────────────────────────
    fun logsDir(ctx: Context): File {
        val app = ctx.applicationContext ?: ctx
        var dir: File? = try { app.getExternalFilesDir("logs") } catch (_: Throwable) { null }
        if (dir == null) dir = File(app.filesDir, "logs")
        try { dir.mkdirs() } catch (_: Throwable) {}
        return dir
    }

    private fun prefs(ctx: Context): SharedPreferences = (ctx.applicationContext ?: ctx).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun now(): String = tsFmt().format(Date())

    // ── run markers ───────────────────────────────────────────────────
    /** Called first thing in the launcher process. Remembers how the previous run ended, then marks this run as "started, no screen yet". */
    @Synchronized
    fun beginRun(ctx: Context) {
        try {
            val p = prefs(ctx)
            prevStarted = p.getBoolean("started", false)
            prevUiOk = p.getBoolean("ui_ok", false)
            prevJavaCrash = p.getBoolean("java_crash", false)
            p.edit().putBoolean("started", true).putBoolean("ui_ok", false).putBoolean("java_crash", false)
                .putInt("pid", android.os.Process.myPid()).putLong("start_ts", System.currentTimeMillis()).commit()
        } catch (t: Throwable) {
            android.util.Log.e(TAG, "beginRun failed", t)
        }
    }

    /** First activity of the launcher reached onResume: the start did not die before showing something. */
    fun markUiReady(ctx: Context) {
        try { prefs(ctx).edit().putBoolean("ui_ok", true).apply() } catch (_: Throwable) {}
    }

    private fun markJavaCrash(ctx: Context) {
        try { prefs(ctx).edit().putBoolean("java_crash", true).commit() } catch (_: Throwable) {}
    }

    // ── crash screen ──────────────────────────────────────────────────
    /** Opens [CrashActivity] (process ":crash") with the report. false = could not / must not (crash loop guard), the caller then lets the system handle the crash. */
    fun showCrashScreen(ctx: Context, report: String): Boolean {
        return try {
            markJavaCrash(ctx)
            val p = prefs(ctx)
            val last = p.getLong("last_screen_ts", 0L)
            val t = System.currentTimeMillis()
            if (t - last in 0..1000) return false // crash right after a crash screen: do not loop
            p.edit().putLong("last_screen_ts", t).commit()
            launchScreen(ctx, "App crashed", report)
            true
        } catch (e: Throwable) {
            android.util.Log.e(TAG, "showCrashScreen failed", e)
            false
        }
    }

    private fun launchScreen(ctx: Context, title: String, report: String?) {
        val i = Intent(ctx, CrashActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
        i.putExtra(EXTRA_TITLE, title)
        if (report != null) i.putExtra(EXTRA_REPORT, report.takeLast(40_000))
        ctx.startActivity(i)
    }

    // ── history file ──────────────────────────────────────────────────
    @Synchronized
    fun appendHistory(ctx: Context, text: String) {
        try {
            val f = File(logsDir(ctx), "crash_history.txt")
            if (f.exists() && f.length() > MAX_HISTORY) {
                val keep = f.readText().takeLast(MAX_HISTORY / 2)
                f.writeText(keep)
            }
            f.appendText("\n\n======== ${now()} ========\n$text\n")
        } catch (_: Throwable) {}
    }

    fun readHistory(ctx: Context): String = try {
        val f = File(logsDir(ctx), "crash_history.txt")
        if (f.exists()) f.readText().takeLast(80_000) else ""
    } catch (_: Throwable) { "" }

    fun readFile(ctx: Context, name: String, max: Int = 80_000): String = try {
        val f = File(logsDir(ctx), name)
        if (f.exists()) f.readText().takeLast(max) else ""
    } catch (_: Throwable) { "" }

    fun clearAll(ctx: Context) {
        try {
            logsDir(ctx).listFiles()?.forEach { f ->
                if (f.isFile && (f.name.endsWith(".log") || f.name.endsWith(".txt"))) f.delete()
            }
        } catch (_: Throwable) {}
    }

    // ── previous run check (async, never blocks start-up) ─────────────
    /** Looks at how the previous run ended. Runs on a background thread; a problem is saved and shown as soon as one of our activities is visible. */
    fun checkPreviousRunAsync(app: Context) {
        val t = Thread({
            try {
                val report = buildPreviousRunReport(app)
                if (report != null) {
                    try { File(logsDir(app), "startup_failure.txt").writeText(report) } catch (_: Throwable) {}
                    appendHistory(app, "PREVIOUS RUN PROBLEM\n$report")
                    prefs(app).edit().putBoolean("pending", true).commit()
                    AppLog.w("CrashLog", "previous run problem found, report saved (startup_failure.txt)")
                }
                showPendingIfVisible(app)
            } catch (e: Throwable) {
                AppLog.e("CrashLog", "previous-run check failed", e)
            }
        }, "crashlog-prev")
        t.isDaemon = true
        t.start()
    }

    /** Called when an activity becomes visible, and after the check above. Opens the report screen once. */
    @Synchronized
    fun showPendingIfVisible(ctx: Context) {
        try {
            if (!uiVisible) return
            val p = prefs(ctx)
            if (!p.getBoolean("pending", false)) return
            p.edit().putBoolean("pending", false).putLong("last_screen_ts", System.currentTimeMillis()).commit()
            launchScreen(ctx, "Previous run did not end normally", null)
        } catch (e: Throwable) {
            AppLog.e("CrashLog", "showPendingIfVisible failed", e)
        }
    }

    private fun buildPreviousRunReport(ctx: Context): String? {
        val p = prefs(ctx)
        val lastSeen = p.getLong("exit_seen_ts", 0L)
        val exits = exitRecords(ctx)
        val fresh = exits.filter { it.time > lastSeen && it.process == ctx.packageName }
        val newest = exits.maxOfOrNull { it.time } ?: 0L
        if (newest > lastSeen) p.edit().putLong("exit_seen_ts", newest).commit()

        // Java crashes were already shown by the crash handler; the rest is what the handler can never see.
        val bad = fresh.filter { rec ->
            when (rec.reason) {
                ApplicationExitInfo.REASON_CRASH -> !prevJavaCrash
                ApplicationExitInfo.REASON_CRASH_NATIVE,
                ApplicationExitInfo.REASON_ANR,
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> true
                else -> false
            }
        }
        val diedBeforeUi = Build.VERSION.SDK_INT < 30 && prevStarted && !prevUiOk && !prevJavaCrash
        if (bad.isEmpty() && !diedBeforeUi) return null

        val sb = StringBuilder()
        sb.append(AppLog.deviceInfo()).append("\n\n")
        sb.append("The previous run of the app did not end normally.\n")
        if (diedBeforeUi) sb.append("- It started but never reached the first screen (no Java crash was recorded: native crash, kill, or a failure before the handler).\n")
        for (r in bad) sb.append("- ").append(r.describe()).append('\n')
        sb.append("\n--- system log lines (E/F level, this app, newest at the bottom) ---\n")
        sb.append(interestingLogcat(readLogcat(4000)).ifBlank { "(none found: the system log buffer was probably already overwritten)" })
        sb.append("\n\n--- last app log lines ---\n")
        sb.append(AppLog.readAll().lines().takeLast(120).joinToString("\n"))
        return sb.toString()
    }

    // ── exit info (Android 11+) ───────────────────────────────────────
    class ExitRec(val time: Long, val process: String, val reason: Int, val desc: String, val status: Int, val importance: Int, val pss: Long) {
        fun describe(): String =
            "${CrashLog.tsFmt().format(Date(time))} | process=$process | reason=${reasonName(reason)} | status=$status | importance=$importance | pss=${pss}KB | ${desc.ifBlank { "-" }}"
    }

    fun reasonName(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "CRASH (java)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE (SIGSEGV / abort in a .so)"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED (killed)"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_UNKNOWN -> "UNKNOWN"
        else -> "reason#$r"
    }

    fun exitRecords(ctx: Context): List<ExitRec> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.getHistoricalProcessExitReasons(ctx.packageName, 0, 12).map {
                ExitRec(it.timestamp, it.processName ?: "?", it.reason, it.description ?: "", it.status, it.importance, it.pss)
            }
        } catch (e: Throwable) {
            android.util.Log.e(TAG, "exitRecords failed", e)
            emptyList()
        }
    }

    fun exitInfoText(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 30) return "(process exit history needs Android 11+; this phone has Android ${Build.VERSION.RELEASE})"
        val l = exitRecords(ctx)
        if (l.isEmpty()) return "(no process exit records)"
        return l.joinToString("\n") { it.describe() }
    }

    // ── system log of this app ────────────────────────────────────────
    /** `logcat -d` of our own UID (all our processes, also earlier ones). Needs no permission. Gives up after 6 s. */
    fun readLogcat(lines: Int = 3000): String {
        return try {
            val proc = ProcessBuilder("logcat", "-d", "-v", "threadtime", "-t", lines.toString()).redirectErrorStream(true).start()
            val out = StringBuilder()
            val reader = Thread({
                try {
                    proc.inputStream.bufferedReader().use { r ->
                        var l = r.readLine()
                        while (l != null) { synchronized(out) { out.append(l).append('\n') }; l = r.readLine() }
                    }
                } catch (_: Throwable) {}
            }, "crashlog-logcat")
            reader.isDaemon = true
            reader.start()
            reader.join(6000)
            if (reader.isAlive) { try { proc.destroy() } catch (_: Throwable) {} }
            synchronized(out) { out.toString() }
        } catch (e: Throwable) {
            "(logcat could not be read: $e)"
        }
    }

    /** Keeps only error / fatal lines and native-crash markers of a threadtime logcat dump. */
    fun interestingLogcat(raw: String): String {
        val keep = ArrayList<String>()
        for (line in raw.lineSequence()) {
            if (line.isEmpty()) continue
            if (line.contains("Fatal signal") || line.contains("FATAL EXCEPTION") || line.contains("ANR in ") || line.contains("*** *** ***")) { keep.add(line); continue }
            val parts = line.trim().split(Regex("\\s+"), 6)
            val level = parts.getOrNull(4)
            if (level == "E" || level == "F") keep.add(line)
        }
        return keep.takeLast(400).joinToString("\n")
    }

    // ── export ────────────────────────────────────────────────────────
    /** Everything that helps to find the problem, as one text. Runs logcat: call from a background thread. */
    fun fullBundle(ctx: Context, freshReport: String?): String {
        val sb = StringBuilder()
        sb.append("===== DEVICE =====\n").append(AppLog.deviceInfo()).append("\n\n")
        sb.append("===== CRASH REPORT =====\n")
        val crash = freshReport ?: ""
        sb.append(if (crash.isNotBlank()) crash else "(none given)").append("\n\n")
        val sf = readFile(ctx, "startup_failure.txt")
        if (sf.isNotBlank()) sb.append("===== LAST PREVIOUS-RUN PROBLEM =====\n").append(sf).append("\n\n")
        val hist = readHistory(ctx)
        if (hist.isNotBlank()) sb.append("===== CRASH HISTORY =====\n").append(hist.takeLast(60_000)).append("\n\n")
        sb.append("===== PROCESS EXIT HISTORY =====\n").append(exitInfoText(ctx)).append("\n\n")
        val raw = readLogcat(4000)
        sb.append("===== SYSTEM LOG: errors only =====\n").append(interestingLogcat(raw)).append("\n\n")
        sb.append("===== APP LOG (app.log, last 200 KB) =====\n").append(AppLog.readAll()).append("\n\n")
        sb.append("===== SYSTEM LOG: last 1500 lines =====\n").append(raw.lines().takeLast(1500).joinToString("\n")).append("\n")
        return sb.toString()
    }

    /** Writes a text file into the public Downloads folder. Returns a short message for the user. */
    fun saveToDownloads(ctx: Context, text: String): String {
        val name = "RizwanS2-log-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".txt"
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                    ?: throw IllegalStateException("MediaStore insert returned null")
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: throw IllegalStateException("cannot open output stream")
                "Saved: Downloads/$name"
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                dir.mkdirs()
                File(dir, name).writeText(text, Charsets.UTF_8)
                "Saved: Download/$name"
            }
        } catch (t: Throwable) {
            // fallback: app's own folder (Android/data/<package>/files/logs/)
            try {
                val f = File(logsDir(ctx), name)
                f.writeText(text, Charsets.UTF_8)
                "Downloads failed (${t.message}). Saved: ${f.absolutePath}"
            } catch (t2: Throwable) {
                "Save failed: ${t2.message}"
            }
        }
    }
}
