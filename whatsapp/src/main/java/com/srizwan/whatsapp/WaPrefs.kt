package com.srizwan.whatsapp

import android.content.Context

/** The few switches of the built-in WhatsApp Web (SharedPreferences "wa_prefs"). */
internal object WaPrefs {
    private const val FILE = "wa_prefs"
    private const val K_KEEP = "keep_alive"
    private const val K_DESKTOP = "desktop_site"
    private const val K_PREVIEW = "show_preview"
    private const val K_BOOT = "start_on_boot"
    private const val K_ASKED = "perms_asked"

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Keep the page alive in the background (foreground service) so notifications arrive. Default on. */
    fun keepAlive(c: Context) = sp(c).getBoolean(K_KEEP, true)
    fun setKeepAlive(c: Context, v: Boolean) = sp(c).edit().putBoolean(K_KEEP, v).apply()

    /** Wide (desktop) viewport with zoom instead of the phone-width responsive layout. Default off. */
    fun desktopSite(c: Context) = sp(c).getBoolean(K_DESKTOP, false)
    fun setDesktopSite(c: Context, v: Boolean) = sp(c).edit().putBoolean(K_DESKTOP, v).apply()

    /** Put the message text into the notification (off: only "New message"). Default on. */
    fun showPreview(c: Context) = sp(c).getBoolean(K_PREVIEW, true)
    fun setShowPreview(c: Context, v: Boolean) = sp(c).edit().putBoolean(K_PREVIEW, v).apply()

    /** Start the background service after the phone boots. Default off. */
    fun startOnBoot(c: Context) = sp(c).getBoolean(K_BOOT, false)
    fun setStartOnBoot(c: Context, v: Boolean) = sp(c).edit().putBoolean(K_BOOT, v).apply()

    /** The first-run permission round was shown. */
    fun permsAsked(c: Context) = sp(c).getBoolean(K_ASKED, false)
    fun setPermsAsked(c: Context, v: Boolean) = sp(c).edit().putBoolean(K_ASKED, v).apply()
}
