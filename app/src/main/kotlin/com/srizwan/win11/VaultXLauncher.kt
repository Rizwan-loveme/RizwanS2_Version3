package com.srizwan.win11

import android.content.Intent
import android.widget.Toast
import com.dparadox.vaultx.VaultXInit

// =====================================================================
// Built-in Vault X app = the :vaultx module (paradox1905006/Vault-X, package com.dparadox.vaultx, GPL-3.0; sources fetched at build time,
// see vaultx/README.md and NOTICE-VaultX.md).
// Opened from: the Start menu (section "vaultx"), the Home screen icon, the terminal and the deep link rizwans2://vaultx (alias vx).
// Nothing of Vault X runs in App.onCreate: VaultXInit builds its ServiceLocator on first use (this call, or one of its services / providers).
// =====================================================================

private const val VX_LOGT = "VaultX"

/** The name the built-in Vault X app is shown under (Start menu, Home screen, terminal, toasts). */
internal const val VAULTX_NAME = "Vault X"

/** Opens Vault X's main screen. Starts the module first if nothing did yet (idempotent). */
internal fun MainActivity.openVaultX() {
    try {
        VaultXInit.init(application)
        startActivity(Intent(this, com.dparadox.vaultx.ui.MainActivity::class.java))
    } catch (e: Throwable) {
        AppLog.e(VX_LOGT, "cannot open Vault X", e)
        Toast.makeText(this, "$VAULTX_NAME error: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}
