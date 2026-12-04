package com.snatik.storage.app

import android.app.Application
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.request.crossfade
import coil3.video.VideoFrameDecoder
import com.snatik.storage.app.di.appModule
import com.snatik.storage.app.ui.components.AppIconFetcher
import com.snatik.storage.app.ui.components.AppIconKeyer
import com.snatik.storage.core.apps.AppEventLog
import com.snatik.storage.core.shell.PrivilegeManager
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.core.context.startKoin

/**
 * Start-up of Storage Studio inside the Win11 launcher process: what upstream's StorageApp (an Application class) does in onCreate.
 * The launcher's App.kt calls [init] once, AFTER SealInit.init (SealInit starts Koin only when nobody has, so Seal must go first).
 *
 *  - Koin: Studio's appModule is loaded into the running Koin (SealInit already started it), or Koin is started here when it is not running
 *  - Coil 3: upstream's image loader (app icons, video frames, GIF, RAW) is installed as the singleton loader with SingletonImageLoader.setSafe;
 *    the Application class cannot implement SingletonImageLoader.Factory because it is Amaze's AppConfig. :seal uses Coil 2 (package coil), the two do not meet.
 *  - PrivilegeManager (Shizuku / root), the periodic app-event log and its first reconcile, exactly as upstream StorageApp
 *
 * Storage Studio needs Android 9 (API 28): the module has minSdk 28 and :app's manifest overrides that check (tools:overrideLibrary). Below API 28 [init] does nothing
 * and [isSupported] is false, the Start menu / Home hooks (step 5) use it to show "needs Android 9" instead of opening the app.
 */
object StorageStudioInit {
    private val started = AtomicBoolean(false)

    /** Storage Studio can run on this device (API 28+). */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= 28

    /** Safe to call more than once; only the first call does work. Throws what upstream's start-up throws, the caller logs it. */
    fun init(app: Application) {
        if (!isSupported) return
        if (!started.compareAndSet(false, true)) return

        if (GlobalContext.getOrNull() == null) {
            startKoin {
                androidLogger()
                androidContext(app)
                modules(appModule)
            }
        } else {
            loadKoinModules(appModule)
        }

        SingletonImageLoader.setSafe { context -> newImageLoader(context, app) }

        val koin = GlobalContext.get()
        koin.get<PrivilegeManager>().start()
        // App-event history: reconcile once now (catches changes since last launch) and keep a periodic background job running (upstream StorageApp does the same)
        AppEventLog.schedule(app)
        val log = koin.get<AppEventLog>()
        koin.get<CoroutineScope>().launch { runCatching { log.reconcile() } }
    }

    private fun newImageLoader(context: PlatformContext, app: Application): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(VideoFrameDecoder.Factory())
                add(AnimatedImageDecoder.Factory())
                add(AppIconFetcher.Factory(app))
                add(com.snatik.storage.app.feature.media.RawImageFetcher.Factory())
                add(com.snatik.storage.app.feature.media.RawImageKeyer())
                add(AppIconKeyer())
            }
            .crossfade(true)
            .build()
}
