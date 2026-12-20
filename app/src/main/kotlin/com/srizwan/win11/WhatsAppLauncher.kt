package com.srizwan.win11

import android.widget.Toast

// =====================================================================
// Built-in WhatsApp Web = the :whatsapp module (package com.srizwan.whatsapp, own code, a WebView client of https://web.whatsapp.com; see whatsapp/README.md).
// Opened from: the Start menu (section "whatsapp"), the Home screen icon, the terminal and the deep link rizwans2://whatsapp
// (alias rizwans2://wa; optional ?phone=<number>&text=<message> opens that chat). Message notifications come from the module's own
// foreground service, which the screen starts; nothing else of the launcher is involved.
// =====================================================================

private const val WA_LOGT = "WhatsApp"

/** The name the built-in WhatsApp Web app is shown under (Start menu, Home screen, terminal, toasts). */
internal const val WHATSAPP_NAME = "WhatsApp Web"

/**
 * Opens the WhatsApp Web screen. With [phone] (digits, country code first, other characters are dropped) the page opens that chat,
 * with [text] as the ready-typed message.
 */
internal fun MainActivity.openWhatsApp(phone: String? = null, text: String? = null) {
    try {
        val digits = phone?.filter { it.isDigit() }.orEmpty()
        val url = if (digits.isEmpty()) null else com.srizwan.whatsapp.WhatsAppChat.url(digits, text)
        com.srizwan.whatsapp.WhatsAppActivity.start(this, url)
    } catch (e: Throwable) {
        AppLog.e(WA_LOGT, "cannot open WhatsApp Web", e)
        Toast.makeText(this, "$WHATSAPP_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
