package com.srizwan.whatsapp

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject

/**
 * The built-in WhatsApp Web screen: a slim top bar (back, title with the unread count, reload, menu) and the page below it.
 * The page itself is owned by [WaWeb] and survives this screen; [WaService] keeps it running in the background for notifications.
 */
class WhatsAppActivity : AppCompatActivity(), WaUi {

    private lateinit var root: LinearLayout
    private lateinit var host: FrameLayout
    private lateinit var progress: ProgressBar
    private lateinit var titleView: TextView
    private lateinit var errorBox: LinearLayout
    private var web: WebView? = null

    private var customView: View? = null
    private var customCb: WebChromeClient.CustomViewCallback? = null

    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var pendingWebReq: PermissionRequest? = null
    private var pendingGeo: Pair<String, GeolocationPermissions.Callback>? = null
    private var loadFailed = false

    // ── result launchers (registered before the screen starts) ──────

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = fileCb
        fileCb = null
        cb?.onReceiveValue(
            if (r.resultCode == Activity.RESULT_OK) WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data) else null
        )
    }

    private val firstRunPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        askBatteryOnce()
    }

    private val menuPerms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        // A permission that is still missing and that Android will not ask for again: the app settings are the only way left.
        if (allRuntimePermissions().any { !granted(it) && !shouldShowRequestPermissionRationale(it) }) openAppSettings()
    }

    private val webPermLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val req = pendingWebReq ?: return@registerForActivityResult
        pendingWebReq = null
        val ok = req.resources.filter { webResourceGranted(it) }
        if (ok.isEmpty()) req.deny() else req.grant(ok.toTypedArray())
    }

    private val geoLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val p = pendingGeo ?: return@registerForActivityResult
        pendingGeo = null
        val ok = res.values.any { it } || hasLocation()
        p.second.invoke(p.first, ok, false)
    }

    // ── lifecycle ────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        buildUi()
        WaNotifier.ensureChannels(this)
        WaWeb.ui = this
        attachWeb()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val w = web
                when {
                    customView != null -> hideCustomView()
                    w != null && w.canGoBack() -> w.goBack()
                    else -> finish()
                }
            }
        })
        if (WaPrefs.keepAlive(this)) WaService.start(this)
        if (!WaPrefs.permsAsked(this)) {
            WaPrefs.setPermsAsked(this, true)
            firstRunPerms.launch(allRuntimePermissions().toTypedArray())
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val url = i.getStringExtra(EXTRA_URL)
        if (!url.isNullOrEmpty()) {
            i.removeExtra(EXTRA_URL)
            if (Uri.parse(url).host == WaWeb.HOST) web?.loadUrl(url)
        }
        val key = i.getStringExtra(EXTRA_KEY)
        if (!key.isNullOrEmpty()) {
            i.removeExtra(EXTRA_KEY)
            // A tap on a message notification: run the page's own click handler for it (opens that chat).
            web?.postDelayed({ web?.evaluateJavascript("window.__waNotifClick&&window.__waNotifClick(${JSONObject.quote(key)})", null) }, 400)
        }
    }

    override fun onResume() {
        super.onResume()
        WaWeb.activityResumed = true
        web?.onResume()
        web?.resumeTimers()
        WaNotifier.clearMessages(this)
        if (WaPrefs.keepAlive(this) && !WaService.running) WaService.start(this)
    }

    override fun onPause() {
        WaWeb.activityResumed = false
        super.onPause()
    }

    override fun onStop() {
        // Without the background option the page sleeps when the screen is left.
        if (!WaPrefs.keepAlive(this)) web?.onPause()
        super.onStop()
    }

    override fun onDestroy() {
        hideCustomViewQuiet()
        fileCb?.onReceiveValue(null); fileCb = null
        pendingWebReq?.deny(); pendingWebReq = null
        pendingGeo?.let { it.second.invoke(it.first, false, false) }; pendingGeo = null
        if (WaWeb.ui === this) WaWeb.ui = null
        WaWeb.detach(applicationContext)
        web = null
        if (isFinishing && !WaPrefs.keepAlive(this)) WaWeb.destroy()
        super.onDestroy()
    }

    private fun attachWeb() {
        web = WaWeb.attach(this, host)
    }

    // ── UI ───────────────────────────────────────────────────────────

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun icon(res: Int, desc: Int, onClick: () -> Unit) = ImageButton(this).apply {
        setImageResource(res)
        contentDescription = getString(desc)
        setBackgroundResource(android.R.drawable.list_selector_background)
        setColorFilter(ContextCompat.getColor(context, R.color.wa_text))
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        setOnClickListener { onClick() }
    }

    private fun buildUi() {
        val bar = ContextCompat.getColor(this, R.color.wa_bar)
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bar)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bar)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        }
        titleView = TextView(this).apply {
            text = getString(R.string.wa_title)
            setTextColor(ContextCompat.getColor(context, R.color.wa_text))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        top.addView(icon(R.drawable.wa_ic_back, R.string.wa_back) { finish() })
        top.addView(titleView)
        top.addView(icon(R.drawable.wa_ic_refresh, R.string.wa_reload) { hideError(); WaWeb.reload() })
        val more = icon(R.drawable.wa_ic_more, R.string.wa_more) { }
        more.setOnClickListener { showMenu(more) }
        top.addView(more)
        root.addView(top)

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(context, R.color.wa_accent))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3))
        }
        root.addView(progress)

        host = FrameLayout(this).apply {
            setBackgroundColor(ContextCompat.getColor(context, R.color.wa_bg))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        errorBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(context, R.color.wa_bg))
            visibility = View.GONE
            isClickable = true
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(TextView(context).apply {
                text = getString(R.string.wa_offline)
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(context, R.color.wa_text_dim))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            })
            addView(Button(context).apply {
                text = getString(R.string.wa_retry)
                setOnClickListener { hideError(); WaWeb.reload() }
            })
        }
        host.addView(errorBox, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(host)
        setContentView(root)

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }
        WindowInsetsControllerCompat(window, root).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }

    private fun showError() {
        loadFailed = true
        errorBox.visibility = View.VISIBLE
    }

    private fun hideError() {
        loadFailed = false
        errorBox.visibility = View.GONE
    }

    // ── menu ─────────────────────────────────────────────────────────

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        val menu = m.menu
        menu.add(0, 1, 0, R.string.wa_menu_desktop).apply { isCheckable = true; isChecked = WaPrefs.desktopSite(this@WhatsAppActivity) }
        menu.add(0, 2, 1, R.string.wa_menu_keep).apply { isCheckable = true; isChecked = WaPrefs.keepAlive(this@WhatsAppActivity) }
        menu.add(0, 3, 2, R.string.wa_menu_preview).apply { isCheckable = true; isChecked = WaPrefs.showPreview(this@WhatsAppActivity) }
        if (WaPrefs.keepAlive(this)) {
            menu.add(0, 4, 3, R.string.wa_menu_boot).apply { isCheckable = true; isChecked = WaPrefs.startOnBoot(this@WhatsAppActivity) }
        }
        menu.add(0, 5, 4, R.string.wa_menu_perms)
        if (!ignoringBattery()) menu.add(0, 6, 5, R.string.wa_menu_battery)
        menu.add(0, 7, 6, R.string.wa_menu_notif)
        menu.add(0, 8, 7, R.string.wa_menu_logout)
        menu.add(0, 9, 8, R.string.wa_menu_exit)
        m.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> { WaPrefs.setDesktopSite(this, !WaPrefs.desktopSite(this)); WaWeb.applyLayout(this); WaWeb.reload() }
                2 -> {
                    val v = !WaPrefs.keepAlive(this)
                    WaPrefs.setKeepAlive(this, v)
                    if (v) WaService.start(this) else WaService.stop(this)
                }
                3 -> WaPrefs.setShowPreview(this, !WaPrefs.showPreview(this))
                4 -> WaPrefs.setStartOnBoot(this, !WaPrefs.startOnBoot(this))
                5 -> showPermissionsDialog()
                6 -> requestBatteryExemption()
                7 -> openNotificationSettings()
                8 -> confirmLogout()
                9 -> exitAll()
            }
            true
        }
        m.show()
    }

    private fun exitAll() {
        WaService.stop(this)
        WaNotifier.clearMessages(this)
        WaWeb.detach(applicationContext)
        web = null
        WaWeb.destroy()
        finish()
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setTitle(R.string.wa_logout_title)
            .setMessage(R.string.wa_logout_msg)
            .setPositiveButton(R.string.wa_ok) { _, _ ->
                WaWeb.clearWhatsAppData { WaWeb.existing()?.loadUrl(WaWeb.HOME_URL) }
            }
            .setNegativeButton(R.string.wa_cancel, null)
            .show()
    }

    private fun openNotificationSettings() {
        try {
            val i = if (Build.VERSION.SDK_INT >= 26)
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, WaNotifier.CH_MESSAGES)
            else appSettingsIntent()
            startActivity(i)
        } catch (_: Throwable) {
            openAppSettings()
        }
    }

    // ── permissions ──────────────────────────────────────────────────

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun hasLocation() = granted(Manifest.permission.ACCESS_FINE_LOCATION) || granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun allRuntimePermissions(): List<String> = buildList {
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
    }

    private fun ignoringBattery(): Boolean =
        (getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isIgnoringBatteryOptimizations(packageName) ?: true

    private fun appSettingsIntent() =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

    private fun openAppSettings() {
        try { startActivity(appSettingsIntent()) } catch (_: Throwable) {}
    }

    private fun showPermissionsDialog() {
        fun line(label: Int, ok: Boolean) = (if (ok) "✓  " else "✗  ") + getString(label)
        val notifOk = Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS)
        val lines = listOf(
            line(R.string.wa_perm_notifications, notifOk),
            line(R.string.wa_perm_camera, granted(Manifest.permission.CAMERA)),
            line(R.string.wa_perm_mic, granted(Manifest.permission.RECORD_AUDIO)),
            line(R.string.wa_perm_location, hasLocation()),
            line(R.string.wa_perm_battery, ignoringBattery())
        )
        val missing = allRuntimePermissions().filter { !granted(it) }
        AlertDialog.Builder(this)
            .setTitle(R.string.wa_perm_title)
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton(R.string.wa_perm_request) { _, _ ->
                if (missing.isNotEmpty()) menuPerms.launch(missing.toTypedArray())
                if (!ignoringBattery()) requestBatteryExemption()
                if (missing.isEmpty() && ignoringBattery()) Toast.makeText(this, R.string.wa_perm_all_ok, Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton(R.string.wa_perm_settings) { _, _ -> openAppSettings() }
            .setNegativeButton(R.string.wa_cancel, null)
            .show()
    }

    private fun askBatteryOnce() {
        if (ignoringBattery() || !WaPrefs.keepAlive(this)) return
        AlertDialog.Builder(this)
            .setTitle(R.string.wa_battery_title)
            .setMessage(R.string.wa_battery_msg)
            .setPositiveButton(R.string.wa_battery_allow) { _, _ -> requestBatteryExemption() }
            .setNegativeButton(R.string.wa_battery_later, null)
            .show()
    }

    private fun requestBatteryExemption() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Throwable) {
            try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Throwable) {}
        }
    }

    private fun webResourceGranted(r: String): Boolean = when (r) {
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> granted(Manifest.permission.CAMERA)
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> granted(Manifest.permission.RECORD_AUDIO)
        else -> false
    }

    // ── WaUi: what the page asks for ─────────────────────────────────

    override fun chooseFiles(cb: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        fileCb?.onReceiveValue(null)
        fileCb = cb
        return try {
            fileLauncher.launch(params.createIntent())
            true
        } catch (_: Throwable) {
            fileCb = null
            cb.onReceiveValue(null)
            Toast.makeText(this, R.string.wa_no_file_chooser, Toast.LENGTH_SHORT).show()
            true
        }
    }

    override fun onWebPermission(request: PermissionRequest) {
        val wanted = request.resources.filter {
            it == PermissionRequest.RESOURCE_VIDEO_CAPTURE || it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
        }
        if (wanted.isEmpty()) { request.deny(); return }
        val need = mutableListOf<String>()
        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in wanted && !granted(Manifest.permission.CAMERA)) need += Manifest.permission.CAMERA
        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in wanted && !granted(Manifest.permission.RECORD_AUDIO)) need += Manifest.permission.RECORD_AUDIO
        if (need.isEmpty()) { request.grant(wanted.toTypedArray()); return }
        pendingWebReq?.deny()
        pendingWebReq = request
        webPermLauncher.launch(need.toTypedArray())
    }

    override fun onWebPermissionCanceled(request: PermissionRequest) {
        if (pendingWebReq === request) pendingWebReq = null
    }

    override fun onGeolocation(origin: String, cb: GeolocationPermissions.Callback) {
        if (hasLocation()) { cb.invoke(origin, true, false); return }
        pendingGeo?.let { it.second.invoke(it.first, false, false) }
        pendingGeo = origin to cb
        geoLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    override fun showCustomView(view: View, cb: WebChromeClient.CustomViewCallback) {
        if (customView != null) { cb.onCustomViewHidden(); return }
        customView = view
        customCb = cb
        (window.decorView as ViewGroup).addView(
            view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        view.setBackgroundColor(Color.BLACK)
        root.visibility = View.INVISIBLE
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun hideCustomView() {
        val cb = customCb
        customCb = null
        hideCustomViewQuiet()
        cb?.onCustomViewHidden()
    }

    private fun hideCustomViewQuiet() {
        val v = customView ?: return
        (v.parent as? ViewGroup)?.removeView(v)
        customView = null
        if (::root.isInitialized) root.visibility = View.VISIBLE
        WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
    }

    override fun onProgress(percent: Int) {
        progress.progress = percent
        progress.visibility = if (percent in 1..99) View.VISIBLE else View.INVISIBLE
    }

    override fun onUnread(count: Int) {
        titleView.text = if (count > 0) getString(R.string.wa_title) + "  ($count)" else getString(R.string.wa_title)
    }

    override fun onLoadFailed() = showError()

    override fun onLoadOk() { if (loadFailed) hideError() }

    override fun onRendererGone() {
        // The page process died: build a fresh page into this screen.
        runOnUiThread {
            host.post {
                if (!isFinishing && !isDestroyed) attachWeb()
            }
        }
    }

    companion object {
        const val ACTION_OPEN = "com.srizwan.whatsapp.OPEN"
        const val EXTRA_KEY = "wa_key"
        const val EXTRA_URL = "wa_url"

        /** Opens the WhatsApp Web screen (optionally straight into a web.whatsapp.com address, e.g. a chat from rizwans2://whatsapp?phone=...). */
        @JvmStatic
        @JvmOverloads
        fun start(ctx: Context, url: String? = null) {
            val i = Intent(ctx, WhatsAppActivity::class.java).setAction(ACTION_OPEN)
            if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!url.isNullOrEmpty()) i.putExtra(EXTRA_URL, url)
            ctx.startActivity(i)
        }
    }
}

/** The public helper the launcher uses (WaWeb itself is internal to the module). */
object WhatsAppChat {
    /** web.whatsapp.com address of the chat with [digits] (country code first) and an optional ready-typed [text]. */
    @JvmStatic
    fun url(digits: String, text: String?): String = WaWeb.chatUrl(digits, text)
}
