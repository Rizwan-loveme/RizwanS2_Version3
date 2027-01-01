package com.srizwan.headquarter

/** Own class so this provider never merges with another module's androidx FileProvider. */
class HqFileProvider : androidx.core.content.FileProvider()
