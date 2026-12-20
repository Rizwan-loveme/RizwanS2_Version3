package com.srizwan.win11

import android.content.Context
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager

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

/**
 * Sends [body] to [address] (long texts are split into parts). Throws when sending cannot start.
 * The name is kept from the old version so the caller (SmsUi.kt) does not change; nothing is written to the SMS provider here.
 */
fun smsSendAndRecord(ctx: Context, address: String, body: String) {
    val sm = smsManager(ctx.applicationContext)
    val parts = sm.divideMessage(body)
    if (parts.size <= 1) {
        sm.sendTextMessage(address, null, body, null, null)
    } else {
        sm.sendMultipartTextMessage(address, null, parts, null, null)
    }
}

/** Outgoing = Sent, Outbox, Failed or Queued (drawn on the right side of the chat). */
internal fun smsIsOutgoing(type: Int): Boolean =
    type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_SENT ||
        type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_OUTBOX ||
        type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_FAILED ||
        type == Telephony.TextBasedSmsColumns.MESSAGE_TYPE_QUEUED
