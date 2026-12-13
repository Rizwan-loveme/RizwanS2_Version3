package com.onebitmonochrome.blacksbbox.app

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.util.Log
import top.niunaijun.blackbox.BlackBoxCore

/** Engine start-up of the upstream Application class, now called by the host's Application. */
object App {

    @SuppressLint("StaticFieldLeak")
    @Volatile
    private lateinit var mContext: Context

    @JvmStatic
    fun getContext(): Context = mContext

    fun attach(app: Application, base: Context) {
        mContext = base
        safe("beforeAttach") { BlackBoxCore.get().onBeforeMainApplicationAttach(app, base) }
        safe("attach") { AppManager.doAttachBaseContext(base) }
        safe("afterAttach") { BlackBoxCore.get().onAfterMainApplicationAttach(app, base) }
    }

    fun create() {
        safe("create") { AppManager.doOnCreate(mContext) }
    }

    private inline fun safe(step: String, block: () -> Unit) {
        try { block() } catch (e: Throwable) { Log.e("BlackBox", "$step failed", e) }
    }
}
