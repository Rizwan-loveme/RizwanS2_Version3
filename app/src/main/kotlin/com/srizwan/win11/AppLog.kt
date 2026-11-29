package com.srizwan.win11

import android.content.Context
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * App-wide logger (debug helper).
 *
 * - Writes to Logcat AND to a file: Android/data/<pkg>/files/logs/app.log
 *   (so the log can be read on the phone itself, no PC / second device needed).
 * - Keeps the last lines in memory too (works even if the file cannot be written).
 * - Installs a crash handler: any uncaught exception is saved to last_crash.txt and the
 *   next app start shows it on screen (see MainActivity.showLastCrashIfAny).
 * - Open the viewer from: Quick Settings -> Debug log tile (or the crash dialog).
 */
object AppLog {
    private const val TAG = "Win11"
    private const val MAX_FILE_BYTES = 512 * 1024L
    private const val MAX_MEMORY_LINES = 600

    private val memory = ArrayDeque<String>()
    private var logFile: File? = null
    private var crashFile: File? = null
    private var started = false
    private var appCtx: Context? = null
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun init(ctx: Context) {
        if (started) return
        started = true
        try {
            val app = ctx.applicationContext ?: ctx
            appCtx = app
            val dir = CrashLog.logsDir(app)
            logFile = File(dir, "app.log")
            crashFile = File(dir, "last_crash.txt")
        } catch (t: Throwable) {
            Log.e(TAG, "AppLog.init failed (memory-only logging)", t)
        }
    }

    // ── public logging API ───────────────────────────────────────────
    fun d(tag: String, msg: String) = write("D", tag, msg, null)
    fun i(tag: String, msg: String) = write("I", tag, msg, null)
    fun w(tag: String, msg: String, t: Throwable? = null) = write("W", tag, msg, t)
    fun e(tag: String, msg: String, t: Throwable? = null) = write("E", tag, msg, t)

    @Synchronized
    private fun write(level: String, tag: String, msg: String, t: Throwable?) {
        try {
            when (level) {
                "D" -> Log.d("$TAG/$tag", msg)
                "I" -> Log.i("$TAG/$tag", msg)
                "W" -> Log.w("$TAG/$tag", msg, t)
                else -> Log.e("$TAG/$tag", msg, t)
            }
            val sb = StringBuilder()
            sb.append(fmt.format(Date())).append(' ').append(level).append('/').append(tag).append(": ").append(msg)
            if (t != null) sb.append('\n').append(stack(t))
            val line = sb.toString()
            memory.addLast(line)
            while (memory.size > MAX_MEMORY_LINES) memory.removeFirst()
            val f = logFile
            if (f != null) {
                if (f.length() > MAX_FILE_BYTES) {
                    val old = File(f.parentFile, "app.old.log")
                    old.delete()
                    f.renameTo(old)
                }
                f.appendText(line + "\n")
            }
        } catch (_: Throwable) {
            // logging must never crash the app
        }
    }

    fun stack(t: Throwable): String {
        val sw = StringWriter()
        t.printStackTrace(PrintWriter(sw))
        return sw.toString()
    }

    fun deviceInfo(): String {
        val c = appCtx
        val app = try {
            if (c != null) {
                val pi = c.packageManager.getPackageInfo(c.packageName, 0)
                "${c.packageName} ${pi.versionName}"
            } else "?"
        } catch (_: Throwable) { "?" }
        val rt = Runtime.getRuntime()
        return "App: $app\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "ABI: ${Build.SUPPORTED_ABIS.joinToString()}\n" +
            "Heap: used ${(rt.totalMemory() - rt.freeMemory()) / 1048576} MB / max ${rt.maxMemory() / 1048576} MB\n" +
            "Time: ${Date()}"
    }

    /** Whole log (file + memory fallback), newest at the bottom. */
    @Synchronized
    fun readAll(): String {
        val f = logFile
        val fromFile = try {
            if (f != null && f.exists()) {
                val text = f.readText()
                if (text.length > 200_000) text.takeLast(200_000) else text
            } else ""
        } catch (_: Throwable) { "" }
        return if (fromFile.isNotEmpty()) fromFile else memory.joinToString("\n")
    }

    @Synchronized
    fun clear() {
        memory.clear()
        try { logFile?.delete() } catch (_: Throwable) {}
    }

    fun logPath(): String = logFile?.absolutePath ?: "(memory only)"

    /** Writes a separator line: one per process start, so the log shows where each run begins. */
    fun sessionStart(processName: String?) {
        write("I", "BOOT", "================ NEW SESSION pid=${Process.myPid()} process=${processName ?: "?"} ================", null)
    }

    // ── crash handling ───────────────────────────────────────────────
    // WHY this can be called again and again: the BlackBox engine (:Bcore, BlackBoxCore static initialiser: SimpleCrashFix, StackTraceFilter, NativeCrashPrevention,
    // CrashMonitor) replaces the default uncaught-exception handler at class-load time and SWALLOWS many exceptions (the process then stays alive with a dead main thread:
    // white screen, no log). The T-UI terminal (StoppableThread) replaces it too. So the handler is re-asserted after the engine is attached / created and on every activity
    // start (App.kt). Whatever was installed before becomes the delegate for exceptions of non-main threads.
    private var ourHandler: Thread.UncaughtExceptionHandler? = null
    private var delegate: Thread.UncaughtExceptionHandler? = null
    private var systemHandler: Thread.UncaughtExceptionHandler? = null
    private val inHandler = ThreadLocal<Boolean>()

    @Synchronized
    fun installCrashHandler() {
        val cur = Thread.getDefaultUncaughtExceptionHandler()
        if (cur != null && cur === ourHandler) return
        if (ourHandler == null) {
            systemHandler = cur
            ourHandler = Thread.UncaughtExceptionHandler { thread, error -> handleUncaught(thread, error) }
        }
        delegate = cur
        Thread.setDefaultUncaughtExceptionHandler(ourHandler)
        write("I", "BOOT", "crash handler installed (replaced: ${cur?.javaClass?.name ?: "none"})", null)
    }

    private fun handleUncaught(thread: Thread, error: Throwable) {
        // re-entered through a delegate that calls back into us: hand over to the system and stop
        if (inHandler.get() == true) {
            systemHandler?.uncaughtException(thread, error)
            return
        }
        val isMain = try { thread === android.os.Looper.getMainLooper().thread } catch (_: Throwable) { false }
        var screenShown = false
        try {
            val tail = synchronized(this) { memory.toList().takeLast(40).joinToString("\n") }
            val report = deviceInfo() + "\nThread: " + thread.name + (if (isMain) " (main)" else "") + "\n\n" + stack(error) +
                "\n--- last log lines before the crash ---\n" + tail
            write("F", "CRASH", "Uncaught exception in thread '" + thread.name + "'", error)
            val c = appCtx
            if (isMain) {
                // main thread: the app cannot go on (the engine's handlers would swallow it and leave a white, dead screen)
                crashFile?.writeText(report)
                if (c != null) {
                    CrashLog.appendHistory(c, report)
                    // own process (":crash"): shows the stack trace on screen although this process is about to die
                    screenShown = CrashLog.showCrashScreen(c, report)
                }
            } else if (c != null) {
                // other thread: only recorded (history + log); the previous handler decides whether the process dies
                CrashLog.appendHistory(c, report)
            }
        } catch (_: Throwable) {
        }
        if (screenShown) {
            try { Process.killProcess(Process.myPid()) } catch (_: Throwable) {}
            System.exit(10)
            return
        }
        inHandler.set(true)
        try {
            val d = delegate ?: systemHandler
            if (d != null) d.uncaughtException(thread, error)
        } finally {
            inHandler.set(false)
        }
        // a dead main thread = white frozen screen: if the previous handler swallowed the exception, end the process anyway
        if (isMain) {
            try { Process.killProcess(Process.myPid()) } catch (_: Throwable) {}
            System.exit(10)
        }
    }

    /** Returns the crash report of the previous run (once), or null. */
    @Synchronized
    fun takeLastCrash(): String? {
        return try {
            val f = crashFile
            if (f != null && f.exists()) {
                val text = f.readText()
                f.delete()
                if (text.isBlank()) null else text
            } else null
        } catch (_: Throwable) { null }
    }
}
