package com.srizwan.win11

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import org.json.JSONArray
import org.json.JSONObject

/** Send / delivery state of the messages sent from this app, kept in SharedPreferences. */
internal object SmsStatus {
    const val SENDING = 0
    const val SENT = 1
    const val DELIVERED = 2
    const val FAILED = 3
    const val NOT_DELIVERED = 4

    const val ACTION_SENT = "com.srizwan.win11.SMS_SENT"
    const val ACTION_DELIVERED = "com.srizwan.win11.SMS_DELIVERED"
    private const val KEEP = 300

    /** Set by the visible screen so bubbles repaint as soon as a result arrives. */
    var listener: (() -> Unit)? = null

    data class Rec(
        val id: String, val address: String, val body: String, val date: Long,
        val sim: String, val parts: Int, val state: Int, val reason: String
    )

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("sms_status", Context.MODE_PRIVATE)

    private fun key(address: String): String {
        val digits = address.filter { it.isDigit() }
        return if (digits.length >= 6) digits.takeLast(10) else address.trim().lowercase()
    }

    private fun parse(id: String, o: JSONObject) = Rec(
        id, o.optString("address"), o.optString("body"), o.optLong("date"),
        o.optString("sim"), o.optInt("parts", 1), o.optInt("state"), o.optString("reason")
    )

    private fun all(c: Context): List<Rec> = prefs(c).all.mapNotNull { (id, v) ->
        try { parse(id, JSONObject(v as String)) } catch (_: Exception) { null }
    }

    @Synchronized
    fun get(c: Context, id: String): Rec? = prefs(c).getString(id, null)?.let {
        try { parse(id, JSONObject(it)) } catch (_: Exception) { null }
    }

    @Synchronized
    fun forAddress(c: Context, address: String): List<Rec> = all(c).filter { key(it.address) == key(address) }

    @Synchronized
    fun add(c: Context, r: Rec) {
        val o = JSONObject().put("address", r.address).put("body", r.body).put("date", r.date)
            .put("sim", r.sim).put("parts", r.parts).put("state", r.state).put("reason", r.reason)
        val e = prefs(c).edit().putString(r.id, o.toString())
        all(c).sortedByDescending { it.date }.drop(KEEP - 1).forEach { e.remove(it.id) }
        e.apply()
    }

    @Synchronized
    fun removeAddress(c: Context, address: String) {
        val e = prefs(c).edit()
        forAddress(c, address).forEach { e.remove(it.id) }
        e.apply()
    }

    @Synchronized
    fun fail(c: Context, id: String, reason: String) = update(c, id) { it.put("state", FAILED).put("reason", reason) }

    /** One part of a message was handed to the network: SENT only when every part is. */
    @Synchronized
    fun partSent(c: Context, id: String, part: Int) = update(c, id) { o ->
        if (addPart(o, "sentParts", part) >= o.optInt("parts", 1) && o.optInt("state") == SENDING) o.put("state", SENT)
    }

    @Synchronized
    fun partDelivered(c: Context, id: String, part: Int) = update(c, id) { o ->
        if (addPart(o, "doneParts", part) >= o.optInt("parts", 1) && o.optInt("state") != FAILED) o.put("state", DELIVERED)
    }

    @Synchronized
    fun notDelivered(c: Context, id: String) = update(c, id) { o ->
        if (o.optInt("state") != FAILED) o.put("state", NOT_DELIVERED)
    }

    private fun addPart(o: JSONObject, name: String, part: Int): Int {
        val a = o.optJSONArray(name) ?: JSONArray()
        if ((0 until a.length()).none { a.getInt(it) == part }) a.put(part)
        o.put(name, a)
        return a.length()
    }

    private fun update(c: Context, id: String, change: (JSONObject) -> Unit) {
        val raw = prefs(c).getString(id, null) ?: return
        try {
            val o = JSONObject(raw)
            change(o)
            prefs(c).edit().putString(id, o.toString()).apply()
        } catch (_: Exception) { }
    }
}

/** Receives the radio's answers. Declared in the manifest, so it works when the screen is closed too. */
class SmsStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val seg = intent.data?.pathSegments ?: return
        val id = intent.data?.authority ?: return
        val part = seg.lastOrNull()?.toIntOrNull() ?: 0
        when (intent.action) {
            SmsStatus.ACTION_SENT ->
                if (resultCode == Activity.RESULT_OK) SmsStatus.partSent(context, id, part)
                else SmsStatus.fail(context, id, when (resultCode) {
                    SmsManager.RESULT_ERROR_NO_SERVICE -> "no service"
                    SmsManager.RESULT_ERROR_RADIO_OFF -> "airplane mode"
                    SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "limit exceeded"
                    else -> "error $resultCode"
                })
            SmsStatus.ACTION_DELIVERED -> {
                val pdu = intent.getByteArrayExtra("pdu") ?: return
                val format = intent.getStringExtra("format")
                val status = android.telephony.SmsMessage.createFromPdu(pdu, format)?.status ?: return
                if (format == "3gpp2") {
                    val errorClass = (status ushr 24) and 3
                    if (errorClass == 0) SmsStatus.partDelivered(context, id, part)
                    else if (errorClass == 3) SmsStatus.notDelivered(context, id)
                } else {
                    if (status < 0x03) SmsStatus.partDelivered(context, id, part)
                    else if (status >= 0x40) SmsStatus.notDelivered(context, id)
                }
            }
        }
        SmsStatus.listener?.invoke()
    }
}
