package com.srizwan.win11

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

// =====================================================================
// START MENU DATA (Step 4.2/4.3): launchable apps + pinned list + hidden apps
// =====================================================================

class AppEntry(
    val label: String,
    val pkg: String,
    val cls: String,
    val icon: Drawable,
    /** Non-null = built-in app that opens inside Win11 itself (e.g. "browser"). */
    val section: String? = null
) {
    val key: String get() = "$pkg/$cls"
    val isBuiltIn: Boolean get() = section != null

    fun launchIntent(): Intent = Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
        setClassName(pkg, cls)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }
}

/** Vector-only icon for built-in apps (same path data as the taskbar icons, no emoji/bitmaps). */
class BuiltInIconDrawable(pathData: String, private val tint: Int, evenOdd: Boolean = false) : Drawable() {
    private val path = PathParser.createPathFromPathData(pathData)?.also {
        if (evenOdd) it.fillType = android.graphics.Path.FillType.EVEN_ODD
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = tint }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val s = minOf(b.width(), b.height()) / 24f
        canvas.save()
        canvas.translate(b.left + (b.width() - 24f * s) / 2f, b.top + (b.height() - 24f * s) / 2f)
        canvas.scale(s, s)
        path?.let { canvas.drawPath(it, fill) }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(cf: ColorFilter?) { fill.colorFilter = cf; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Loads launchable apps from PackageManager (background thread) and keeps the
 * ordered pinned list in SharedPreferences ("start_menu" / "pinned").
 * Step 4.3 (All apps) reuses [apps], [isPinned] and [pin]/[unpin].
 */
class AppRepository(private val ctx: Context) {

    private val pm: PackageManager = ctx.packageManager
    private val prefs = ctx.getSharedPreferences("start_menu", Context.MODE_PRIVATE)
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    var apps: List<AppEntry> = emptyList()
        private set

    /** Key of the system Phone (dialer) app entry, shown with the built-in phone icon; null if the device has none. */
    @Volatile
    var systemPhoneKey: String? = null
        private set

    private val pinnedKeys: MutableList<String> = (prefs.getString(KEY_PINNED, null)
        ?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()).toMutableList()

    private val recentKeys: MutableList<String> = (prefs.getString(KEY_RECENT, null)
        ?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()).toMutableList()

    private val hiddenKeys: MutableSet<String> = (prefs.getString(KEY_HIDDEN, null)
        ?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()).toMutableSet()

    companion object {
        private const val KEY_PINNED = "pinned"
        private const val KEY_HIDDEN = "hidden"
        private const val DEFAULT_COUNT = 12
        private const val KEY_RECENT = "recent"
        private const val KEY_RECENT_MODEL = "recent_model_v1"
        private const val MAX_RECENT = 12
        private const val BUILTIN_CLS_BROWSER = "builtin.browser"
        private const val BUILTIN_CLS_NOTIF = "builtin.notifications"
        private const val BUILTIN_CLS_CALC = "builtin.calculator"
        private const val BUILTIN_CLS_YOUTUBE = "builtin.youtube"
        private const val BUILTIN_CLS_VIDEO = "builtin.video"
        private const val BUILTIN_CLS_GALLERY = "builtin.gallery"
        private const val BUILTIN_CLS_CAMERA = "builtin.camera"
        private const val BUILTIN_CLS_J2ME = "builtin.j2me"
        private const val BUILTIN_CLS_PPSSPP = "builtin.ppsspp"
        private const val BUILTIN_CLS_AMAZE = "builtin.amaze"
        private const val BUILTIN_CLS_MAME = "builtin.mame"
        private const val BUILTIN_CLS_SEAL = "builtin.seal"
        private const val BUILTIN_CLS_STUDIO = "builtin.storagestudio"
        private const val BUILTIN_CLS_OPENMANAGER = "builtin.openmanager"
        private const val BUILTIN_CLS_HEADQUARTER = "builtin.headquarter"
        /** A centre node with three linked nodes: the built-in Headquarter app (:headquarter module). */
        private const val HEADQUARTER_PATH =
            "M10,2H14V6H13V9H15V15H13V17H19V18H21V22H17V19H7V22H3V18H5V17H11V15H9V9H11V6H10Z"
        private const val BUILTIN_CLS_VAULTX = "builtin.vaultx"
        private const val BUILTIN_CLS_FULGURIS = "builtin.fulguris"
        private const val BUILTIN_CLS_QUICKBALL = "builtin.quickball"
        private const val BUILTIN_CLS_ORIENTATION = "builtin.orientation"
        private const val BUILTIN_CLS_PODROID = "builtin.podroid"
        private const val BUILTIN_CLS_RENJANA = "builtin.renjana"
        private const val BUILTIN_CLS_ANANBOX = "builtin.ananbox"
        /** A box inside a box: the built-in Ananbox app (:ananbox module). */
        private const val ANANBOX_PATH = "M3,3H21V21H3ZM5,5V19H19V5ZM8,9H16V17H8Z"
        /** Two stacked windows: the built-in Renjana app (:renjana module). */
        private const val RENJANA_PATH = "M4,4h12v12H4zM18,8h2v12H8v-2h10z"
        private const val BUILTIN_CLS_WHATSAPP = "builtin.whatsapp"
        /** A chat bubble with a hollow handset (even-odd fill): the built-in WhatsApp Web app (:whatsapp module). */
        private const val WHATSAPP_PATH =
            "M12,2C6.48,2 2,6.48 2,12c0,1.85 0.5,3.58 1.38,5.07L2,22l5.05,-1.33C8.5,21.5 10.2,22 12,22c5.52,0 10,-4.48 10,-10S17.52,2 12,2zM16.6,14.5c-0.2,-0.1 -1.2,-0.6 -1.4,-0.7s-0.3,-0.1 -0.5,0.1 -0.6,0.7 -0.7,0.9 -0.3,0.1 -0.5,0 -0.9,-0.3 -1.8,-1.1c-0.7,-0.6 -1.1,-1.3 -1.2,-1.5s0,-0.3 0.1,-0.4l0.3,-0.4c0.1,-0.1 0.1,-0.2 0.2,-0.4s0,-0.3 0,-0.4 -0.5,-1.2 -0.7,-1.6c-0.2,-0.4 -0.4,-0.4 -0.5,-0.4h-0.4c-0.1,0 -0.4,0.1 -0.6,0.3 -0.2,0.2 -0.8,0.8 -0.8,1.9s0.8,2.2 0.9,2.3c0.1,0.2 1.6,2.5 3.9,3.5 0.5,0.2 1,0.4 1.3,0.5 0.5,0.2 1,0.1 1.4,0.1 0.4,-0.1 1.2,-0.5 1.4,-1s0.2,-0.9 0.1,-1c-0.1,-0.1 -0.2,-0.1 -0.4,-0.2z"
        /** A terminal window with a prompt (even-odd fill): the built-in Podroid app (:podroid module). */
        private const val PODROID_PATH =
            "M20,4H4C2.89,4 2,4.89 2,6v12c0,1.1 0.89,2 2,2h16c1.1,0 2,-0.9 2,-2V6C22,4.89 21.1,4 20,4zM20,18H4V8h16V18zM18,17h-6v-2h6V17zM7.5,17l-1.41,-1.41L8.67,13l-2.59,-2.59L7.5,9l4,4L7.5,17z"
        /** Ball with a ring (even-odd fill): the built-in QuickBall app (:quickball module). */
        private const val QUICKBALL_PATH =
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM12,5C8.13,5 5,8.13 5,12s3.13,7 7,7 7,-3.13 7,-7S15.87,5 12,5zM12,8C9.79,8 8,9.79 8,12s1.79,4 4,4 4,-1.79 4,-4S14.21,8 12,8z"
        /** A globe (Material "public"): the built-in Fulguris browser (:fulguris module, package fulguris). */
        private const val FULGURIS_PATH =
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM11,19.93c-3.95,-0.49 -7,-3.85 -7,-7.93 0,-0.62 0.08,-1.21 0.21,-1.79L9,15v1c0,1.1 0.9,2 2,2v1.93zM17.9,17.39c-0.26,-0.81 -1,-1.39 -1.9,-1.39h-1v-3c0,-0.55 -0.45,-1 -1,-1H8v-2h2c0.55,0 1,-0.45 1,-1V7h2c1.1,0 2,-0.9 2,-2v-0.41c2.93,1.19 5,4.06 5,7.41 0,2.08 -0.8,3.97 -2.1,5.39z"
        private const val BUILTIN_CLS_AOSPPOCKET = "builtin.aosppocket"
        /** A phone with a screen and a home key: the built-in AOSP Pocket app (:aosppocket module). */
        private const val AOSPPOCKET_PATH = "M7,2H17V22H7ZM9,5V17H15V5ZM11,19V20H13V19Z"
        /** Two side-by-side panes: the built-in OpenManager app (:openmanager module, package me.zhanghai.android.files). */
        private const val OPENMANAGER_PATH =
            "M3,4H11V20H3ZM5,7V9H9V7ZM5,11V13H9V11ZM13,4H21V20H13ZM15,7V9H19V7ZM15,11V13H19V11Z"
        /** A padlock (Material "lock"): the built-in Vault X app (:vaultx module, package com.dparadox.vaultx). */
        private const val VAULTX_PATH =
            "M18,8h-1V6c0,-2.76 -2.24,-5 -5,-5S7,3.24 7,6v2H6c-1.1,0 -2,0.9 -2,2v10c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V10c0,-1.1 -0.9,-2 -2,-2zM12,17c-1.1,0 -2,-0.9 -2,-2s0.9,-2 2,-2 2,0.9 2,2 -0.9,2 -2,2zM15.1,8H8.9V6c0,-1.71 1.39,-3.1 3.1,-3.1 1.71,0 3.1,1.39 3.1,3.1v2z"
        /** Three stacked drives (Material "storage", even-odd fill for the hollow slots): the built-in Storage Studio app (:storagestudio module, package com.snatik.storage.app). */
        private const val STUDIO_PATH =
            "M2,20h20v-4H2v4zM4,17h2v2H4v-2zM2,4v4h20V4H2zM6,7H4V5h2v2zM2,14h20v-4H2v4zM4,11h2v2H4v-2z"
        /** Cloud with a down arrow (Material "cloud_download"): the built-in Downloader app (:seal module = Seal, package com.junkfood.seal; shown as "Downloader"). */
        private const val SEAL_PATH =
            "M19.35,10.04C18.67,6.59 15.64,4 12,4 9.11,4 6.6,5.64 5.35,8.04 2.34,8.36 0,10.91 0,14c0,3.31 2.69,6 6,6h13c2.76,0 5,-2.24 5,-5 0,-2.64 -2.05,-4.78 -4.65,-4.96zM17,13l-5,5 -5,-5h3V9h4v4h3z"
        /** Arcade joystick (even-odd fill: ball, stick, base with a hollow button): the built-in MAME app (:mame module, package com.seleuco.mame4droid). */
        private const val MAME_PATH =
            "M5.5,6a3.5,3.5 0 1,0 7,0a3.5,3.5 0 1,0 -7,0ZM8,9.5H10V14H8ZM3,14H21V20C21,20.55 20.55,21 20,21H4C3.45,21 3,20.55 3,20ZM14.7,17.5a1.8,1.8 0 1,0 3.6,0a1.8,1.8 0 1,0 -3.6,0Z"
        /** Handheld console with a screen and two buttons (even-odd fill makes the hollow screen): the built-in PPSSPP app (:ppsspp module, package org.ppsspp.ppsspp). */
        private const val PPSSPP_PATH =
            "M5,6H19C20.66,6 22,7.34 22,9V15C22,16.66 20.66,18 19,18H5C3.34,18 2,16.66 2,15V9C2,7.34 3.34,6 5,6ZM8,8H16C16.55,8 17,8.45 17,9V15C17,15.55 16.55,16 16,16H8C7.45,16 7,15.55 7,15V9C7,8.45 7.45,8 8,8ZM3.5,12a1,1 0 1,0 2,0a1,1 0 1,0 -2,0ZM18.5,12a1,1 0 1,0 2,0a1,1 0 1,0 -2,0Z"
        /** Folder with a star (Material "folder_special"): the built-in Amaze File Manager app (:amaze module, package com.amaze.filemanager). */
        private const val AMAZE_PATH =
            "M20,6h-8l-2,-2H4C2.9,4 2.01,4.9 2.01,6L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8C22,6.9 21.1,6 20,6zM17.94,14L15,12.2 12.06,14l0.77,-3.33 -2.59,-2.24 3.41,-0.29L15,5l1.34,3.14 3.41,0.29 -2.59,2.24L17.94,14z"
        /** Camera body with a lens (Material "photo_camera"): the built-in Camera app (:camera module, package com.srizwan.camera). */
        private const val CAMERA_PATH =
            "M9,2L7.17,4H4c-1.1,0 -2,0.9 -2,2v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6c0,-1.1 -0.9,-2 -2,-2h-3.17L15,2H9zM12,17c-2.76,0 -5,-2.24 -5,-5s2.24,-5 5,-5 5,2.24 5,5 -2.24,5 -5,5z"
        /** Game pad (Material "videogame_asset"): the built-in J2ME app (:j2me module = J2ME Loader, package ru.playsoftware.j2meloader). */
        private const val J2ME_PATH =
            "M21,6H3c-1.1,0 -2,0.9 -2,2v8c0,1.1 0.9,2 2,2h18c1.1,0 1.99,-0.9 1.99,-2L23,8c0,-1.1 -0.9,-2 -2,-2zM11,13H8v3H6v-3H3v-2h3V8h2v3h3v2zM15.5,15c-0.83,0 -1.5,-0.67 -1.5,-1.5s0.67,-1.5 1.5,-1.5 1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5zM19.5,12c-0.83,0 -1.5,-0.67 -1.5,-1.5S18.67,9 19.5,9s1.5,0.67 1.5,1.5 -0.67,1.5 -1.5,1.5z"
        /** Framed picture with a mountain (Material "image"): the built-in Gallery app (:gallery module, package com.srizwan.gallery). */
        private const val GALLERY_PATH =
            "M21,19V5c0,-1.1 -0.9,-2 -2,-2H5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h14c1.1,0 2,-0.9 2,-2zM8.5,13.5l2.5,3.01L14.5,12l4.5,6H5l3.5,-4.5z"
        /** Film frame (Material "movie"): the built-in Video app (:video module, package com.srizwan.video). */
        private const val VIDEO_PATH =
            "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H5L3,4H2.99C1.9,4 2,5 2,6v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4h-4z"
        /** Rounded screen with a hollow play triangle (even-odd fill): the built-in YouTube app. */
        private const val YOUTUBE_PATH =
            "M21.6,7.2c-0.2,-0.9 -0.9,-1.5 -1.8,-1.7C18.2,5 12,5 12,5s-6.2,0 -7.8,0.5c-0.9,0.2 -1.6,0.8 -1.8,1.7C2,8.8 2,12 2,12s0,3.2 0.4,4.8c0.2,0.9 0.9,1.5 1.8,1.7C5.8,19 12,19 12,19s6.2,0 7.8,-0.5c0.9,-0.2 1.6,-0.8 1.8,-1.7C22,15.2 22,12 22,12s0,-3.2 -0.4,-4.8z M10,15V9l5.2,3z"

        // Calculator glyph (same path as ic_w_calculator.xml, even-odd fill)
        private const val CALC_PATH =
            "M5,2h14a2,2 0 0 1 2,2v16a2,2 0 0 1 -2,2H5a2,2 0 0 1 -2,-2V4a2,2 0 0 1 2,-2z M6.5,4.5h11v4h-11z M6.5,11h3v2.5h-3z M10.5,11h3v2.5h-3z M14.5,11h3v2.5h-3z M6.5,14.8h3v2.5h-3z M10.5,14.8h3v2.5h-3z M14.5,14.8h3v2.5h-3z M6.5,18.6h3v2h-3z M10.5,18.6h3v2h-3z M14.5,18.6h3v2h-3z"

        // Same bell path as VectorIconView.BELL
        private const val NOTIF_PATH =
            "M12,22c1.1,0 2,-0.9 2,-2h-4c0,1.1 0.89,2 2,2zM18,16v-5c0,-3.07 -1.64,-5.64 -4.5,-6.32V4c0,-0.83 -0.67,-1.5 -1.5,-1.5s-1.5,0.67 -1.5,1.5v0.68C7.63,5.36 6,7.92 6,11v5l-2,2v1h16v-1l-2,-2z"
        private const val BUILTIN_CLS_SMS = "builtin.sms"

        // Same bubble path as VectorIconView.MESSAGES
        private const val SMS_PATH =
            "M20,2H4C2.9,2 2,2.9 2,4v18l4,-4h14c1.1,0 2,-0.9 2,-2V4C22,2.9 21.1,2 20,2z"
        private const val BUILTIN_CLS_FILES = "builtin.files"

        // Same folder path as VectorIconView.FILES
        private const val FILES_PATH =
            "M10,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z"
        private const val BUILTIN_CLS_PHONE = "builtin.phone"

        // Same handset path as VectorIconView.PHONE
        private const val PHONE_PATH =
            "M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z"

        // Same globe path as VectorIconView.BROWSER
        private const val BROWSER_PATH =
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM11,19.93c-3.95,-0.49 -7,-3.85 -7,-7.93 0,-0.62 0.08,-1.21 0.21,-1.79L9,15v1c0,1.1 0.9,2 2,2v1.93zM17.9,17.39c-0.26,-0.81 -1,-1.39 -1.9,-1.39h-1v-3c0,-0.55 -0.45,-1 -1,-1H8v-2h2c0.55,0 1,-0.45 1,-1V7h2c1.1,0 2,-0.9 2,-2v-0.41c2.93,1.19 5,4.06 5,7.41 0,2.08 -0.8,3.97 -2.1,5.39z"

        private val PREFERRED = listOf(
            "com.android.chrome",
            "com.google.android.apps.messaging",
            "com.google.android.dialer",
            "com.android.dialer",
            "com.android.contacts",
            "com.google.android.contacts",
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.GoogleCamera",
            "com.google.android.apps.photos",
            "com.google.android.gm",
            "com.google.android.apps.maps",
            "com.google.android.youtube",
            "com.android.vending",
            "com.android.settings"
        )
    }

    /** Reloads the app list in the background; [onDone] runs on the main thread. */
    fun load(onDone: (changed: Boolean) -> Unit) {
        io.execute {
            val list = try { query() } catch (e: Exception) { null }
            main.post {
                if (list == null) return@post
                // "Hide app" can also be switched in Notifications > Apps (AppControl): re-read it here.
                val prefsChanged = reloadPrefs()
                val changed = list.map { it.key } != apps.map { it.key } || prefsChanged
                apps = list
                migrateBuiltInPhone()
                if (!prefs.getBoolean(KEY_RECENT_MODEL, false)) {
                    // One-time switch to "Recent by default": Start no longer auto-pins apps.
                    // Pins that are only the old auto-seeded defaults are cleared; anything the user
                    // pinned on purpose (an app outside the old default set) is kept.
                    val defaults = defaultPins(list).toSet()
                    if (pinnedKeys.all { it in defaults }) { pinnedKeys.clear(); save() }
                    prefs.edit().putBoolean(KEY_RECENT_MODEL, true).apply()
                    onDone(true)
                } else {
                    onDone(changed)
                }
            }
        }
    }

    /**
     * Re-reads the pinned and hidden lists from the preferences (they can be changed outside this
     * object, see [AppControl]). Returns true when something differs from what was in memory.
     */
    private fun reloadPrefs(): Boolean {
        val newHidden = (prefs.getString(KEY_HIDDEN, null)
            ?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()).toSet()
        val newPinned = prefs.getString(KEY_PINNED, null)
            ?.split("\n")?.filter { it.isNotBlank() } ?: emptyList()
        var changed = false
        if (newHidden != hiddenKeys) { hiddenKeys.clear(); hiddenKeys.addAll(newHidden); changed = true }
        if (newPinned != pinnedKeys) { pinnedKeys.clear(); pinnedKeys.addAll(newPinned); changed = true }
        return changed
    }

    private fun builtInApps(): List<AppEntry> = listOf(
        AppEntry(
            "Files", ctx.packageName, BUILTIN_CLS_FILES,
            BuiltInIconDrawable(FILES_PATH, Color.parseColor("#FFC83D")),
            section = "files"
        ),
        AppEntry(
            "Browser", ctx.packageName, BUILTIN_CLS_BROWSER,
            BuiltInIconDrawable(BROWSER_PATH, Color.parseColor("#4CC2FF")),
            section = "browser"
        ),
        AppEntry(
            "Notifications", ctx.packageName, BUILTIN_CLS_NOTIF,
            BuiltInIconDrawable(NOTIF_PATH, Color.parseColor("#FFB900")),
            section = "notifications"
        ),
        AppEntry(
            "Messages", ctx.packageName, BUILTIN_CLS_SMS,
            BuiltInIconDrawable(SMS_PATH, Color.parseColor("#7AB8FF")),
            section = "sms"
        ),
        // The built-in Phone screen is hidden: the system Phone app (see query()) is used instead.
        AppEntry(
            "Calculator", ctx.packageName, BUILTIN_CLS_CALC,
            BuiltInIconDrawable(CALC_PATH, Color.parseColor("#9AA7FF"), evenOdd = true),
            section = "calculator"
        ),
        // Built-in YouTube app (:youtube module, com.srizwan.YouTube.YouTubeActivity), vector icon only
        AppEntry(
            "YouTube", ctx.packageName, BUILTIN_CLS_YOUTUBE,
            BuiltInIconDrawable(YOUTUBE_PATH, Color.parseColor("#FF3B30"), evenOdd = true),
            section = "youtube"
        ),
        // Built-in Video app (:video module, com.srizwan.video.home.VideoHomeActivity), vector icon only
        AppEntry(
            "Video", ctx.packageName, BUILTIN_CLS_VIDEO,
            BuiltInIconDrawable(VIDEO_PATH, Color.parseColor("#FF6B8B")),
            section = "video"
        ),
        // Built-in Gallery app (:gallery module, com.srizwan.gallery.home.GalleryHomeActivity), vector icon only
        AppEntry(
            "Gallery", ctx.packageName, BUILTIN_CLS_GALLERY,
            BuiltInIconDrawable(GALLERY_PATH, Color.parseColor("#4FD1A5")),
            section = "gallery"
        ),
        // Built-in Camera app (:camera module, com.srizwan.camera.CameraActivity), vector icon only
        AppEntry(
            "Camera", ctx.packageName, BUILTIN_CLS_CAMERA,
            BuiltInIconDrawable(CAMERA_PATH, Color.parseColor("#FFD34E")),
            section = "camera"
        ),
        // Built-in J2ME app (:j2me module = J2ME Loader, ru.playsoftware.j2meloader.MainActivity), vector icon only
        AppEntry(
            "J2ME", ctx.packageName, BUILTIN_CLS_J2ME,
            BuiltInIconDrawable(J2ME_PATH, Color.parseColor("#FF9F43")),
            section = "j2me"
        ),
        // Built-in PPSSPP app (:ppsspp module, org.ppsspp.ppsspp.PpssppActivity), vector icon only
        AppEntry(
            "PPSSPP", ctx.packageName, BUILTIN_CLS_PPSSPP,
            BuiltInIconDrawable(PPSSPP_PATH, Color.parseColor("#4C8DFF"), evenOdd = true),
            section = "ppsspp"
        ),
        // Built-in Amaze app (:amaze module = Amaze File Manager, com.amaze.filemanager.ui.activities.MainActivity), vector icon only
        AppEntry(
            "Amaze", ctx.packageName, BUILTIN_CLS_AMAZE,
            BuiltInIconDrawable(AMAZE_PATH, Color.parseColor("#FF5C8D")),
            section = "amaze"
        ),
        // Built-in Downloader app (:seal module = Seal, com.junkfood.seal.MainActivity), vector icon only; named "Downloader" (Seal's name rule)
        AppEntry(
            SEAL_NAME, ctx.packageName, BUILTIN_CLS_SEAL,
            BuiltInIconDrawable(SEAL_PATH, Color.parseColor("#B8E35A")),
            section = "seal"
        ),
        // Built-in OpenManager app (:openmanager module, me.zhanghai.android.files.filelist.FileListActivity), vector icon only
        AppEntry(
            OPENMANAGER_NAME, ctx.packageName, BUILTIN_CLS_OPENMANAGER,
            BuiltInIconDrawable(OPENMANAGER_PATH, Color.parseColor("#2EC4B6"), evenOdd = true),
            section = "openmanager"
        ),
        // Built-in Headquarter app (:headquarter module), only when it is part of the build
        *(if (isHeadquarterSupported()) arrayOf(AppEntry(
            HEADQUARTER_NAME, ctx.packageName, BUILTIN_CLS_HEADQUARTER,
            BuiltInIconDrawable(HEADQUARTER_PATH, Color.parseColor("#F5B301")),
            section = "headquarter"
        )) else emptyArray()),
        // Built-in Vault X app (:vaultx module, com.dparadox.vaultx.ui.MainActivity), vector icon only
        AppEntry(
            VAULTX_NAME, ctx.packageName, BUILTIN_CLS_VAULTX,
            BuiltInIconDrawable(VAULTX_PATH, Color.parseColor("#2F7BFF")),
            section = "vaultx"
        ),
        // Built-in Fulguris browser (:fulguris module, fulguris.activity.SplashActivity), vector icon only
        AppEntry(
            FULGURIS_NAME, ctx.packageName, BUILTIN_CLS_FULGURIS,
            BuiltInIconDrawable(FULGURIS_PATH, Color.parseColor("#FF7A45")),
            section = "fulguris"
        ),
        // Built-in Orientation (:orientation module), vector icon only
        AppEntry(
            ORIENTATION_NAME, ctx.packageName, BUILTIN_CLS_ORIENTATION,
            BuiltInIconDrawable("M16.48,2.52c3.27,1.55 5.61,4.72 5.97,8.48h1.5C23.44,4.84 18.29,0 12,0l-0.66,0.03 3.81,3.81 1.33,-1.32zM10.23,1.75c-0.59,-0.59 -1.54,-0.59 -2.12,0L1.75,8.11c-0.59,0.59 -0.59,1.54 0,2.12l12.02,12.02c0.59,0.59 1.54,0.59 2.12,0l6.36,-6.36c0.59,-0.59 0.59,-1.54 0,-2.12L10.23,1.75zM14.83,21.19L2.81,9.17l6.36,-6.36 12.02,12.02 -6.36,6.36zM7.52,21.48C4.25,19.94 1.91,16.76 1.55,13H0.05C0.56,19.16 5.71,24 12,24l0.66,-0.03 -3.81,-3.81 -1.33,1.32z", Color.parseColor("#E58BFF")),
            section = "orientation"
        ),
        // Built-in QuickBall (:quickball module), vector icon only
        AppEntry(
            QUICKBALL_NAME, ctx.packageName, BUILTIN_CLS_QUICKBALL,
            BuiltInIconDrawable(QUICKBALL_PATH, Color.parseColor("#7C8CFF"), evenOdd = true),
            section = "quickball"
        ),
        // Built-in WhatsApp Web (:whatsapp module, com.srizwan.whatsapp.WhatsAppActivity), vector icon only
        AppEntry(
            WHATSAPP_NAME, ctx.packageName, BUILTIN_CLS_WHATSAPP,
            BuiltInIconDrawable(WHATSAPP_PATH, Color.parseColor("#25D366"), evenOdd = true),
            section = "whatsapp"
        ),
        // Built-in Widget app (:widget module), vector icon only
        AppEntry(
            "Widget", ctx.packageName, "builtin.widget",
            BuiltInIconDrawable("M3,3h8v8H3zM13,3h8v5h-8zM13,10h8v11h-8zM3,13h8v8H3z", Color.parseColor("#FFD33D")),
            section = "widget"
        )
    ) + (
        // Built-in MAME app (:mame module, com.seleuco.mame4droid.MAME4droid), vector icon only. Its core is 64-bit ARM only: no entry on other phones.
        if (isMameSupported()) listOf(
            AppEntry(
                "MAME", ctx.packageName, BUILTIN_CLS_MAME,
                BuiltInIconDrawable(MAME_PATH, Color.parseColor("#F25F5C"), evenOdd = true),
                section = "mame"
            )
        ) else emptyList()
    ) + (
        // Built-in Podroid app (:podroid module, com.excp.podroid.MainActivity), vector icon only. Its VM files are 64-bit ARM only: no entry on other phones.
        if (isPodroidSupported()) listOf(
            AppEntry(
                PODROID_NAME, ctx.packageName, BUILTIN_CLS_PODROID,
                BuiltInIconDrawable(PODROID_PATH, Color.parseColor("#4DD0A1"), evenOdd = true),
                section = "podroid"
            )
        ) else emptyList()
    ) + (
        // Built-in Ananbox (:ananbox module), Android 11+ and 64-bit only
        if (isAnanboxSupported()) listOf(
            AppEntry(
                ANANBOX_NAME, ctx.packageName, BUILTIN_CLS_ANANBOX,
                BuiltInIconDrawable(ANANBOX_PATH, Color.parseColor("#A4C639"), evenOdd = true),
                section = "ananbox"
            )
        ) else emptyList()
    ) + (
        // Built-in AOSP Pocket (:aosppocket module), Android 9+ and 64-bit only
        if (isAospPocketSupported()) listOf(
            AppEntry(
                AOSPPOCKET_NAME, ctx.packageName, BUILTIN_CLS_AOSPPOCKET,
                BuiltInIconDrawable(AOSPPOCKET_PATH, Color.parseColor("#3DDC84"), evenOdd = true),
                section = "aosppocket"
            )
        ) else emptyList()
    ) + (
        // Built-in Renjana (:renjana module)
        if (isRenjanaSupported()) listOf(
            AppEntry(
                RENJANA_NAME, ctx.packageName, BUILTIN_CLS_RENJANA,
                BuiltInIconDrawable(RENJANA_PATH, Color.parseColor("#B388FF")),
                section = "renjana"
            )
        ) else emptyList()
    ) + (
        // Built-in Storage Studio app (:storagestudio module, com.snatik.storage.app.MainActivity), vector icon only. Needs Android 9 (API 28): no entry on older phones.
        if (isStorageStudioSupported()) listOf(
            AppEntry(
                STUDIO_NAME, ctx.packageName, BUILTIN_CLS_STUDIO,
                BuiltInIconDrawable(STUDIO_PATH, Color.parseColor("#9B7BFF"), evenOdd = true),
                section = "storagestudio"
            )
        ) else emptyList()
    )

    /** Package of the device's default Phone / dialer app (null if none can be found). */
    private fun systemDialerPackage(): String? {
        try {
            val tm = ctx.getSystemService(Context.TELECOM_SERVICE) as? android.telecom.TelecomManager
            tm?.defaultDialerPackage?.let { if (it.isNotBlank()) return it }
        } catch (e: Throwable) { }
        return try {
            pm.resolveActivity(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        } catch (e: Throwable) { null }
    }

    @Suppress("DEPRECATION")
    private fun query(): List<AppEntry> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val res = if (Build.VERSION.SDK_INT >= 33)
            pm.queryIntentActivities(i, PackageManager.ResolveInfoFlags.of(0L))
        else pm.queryIntentActivities(i, 0)
        val dialerPkg = systemDialerPackage()
        var phoneKey: String? = null
        val list = res.asSequence()
            .filter { it.activityInfo != null && it.activityInfo.packageName != ctx.packageName }
            .map {
                val pkg = it.activityInfo.packageName
                if (pkg == dialerPkg && phoneKey == null) {
                    // The system Phone app replaces the built-in Phone: real app, built-in vector icon.
                    phoneKey = "$pkg/${it.activityInfo.name}"
                    AppEntry(
                        "Phone", pkg, it.activityInfo.name,
                        BuiltInIconDrawable(PHONE_PATH, Color.parseColor("#6CCB5F"))
                    )
                } else AppEntry(it.loadLabel(pm).toString(), pkg, it.activityInfo.name, it.loadIcon(pm))
            }
            .plus(builtInApps())
            .distinctBy { it.key }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            .toList()
        systemPhoneKey = phoneKey
        return list
    }

    /** Old installs pinned / hid the built-in Phone: move that pin (same position) to the system Phone app. */
    private fun migrateBuiltInPhone() {
        val old = "${ctx.packageName}/$BUILTIN_CLS_PHONE"
        val sys = systemPhoneKey
        val at = pinnedKeys.indexOf(old)
        if (at >= 0) {
            pinnedKeys.removeAt(at)
            if (sys != null && !pinnedKeys.contains(sys)) pinnedKeys.add(at.coerceAtMost(pinnedKeys.size), sys)
            save()
        }
        if (hiddenKeys.remove(old)) {
            if (sys != null) hiddenKeys.add(sys)
            saveHidden()
        }
    }

    private fun defaultPins(list: List<AppEntry>): List<String> {
        val out = LinkedHashSet<String>()
        list.firstOrNull { it.isBuiltIn && it.section == "files" }?.let { out.add(it.key) }
        list.firstOrNull { it.isBuiltIn && it.section == "browser" }?.let { out.add(it.key) }
        systemPhoneKey?.let { k -> list.firstOrNull { it.key == k }?.let { out.add(it.key) } }
        list.firstOrNull { it.isBuiltIn && it.section == "sms" }?.let { out.add(it.key) }
        list.firstOrNull { it.isBuiltIn && it.section == "notifications" }?.let { out.add(it.key) }
        list.firstOrNull { it.isBuiltIn && it.section == "calculator" }?.let { out.add(it.key) }
        for (p in PREFERRED) {
            list.firstOrNull { it.pkg == p }?.let { out.add(it.key) }
            if (out.size >= DEFAULT_COUNT) break
        }
        for (a in list) {
            if (out.size >= DEFAULT_COUNT) break
            out.add(a.key)
        }
        return out.toList()
    }

    private fun save() {
        prefs.edit().putString(KEY_PINNED, pinnedKeys.joinToString("\n")).apply()
    }

    private fun saveHidden() {
        prefs.edit().putString(KEY_HIDDEN, hiddenKeys.joinToString("\n")).apply()
    }

    /** Pinned apps, in order, excluding hidden ones. */
    fun pinned(): List<AppEntry> {
        val map = apps.associateBy { it.key }
        return pinnedKeys.mapNotNull { map[it] }.filter { it.key !in hiddenKeys }
    }

    // ── Recent apps: most recently opened from Start first; pinned / hidden apps are left out ──
    fun recent(): List<AppEntry> {
        val map = apps.associateBy { it.key }
        return recentKeys.mapNotNull { map[it] }
            .filter { it.key !in hiddenKeys && it.key !in pinnedKeys }
    }

    fun addRecent(e: AppEntry) {
        recentKeys.remove(e.key)
        recentKeys.add(0, e.key)
        while (recentKeys.size > MAX_RECENT) recentKeys.removeAt(recentKeys.size - 1)
        saveRecent()
    }

    fun removeRecent(e: AppEntry) {
        if (recentKeys.remove(e.key)) saveRecent()
    }

    private fun saveRecent() {
        prefs.edit().putString(KEY_RECENT, recentKeys.joinToString("\n")).apply()
    }

    // ── Hidden apps (Step 4.3) ───────────────────────────────────
    fun isHidden(e: AppEntry): Boolean = hiddenKeys.contains(e.key)

    /** Hiding also removes the app from Pinned. */
    fun hide(e: AppEntry) {
        unpin(e)
        if (hiddenKeys.add(e.key)) saveHidden()
    }

    fun unhide(e: AppEntry) {
        if (hiddenKeys.remove(e.key)) saveHidden()
    }

    fun visibleApps(): List<AppEntry> = apps.filter { it.key !in hiddenKeys }

    fun hiddenApps(): List<AppEntry> = apps.filter { it.key in hiddenKeys }

    fun isPinned(e: AppEntry): Boolean = pinnedKeys.contains(e.key)

    fun pin(e: AppEntry) {
        if (!pinnedKeys.contains(e.key)) { pinnedKeys.add(e.key); save() }
    }

    fun unpin(e: AppEntry) {
        if (pinnedKeys.remove(e.key)) save()
    }

    fun togglePin(e: AppEntry): Boolean {
        if (isPinned(e)) unpin(e) else pin(e)
        return isPinned(e)
    }

    fun moveToFront(e: AppEntry) {
        if (pinnedKeys.remove(e.key)) { pinnedKeys.add(0, e.key); save() }
    }
}
