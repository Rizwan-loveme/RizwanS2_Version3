package com.srizwan.win11

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import java.io.File

// =====================================================================
// OPEN FROM OUTSIDE + SETUP PROMPTS
//
//  1. Other apps (and the system "Open with" / default browser) send ACTION_VIEW to MainActivity:
//       http / https link      -> a new tab of the built-in browser
//       .html / .htm file      -> runs as a web app in the built-in browser (the "HTML to app" feature, BrowserWebApps.kt)
//     The matching filters are in AndroidManifest.xml (they also make the app appear in Settings > Default apps > Browser app).
//  2. Downloads / File Manager: images open in the built-in Gallery, videos in the built-in player, .html as a web app, before any
//     "Open with" sheet is shown (openUriInBuiltin, openDownloaded in BrowserUi.kt).
//  3. Setup prompts, once the UI is up (scheduleSetupPrompts): "make this the default browser" (role request) and the battery
//     optimization "Allow" screen. Each is asked at most once per start, and only a few times in total; the deep links
//     rizwans2://defaultbrowser and rizwans2://battery ask again on request.
//     The default SMS app is NOT part of this any more.
// =====================================================================

private const val EXTRA_HANDLED = "win11_external_handled"
private const val KEY_BROWSER_ASKS = "default_browser_asks"
private const val KEY_BATTERY_ASKS = "battery_opt_asks"
private const val MAX_BROWSER_ASKS = 2
private const val MAX_BATTERY_ASKS = 3
private const val MAX_HTML_BYTES = 50L * 1024 * 1024

/** What was already asked in this process (a prompt is never repeated until the app is started again). */
private val askedThisRun = HashSet<String>()

internal fun isHtmlFile(name: String): Boolean {
    val l = name.lowercase()
    return l.endsWith(".html") || l.endsWith(".htm") || l.endsWith(".xhtml")
}

// ── 1. links and files from other apps ───────────────────────────────

/** ACTION_VIEW with an http(s) link or an .html file (file / content uri). Anything else is ignored here. */
internal fun MainActivity.handleExternalView(intent: Intent?) {
    intent ?: return
    if (intent.action != Intent.ACTION_VIEW) return
    val d = intent.data ?: return
    val scheme = (d.scheme ?: "").lowercase()
    if (scheme != "http" && scheme != "https" && scheme != "file" && scheme != "content") return
    if (intent.hasExtra(EXTRA_HANDLED)) return // the same intent is never opened twice
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
    if (!isUIInitialized || !shellInit) { pendingExternal = intent; return }
    intent.putExtra(EXTRA_HANDLED, true)
    try {
        if (scheme == "http" || scheme == "https") openExternalLink(d.toString())
        else openExternalFile(intent, d)
    } catch (e: Throwable) {
        AppLog.e("ExternalOpen", "could not open $d", e)
        Toast.makeText(this, "Cannot open this link or file", Toast.LENGTH_SHORT).show()
    }
}

private fun MainActivity.openExternalLink(url: String) {
    shell.closeStart(animated = false)
    switchToSection("browser")
    addNewTab(url, switch = true)
}

private fun MainActivity.openExternalFile(intent: Intent, uri: Uri) {
    val name = displayNameOf(uri) ?: "page.html"
    val mime = (intent.type ?: try { contentResolver.getType(uri) } catch (_: Throwable) { null })?.lowercase()
    val html = isHtmlFile(name) || mime == "text/html" || mime == "application/xhtml+xml"
    if (!html) {
        Toast.makeText(this, "This file type cannot be opened here", Toast.LENGTH_SHORT).show()
        return
    }
    val file = fileForHtmlUri(uri, name)
    if (file == null) {
        Toast.makeText(this, "File not available", Toast.LENGTH_SHORT).show()
        return
    }
    openHtmlFile(file)
}

private fun MainActivity.displayNameOf(uri: Uri): String? {
    if (uri.scheme.equals("file", ignoreCase = true)) return uri.path?.let { File(it).name }
    try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.takeIf { n -> n.isNotBlank() }?.let { n -> return n }
        }
    } catch (_: Throwable) { }
    return uri.lastPathSegment?.substringAfterLast('/')
}

/** The real file of a file:// uri, or a copy of a content:// uri in the app's private folder (one folder per uri, so the same page keeps one web app). */
private fun MainActivity.fileForHtmlUri(uri: Uri, name: String): File? {
    if (uri.scheme.equals("file", ignoreCase = true)) return uri.path?.let { File(it) }?.takeIf { it.isFile }
    var safe = File(name).name.replace(Regex("[^A-Za-z0-9._\\- ]"), "_").ifBlank { "page.html" }
    if (!isHtmlFile(safe)) safe += ".html"
    val dir = File(filesDir, "received_html/" + Integer.toHexString(uri.toString().hashCode()))
    return try {
        dir.mkdirs()
        val out = File(dir, safe)
        var total = 0L
        val input = contentResolver.openInputStream(uri) ?: return null
        input.use { ins ->
            out.outputStream().use { os ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_HTML_BYTES) { out.delete(); return null }
                    os.write(buf, 0, n)
                }
            }
        }
        out.takeIf { it.isFile }
    } catch (e: Throwable) {
        AppLog.w("ExternalOpen", "cannot copy $uri", e)
        null
    }
}

// ── 2. built-in apps first (Downloads, File Manager) ────────────────

/**
 * Opens [uri] in a built-in app when its type has one: image -> Gallery viewer, video -> video player, .html -> web app in the browser.
 * Returns false when nothing built-in fits (the caller then shows the "Open with" sheet).
 */
internal fun MainActivity.openUriInBuiltin(uri: Uri, name: String, mime: String): Boolean {
    val m = mime.lowercase()
    return try {
        when {
            m == "application/pdf" || name.endsWith(".pdf", true) -> openInOmPdfViewer(uri)
            m.startsWith("video/") -> {
                com.srizwan.video.player.VideoPlayerActivity.start(this, uri.toString(), name)
                true
            }
            m.startsWith("image/") -> {
                startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(uri, m)
                        .setClass(this, com.srizwan.gallery.viewer.GalleryViewerActivity::class.java)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
                true
            }
            m == "text/html" || m == "application/xhtml+xml" || isHtmlFile(name) -> {
                val file = fileForHtmlUri(uri, name) ?: return false
                openHtmlFile(file)
                true
            }
            else -> false
        }
    } catch (e: Throwable) {
        AppLog.w("ExternalOpen", "built-in open failed for $name", e)
        false
    }
}

// ── 3. default browser + battery optimization ───────────────────────

internal fun MainActivity.isDefaultBrowser(): Boolean = try {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_BROWSER) == true
    } else {
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("http://www.example.com/"))
        packageManager.resolveActivity(probe, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == packageName
    }
} catch (_: Throwable) { false }

/**
 * Asks to make this app the default browser: the role dialog on Android 10+, else the system's Default apps page.
 * [force] = a person asked (deep link): say so when nothing is needed. Returns true when a system screen was opened.
 */
internal fun MainActivity.requestDefaultBrowser(force: Boolean = false): Boolean {
    if (isDefaultBrowser()) {
        if (force) Toast.makeText(this, "RizwanS2 is already the default browser", Toast.LENGTH_SHORT).show()
        return false
    }
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                defaultBrowserLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                return true
            }
        }
        defaultBrowserLauncher.launch(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        return true
    } catch (e: Throwable) {
        AppLog.w("ExternalOpen", "default browser request failed", e)
        return try {
            defaultBrowserLauncher.launch(Intent(Settings.ACTION_SETTINGS))
            true
        } catch (_: Throwable) { false }
    }
}

/** Back from the role dialog / settings page: say what happened, then go on with the next question. */
internal fun MainActivity.browserRoleChanged() {
    if (isDefaultBrowser()) Toast.makeText(this, "RizwanS2 is now your default browser", Toast.LENGTH_SHORT).show()
    window.decorView.postDelayed({ maybeAskSetup() }, 600)
}

internal fun MainActivity.isIgnoringBatteryOptimizations(): Boolean = try {
    getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) == true
} catch (_: Throwable) { false }

/**
 * Opens the system "Allow" screen for "run without battery optimization". [force] = a person asked (deep link).
 * Returns true when a system screen was opened.
 */
internal fun MainActivity.askBatteryOptimization(force: Boolean = false): Boolean {
    if (isIgnoringBatteryOptimizations()) {
        if (force) Toast.makeText(this, "Battery optimization is already off for RizwanS2", Toast.LENGTH_SHORT).show()
        return false
    }
    try {
        Toast.makeText(this, "Tap Allow to keep RizwanS2 running in the background", Toast.LENGTH_LONG).show()
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
        )
        return true
    } catch (e: Throwable) {
        AppLog.w("ExternalOpen", "battery request failed, opening the list instead", e)
        return try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            true
        } catch (_: Throwable) { false }
    }
}

/** Called once the UI is up: waits until the screen is in front (a role / permission screen may still be open), then asks. */
internal fun MainActivity.scheduleSetupPrompts() = postSetup(2500L, 0)

private fun MainActivity.postSetup(delayMs: Long, attempt: Int) {
    window.decorView.postDelayed({
        if (isFinishing || isDestroyed) return@postDelayed
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) && attempt < 20) {
            postSetup(1500L, attempt + 1)
            return@postDelayed
        }
        maybeAskSetup()
    }, delayMs)
}

/** One question at a time: default browser first, then the battery "Allow". The next one follows when the first screen is closed. */
internal fun MainActivity.maybeAskSetup() {
    if (!isUIInitialized || isFinishing || isDestroyed) return
    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return

    if (askedThisRun.add("browser") && !isDefaultBrowser() && prefs.getInt(KEY_BROWSER_ASKS, 0) < MAX_BROWSER_ASKS) {
        prefs.edit().putInt(KEY_BROWSER_ASKS, prefs.getInt(KEY_BROWSER_ASKS, 0) + 1).apply()
        if (requestDefaultBrowser()) return
    }
    if (askedThisRun.add("battery") && !isIgnoringBatteryOptimizations() && prefs.getInt(KEY_BATTERY_ASKS, 0) < MAX_BATTERY_ASKS) {
        prefs.edit().putInt(KEY_BATTERY_ASKS, prefs.getInt(KEY_BATTERY_ASKS, 0) + 1).apply()
        askBatteryOptimization()
    }
}
