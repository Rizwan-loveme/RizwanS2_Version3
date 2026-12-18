// Win11 code (not upstream): the launcher has a FileProvider of its own, so Podroid's is a subclass with its own authority
// ("<package>.podroid.fileprovider", declared in this module's manifest).
package com.excp.podroid

import androidx.core.content.FileProvider

class PodroidFileProvider : FileProvider()
