package com.srizwan.whatsapp

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.Collections

/** Channels and notifications of the built-in WhatsApp Web: messages (from the page), the "running" service notice and downloads. */
internal object WaNotifier {
    const val CH_MESSAGES = "wa_messages"
    const val CH_SERVICE = "wa_service"
    const val CH_DOWNLOADS = "wa_downloads"
    const val SERVICE_ID = 7201
    private const val SUMMARY_ID = 7202
    private const val GROUP = "wa_messages_group"
    private const val GREEN = 0xFF25D366.toInt()

    /** Notification ids shown for messages (so they can be cleared when the screen is opened). */
    private val shown: MutableSet<Int> = Collections.synchronizedSet(HashSet())
    private val keyToId: MutableMap<String, Int> = Collections.synchronizedMap(HashMap())

    fun ensureChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_MESSAGES, ctx.getString(R.string.wa_chan_messages), NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                enableLights(true)
                lightColor = GREEN
                setShowBadge(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_SERVICE, ctx.getString(R.string.wa_chan_service), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_DOWNLOADS, ctx.getString(R.string.wa_chan_downloads), NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun openIntent(ctx: Context, key: String?, reqCode: Int): PendingIntent {
        val i = Intent(ctx, WhatsAppActivity::class.java)
            .setAction(WhatsAppActivity.ACTION_OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (!key.isNullOrEmpty()) i.putExtra(WhatsAppActivity.EXTRA_KEY, key)
        return PendingIntent.getActivity(ctx, reqCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** A message notification coming from the page's `new Notification(...)`. Not shown while the screen itself is in front. */
    @SuppressLint("MissingPermission")
    fun showMessage(ctx: Context, title: String, body: String, key: String, iconDataUrl: String) {
        if (WaWeb.activityResumed) return
        try {
            ensureChannels(ctx)
            val id = (if (key.isEmpty()) (title + body).hashCode() else key.hashCode()).let { if (it == SERVICE_ID || it == SUMMARY_ID) it + 1 else it }
            if (key.isNotEmpty()) keyToId[key] = id
            val text = if (WaPrefs.showPreview(ctx)) body else ctx.getString(R.string.wa_new_message)
            val b = NotificationCompat.Builder(ctx, CH_MESSAGES)
                .setSmallIcon(R.drawable.wa_ic_notification)
                .setColor(GREEN)
                .setContentTitle(title.ifEmpty { ctx.getString(R.string.wa_title) })
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(Notification.DEFAULT_ALL)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .setGroup(GROUP)
                .setContentIntent(openIntent(ctx, key, id))
            decodeIcon(iconDataUrl)?.let { b.setLargeIcon(it) }
            val summary = NotificationCompat.Builder(ctx, CH_MESSAGES)
                .setSmallIcon(R.drawable.wa_ic_notification)
                .setColor(GREEN)
                .setContentTitle(ctx.getString(R.string.wa_title))
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setContentIntent(openIntent(ctx, null, SUMMARY_ID))
                .build()
            val nm = NotificationManagerCompat.from(ctx)
            nm.notify(id, b.build())
            nm.notify(SUMMARY_ID, summary)
            shown.add(id)
        } catch (_: Throwable) {
        }
    }

    fun cancelKey(ctx: Context, key: String) {
        val id = keyToId.remove(key) ?: return
        shown.remove(id)
        try { NotificationManagerCompat.from(ctx).cancel(id) } catch (_: Throwable) {}
    }

    /** The screen is open: remove the message notifications. */
    fun clearMessages(ctx: Context) {
        try {
            val nm = NotificationManagerCompat.from(ctx)
            val ids = synchronized(shown) { shown.toList().also { shown.clear() } }
            ids.forEach { nm.cancel(it) }
            keyToId.clear()
            nm.cancel(SUMMARY_ID)
        } catch (_: Throwable) {
        }
    }

    private fun decodeIcon(dataUrl: String): Bitmap? {
        if (!dataUrl.startsWith("data:image/") || dataUrl.length > 400_000) return null
        return try {
            val comma = dataUrl.indexOf(',')
            if (comma < 0 || !dataUrl.substring(0, comma).contains("base64")) return null
            val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Throwable) {
            null
        }
    }

    /** The ongoing notice of the background service. */
    fun serviceNotification(ctx: Context): Notification {
        ensureChannels(ctx)
        val unread = WaWeb.unread
        val text = if (unread > 0) ctx.getString(R.string.wa_service_unread, unread) else ctx.getString(R.string.wa_service_text)
        val exit = PendingIntent.getService(
            ctx, 1, Intent(ctx, WaService::class.java).setAction(WaService.ACTION_EXIT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.wa_ic_notification)
            .setColor(GREEN)
            .setContentTitle(ctx.getString(R.string.wa_service_title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent(ctx, null, SERVICE_ID))
            .addAction(0, ctx.getString(R.string.wa_action_open), openIntent(ctx, null, SERVICE_ID + 10))
            .addAction(0, ctx.getString(R.string.wa_action_exit), exit)
            .build()
    }

    /** Refreshes the service notice text (the unread count changed). */
    @SuppressLint("MissingPermission")
    fun refreshService(ctx: Context) {
        if (!WaService.running) return
        try { NotificationManagerCompat.from(ctx).notify(SERVICE_ID, serviceNotification(ctx)) } catch (_: Throwable) {}
    }

    /** "Downloaded: name" with a tap that opens the file. */
    @SuppressLint("MissingPermission")
    fun downloaded(ctx: Context, name: String, uri: Uri?, mime: String) {
        try {
            ensureChannels(ctx)
            val b = NotificationCompat.Builder(ctx, CH_DOWNLOADS)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(ctx.getString(R.string.wa_downloaded))
                .setContentText(name)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
            if (uri != null) {
                val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime.ifEmpty { "*/*" })
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                b.setContentIntent(PendingIntent.getActivity(ctx, uri.hashCode(), view, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            }
            NotificationManagerCompat.from(ctx).notify(("dl" + name + System.nanoTime()).hashCode(), b.build())
        } catch (_: Throwable) {
        }
    }
}
