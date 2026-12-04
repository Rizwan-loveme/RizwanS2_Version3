package com.snatik.storage.app

import androidx.core.content.FileProvider

/**
 * Storage Studio's own FileProvider subclass (authority "${applicationId}.storagestudio.provider", paths @xml/ss_provider_paths).
 * Every module of this project declares its own subclass (SealFileProvider, ChooserFileProvider, GalleryFileProvider ...): the manifest merger treats two
 * <provider> entries with the same class name as one element and fails on different authorities. Intents.kt (patched by tools/prepare-upstream.py)
 * asks for "<package>.storagestudio.provider".
 */
class StorageStudioFileProvider : FileProvider()
