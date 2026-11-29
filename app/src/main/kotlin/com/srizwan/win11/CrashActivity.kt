package com.srizwan.win11

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Crash / debug screen. Runs in its OWN process (android:process=":crash" in the manifest) so it can be shown while the main process is dying,
 * and it uses no app resources, no AppCompat theme, no BlackBox / Seal / clone code (App.kt returns before any of that in this process).
 *
 * Opened:
 *  - automatically by the crash handler (AppLog.installCrashHandler -> CrashLog.showCrashScreen) with the stack trace,
 *  - automatically at the next start when the previous run died without a Java crash (native crash, ANR, never reached the first screen),
 *  - by hand from the second launcher icon "RizwanS2 Log" (activity-alias in the manifest), also when the main app cannot start at all.
 *
 * Tabs: Crash | App log | Errors (system log, E/F only) | System log (all) | Info (device, files, process exit history).
 * Buttons: Copy / Share (current tab), Save ALL (one .txt in Downloads with everything), Restart app, Clear logs.
 */
class CrashActivity : Activity() {

    private lateinit var body: TextView
    private lateinit var scroll: ScrollView
    private lateinit var status: TextView
    private val tabButtons = LinkedHashMap<String, Button>()
    private val ui = Handler(Looper.getMainLooper())
    private var current = ""
    private var currentText = ""
    private var fresh: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { AppLog.init(this) } catch (_: Throwable) {}
        fresh = try { intent?.getStringExtra(CrashLog.EXTRA_REPORT) } catch (_: Throwable) { null }
        var title: String? = null
        try { title = intent?.getStringExtra(CrashLog.EXTRA_TITLE) } catch (_: Throwable) {}
        if (title.isNullOrBlank()) title = "Debug log"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(20, 20, 20))
        }
        root.addView(TextView(this).apply {
            text = title
            setTextColor(if (fresh != null) Color.rgb(255, 120, 120) else Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(14), dp(12), dp(14), dp(2))
        })
        status = TextView(this).apply {
            text = "Logs: " + CrashLog.logsDir(this@CrashActivity).absolutePath
            setTextColor(Color.GRAY)
            textSize = 10f
            setPadding(dp(14), 0, dp(14), dp(6))
        }
        root.addView(status)

        // tabs
        val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(6), 0, dp(6), 0) }
        fun tab(key: String, label: String) {
            val b = button(label) { show(key) }
            tabButtons[key] = b
            tabRow.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        tab("crash", "Crash")
        tab("log", "App log")
        tab("errors", "Errors")
        tab("logcat", "System log")
        tab("info", "Info")
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tabRow) })

        // actions
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), 0, dp(6), dp(4)) }
        fun act(label: String, run: () -> Unit) {
            actions.addView(button(label) {
                try { run() } catch (t: Throwable) { toast("$label failed: ${t.message}") }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        act("Copy") { copy() }
        act("Share") { share() }
        act("Save ALL") { saveAll() }
        act("Restart") { restartApp() }
        act("Clear") { clearLogs() }
        root.addView(actions)

        scroll = ScrollView(this)
        body = TextView(this).apply {
            setTextColor(Color.rgb(200, 255, 200))
            typeface = Typeface.MONOSPACE
            textSize = 10.5f
            setTextIsSelectable(true)
            setPadding(dp(10), dp(6), dp(10), dp(10))
        }
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        // Android 15+ draws under the system bars
        try {
            ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
                val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                WindowInsetsCompat.CONSUMED
            }
            ViewCompat.requestApplyInsets(root)
        } catch (_: Throwable) {}

        show("crash")
    }

    // ── tabs ──────────────────────────────────────────────────────────
    private fun show(key: String) {
        current = key
        for ((k, b) in tabButtons) { b.alpha = if (k == key) 1f else 0.55f }
        body.text = "Loading ..."
        Thread({
            val text = try { load(key) } catch (t: Throwable) { "(could not load: $t)" }
            ui.post {
                if (current == key && !isFinishing) {
                    currentText = text
                    body.text = text.ifBlank { "(empty)" }
                    scroll.post { if (key == "crash" || key == "info") scroll.fullScroll(android.view.View.FOCUS_UP) else scroll.fullScroll(android.view.View.FOCUS_DOWN) }
                }
            }
        }, "crashui-load").start()
    }

    private fun load(key: String): String = when (key) {
        "crash" -> {
            val sb = StringBuilder()
            val f = fresh
            if (!f.isNullOrBlank()) {
                sb.append("=== THIS CRASH ===\n").append(f).append("\n\n")
            }
            val sf = CrashLog.readFile(this, "startup_failure.txt")
            if (sf.isNotBlank()) sb.append("=== LAST PREVIOUS-RUN PROBLEM ===\n").append(sf).append("\n\n")
            if (f.isNullOrBlank()) {
                val h = CrashLog.readHistory(this)
                if (h.isNotBlank()) sb.append("=== CRASH HISTORY (newest at the bottom) ===\n").append(h)
            }
            if (sb.isBlank()) "No crash recorded.\n\nIf the app still closes, open the tab \"Errors\" or \"System log\": native crashes and killed processes show up there.\nThen press \"Save ALL\" and send the file from Downloads." else sb.toString()
        }
        "log" -> "File: ${AppLog.logPath()}\n------------------------------------------------\n" + AppLog.readAll().ifBlank { "(app.log is empty)" }
        "errors" -> CrashLog.interestingLogcat(CrashLog.readLogcat(4000)).ifBlank { "(no error lines in the system log buffer)" }
        "logcat" -> CrashLog.readLogcat(3000)
        else -> buildString {
            append(AppLog.deviceInfo()).append("\n\n")
            append("--- process exit history (system) ---\n").append(CrashLog.exitInfoText(this@CrashActivity)).append("\n\n")
            append("--- files ---\n")
            val files = CrashLog.logsDir(this@CrashActivity).listFiles()
            if (files == null || files.isEmpty()) append("(none)\n") else files.sortedBy { it.name }.forEach { append("${it.name}  ${it.length()} bytes\n") }
        }
    }

    // ── actions ───────────────────────────────────────────────────────
    private fun copy() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("RizwanS2 log", currentText.takeLast(200_000)))
        toast("Copied")
    }

    private fun share() {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "RizwanS2 log")
            .putExtra(Intent.EXTRA_TEXT, currentText.takeLast(90_000))
        startActivity(Intent.createChooser(i, "Share log"))
    }

    private fun saveAll() {
        toast("Collecting ...")
        Thread({
            val msg = try { CrashLog.saveToDownloads(this, CrashLog.fullBundle(this, fresh)) } catch (t: Throwable) { "Save failed: $t" }
            ui.post { status.text = msg; toast(msg) }
        }, "crashui-save").start()
    }

    private fun restartApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        ui.postDelayed({
            try { finishAndRemoveTask() } catch (_: Throwable) {}
            Process.killProcess(Process.myPid())
        }, 300)
    }

    private fun clearLogs() {
        AppLog.clear()
        CrashLog.clearAll(this)
        fresh = null
        toast("Logs cleared")
        show(current.ifEmpty { "crash" })
    }

    // ── small helpers ─────────────────────────────────────────────────
    private fun button(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 11f
        isAllCaps = false
        minimumWidth = 0
        minWidth = 0
        setOnClickListener { onClick() }
    }

    private fun toast(msg: String) { try { Toast.makeText(this, msg, Toast.LENGTH_LONG).show() } catch (_: Throwable) {} }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
