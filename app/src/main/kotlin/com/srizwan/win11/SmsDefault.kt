package com.srizwan.win11

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import java.util.UUID

/**
 * Messages: sending, and the outgoing-type helper of the chat list.
 *
 * This app is NOT a default SMS app any more (the default-SMS-app role, its banner, the SMS_DELIVER / WAP_PUSH receivers, the
 * quick-reply service and the sms: / mms: link filters were removed). It reads and sends only; the system or the app that holds the
 * SMS role keeps writing the incoming messages. Nothing in this file asks for the role.
 */

private fun smsManager(ctx: Context): SmsManager =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) ctx.getSystemService(SmsManager::class.java)
    else @Suppress("DEPRECATION") SmsManager.getDefault()

data class SmsSim(val subId: Int, val label: String)

fun smsHasPhonePermission(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

/** Active SIMs, in slot order. Empty without the phone permission. */
@SuppressLint("MissingPermission")
fun smsSims(ctx: Context): List<SmsSim> {
    if (!smsHasPhonePermission(ctx)) return emptyList()
    return try {
        ctx.getSystemService(SubscriptionManager::class.java)?.activeSubscriptionInfoList.orEmpty()
            .sortedBy { it.simSlotIndex }
            .map { SmsSim(it.subscriptionId, "SIM ${it.simSlotIndex + 1} · ${it.carrierName ?: it.displayName}") }
    } catch (_: Exception) { emptyList() }
}

/** The SIM picked in the app, else the system's default SMS SIM, else the first one. Null = let the system decide. */
fun smsSelectedSim(ctx: Context): SmsSim? {
    val sims = smsSims(ctx)
    val saved = ctx.getSharedPreferences("sms_ui", Context.MODE_PRIVATE).getInt("sim_sub", -1)
    return sims.firstOrNull { it.subId == saved }
        ?: sims.firstOrNull { it.subId == SubscriptionManager.getDefaultSmsSubscriptionId() }
        ?: sims.firstOrNull()
}

private fun smsManagerFor(ctx: Context, sim: SmsSim?): SmsManager = when {
    sim == null -> smsManager(ctx)
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> smsManager(ctx).createForSubscriptionId(sim.subId)
    else -> @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(sim.subId)
}

private fun statusIntent(ctx: Context, action: String, id: String, part: Int): PendingIntent {
    val intent = Intent(ctx, SmsStatusReceiver::class.java).setAction(action)
        .setData(Uri.parse("smsstatus://$id/$part"))
    // mutable: the system adds the delivery report to the intent
    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
    return PendingIntent.getBroadcast(ctx, 0, intent, flags)
}

/**
 * Sends [body] to [address] (long texts are split into parts) from the selected SIM and returns the id
 * under which [SmsStatus] tracks it. Throws when sending cannot start.
 */
fun smsSendAndRecord(ctx: Context, address: String, body: String): String {
    val app = ctx.applicationContext
    val sim = smsSelectedSim(app)
    val sm = smsManagerFor(app, sim)
    val parts = sm.divideMessage(body)
    val id = UUID.randomUUID().toString()
    SmsStatus.add(
        app, SmsStatus.Rec(
            id, address, body, System.currentTimeMillis(), sim?.label?.substringBefore(" ·") ?: "",
            maxOf(1, parts.size), SmsStatus.SENDING, ""
        )
    )
    try {
        if (parts.size <= 1) {
            sm.sendTextMessage(
                address, null, body,
                statusIntent(app, SmsStatus.ACTION_SENT, id, 0),
                statusIntent(app, SmsStatus.ACTION_DELIVERED, id, 0)
            )
        } else {
            val sent = ArrayList(parts.indices.map { statusIntent(app, SmsStatus.ACTION_SENT, id, it) })
            val done = ArrayList(parts.indices.map { statusIntent(app, SmsStatus.ACTION_DELIVERED, id, it) })
            sm.sendMultipartTextMessage(address, null, parts, sent, done)
        }
    } catch (e: Exception) {
        SmsStatus.fail(app, id, "could not start")
        throw e
    }
    return id
}

/** Outgoing = Sent, Outbox, Failed or Queued (drawn on the right side of the chat). */
internal fun smsIsOutgoing(type: Int): Boolean =
    type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_SENT ||
        type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_OUTBOX ||
        type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_FAILED ||
        type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_QUEUED
