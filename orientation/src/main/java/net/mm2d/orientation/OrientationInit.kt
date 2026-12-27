/*
 * Copyright (c) 2018 大前良介 (OHMAE Ryosuke) - MIT License.
 * Module start-up, adapted from upstream's App.onCreate for use as a library.
 */
package net.mm2d.orientation

import android.app.Application
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import net.mm2d.orientation.control.ControlStatusReceiver
import net.mm2d.orientation.control.ForegroundPackageReceiver
import net.mm2d.orientation.control.ForegroundPackageSettings
import net.mm2d.orientation.service.MainService
import net.mm2d.orientation.service.PowerConnectionReceiver
import net.mm2d.orientation.settings.PreferenceRepository
import net.mm2d.orientation.settings.WidgetSettingsRepository
import net.mm2d.orientation.tabs.CustomTabsHelper
import net.mm2d.orientation.view.notification.NotificationHelper
import net.mm2d.orientation.view.widget.CustomWidgetProvider
import net.mm2d.orientation.view.widget.WidgetProvider

object OrientationInit {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun preferenceRepository(): PreferenceRepository
        fun foregroundPackageSettings(): ForegroundPackageSettings
        fun widgetSettingsRepository(): WidgetSettingsRepository
    }

    /** Call once from the host Application.onCreate, main process only. */
    fun init(app: Application) {
        val deps = EntryPointAccessors.fromApplication(app, Dependencies::class.java)
        val preferences = deps.preferenceRepository()
        MainService.initialize(app, preferences, deps.foregroundPackageSettings())
        NotificationHelper.createChannel(app)
        CustomTabsHelper.initialize(app)
        WidgetProvider.initialize(app, preferences)
        CustomWidgetProvider.initialize(app, preferences, deps.widgetSettingsRepository())
        PowerConnectionReceiver.initialize(app, preferences)
        ControlStatusReceiver.register(app)
        ForegroundPackageReceiver.register(app)
    }
}
