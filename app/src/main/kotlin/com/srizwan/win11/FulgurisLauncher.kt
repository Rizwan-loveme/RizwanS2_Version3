package com.srizwan.win11

import android.content.Intent
import android.net.Uri
import android.widget.Toast

// =====================================================================
// Built-in Fulguris browser = the :fulguris module (Slion/Fulguris, package fulguris, CPAL-1.0 / MPL-2.0; sources fetched at build time,
// see fulguris/README.md and NOTICE-Fulguris.md). It runs in its own process (":fulguris").
// Opened from: the Start menu (section "fulguris"), the Home screen icon, the terminal and the deep link rizwans2://fulguris (optional ?url=).
// =====================================================================

private const val FG_LOGT = "Fulguris"

/** The name the built-in Fulguris app is shown under (Start menu, Home screen, terminal, toasts). */
internal const val FULGURIS_NAME = "Fulguris"

// two short lines: Android 12+ cuts system toasts after the second line
private const val FULGURIS_ATTRIBUTION =
    "Powered by ⚡Fulguris · fulguris.slions.net\n© 2020 Stéphane Lenclud. All Rights Reserved."

/** Opens Fulguris. [url] (http / https only) opens in a new tab. */
internal fun MainActivity.openFulguris(url: String? = null) {
    try {
        val link = url?.let { Uri.parse(it.trim()) }?.takeIf { it.scheme?.lowercase() in setOf("http", "https") }
        // by class name: the launcher does not need to compile against Fulguris' activity classes
        val intent = if (link == null) {
            Intent().setClassName(this, "fulguris.activity.SplashActivity")
        } else {
            Intent(Intent.ACTION_VIEW, link).setClassName(this, "fulguris.activity.MainActivity")
        }
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        // CPAL-1.0 Exhibit B: a larger work that contains Fulguris must display this attribution (see NOTICE-Fulguris.md)
        // the system toast on purpose: the glass toast lives inside the launcher's window, which Fulguris covers at once
        Toast.makeText(this, FULGURIS_ATTRIBUTION, Toast.LENGTH_LONG).show()
    } catch (e: Throwable) {
        AppLog.e(FG_LOGT, "cannot open Fulguris", e)
        Toast.makeText(this, "$FULGURIS_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
