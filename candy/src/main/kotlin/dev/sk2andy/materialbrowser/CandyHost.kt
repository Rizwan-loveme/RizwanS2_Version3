package dev.sk2andy.materialbrowser

import android.app.Application
import dev.sk2andy.materialbrowser.browser.WebContentSafeAreaSession
import dev.sk2andy.materialbrowser.browser.guest.GuestBubbleGate
import dev.sk2andy.materialbrowser.browser.guest.GuestBubbleRules
import dev.sk2andy.materialbrowser.browser.integration.devicesearch.DeviceSearchIndexer
import dev.sk2andy.materialbrowser.browser.systemwebview.GuestBubbleWebView
import dev.sk2andy.materialbrowser.data.AppLogging
import dev.sk2andy.materialbrowser.data.sync.MozillaSyncRepository

/**
 * Candy Browser as a library: the host app's Application calls [install] from onCreate, in EVERY process of the app
 * (Candy runs parts of itself in ":guestBubble", ":guestCleanup", ":engineRestart" and ":dataTransfer").
 *
 * This is upstream's CandyApplication.onCreate (same calls, same process checks), moved out of an Application subclass because a library cannot
 * own the Application. The WebContentSafeAreaSession that CandyApplication used to hold is here too (BrowserController reads it from here, see
 * tools/prepare-upstream.py). Safe to call more than once per process.
 *
 *     class App : Application() {
 *         override fun onCreate() { super.onCreate(); CandyHost.install(this) }
 *     }
 *
 * Start the browser with an explicit intent (the launcher alias is disabled in the library manifest):
 *
 *     startActivity(Intent().setClassName(packageName, "dev.sk2andy.materialbrowser.MainActivity"))
 */
object CandyHost {
    internal val webContentSafeAreaSession = WebContentSafeAreaSession()

    @Volatile
    private var installed = false

    @Synchronized
    fun install(application: Application) {
        if (installed) return
        installed = true
        val processName = Application.getProcessName()
        if (processName == application.packageName + GuestBubbleRules.GUEST_PROCESS_SUFFIX) {
            GuestBubbleWebView.initializeProcessDirectory()
        }
        GuestBubbleGate.install(application)
        if (processName == application.packageName) {
            AppLogging.initialize(application)
            MozillaSyncRepository.install(application)
            DeviceSearchIndexer.install(application)
        }
    }
}
