// Win11 code (not upstream): own subclass, so it cannot clash with another FileProvider in the merged manifest (same idea as BxFileProvider / AmazeFileProvider).
package com.dparadox.vaultx

import androidx.core.content.FileProvider

class VaultXFileProvider : FileProvider()
