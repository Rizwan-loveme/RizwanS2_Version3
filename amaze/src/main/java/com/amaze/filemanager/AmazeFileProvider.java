package com.amaze.filemanager;

import androidx.core.content.FileProvider;

/**
 * Win11: Amaze's own FileProvider class. Upstream's manifest uses androidx.core.content.FileProvider with the authority
 * "${applicationId}" and its code asks for exactly that authority (FileProvider.getUriForFile(context, context.getPackageName(), file)).
 * The manifest merger treats two {@code <provider>} entries with the same class name as one element and fails when their
 * authorities differ, so Amaze gets its own subclass (same trick as Seal's SealFileProvider).
 */
public class AmazeFileProvider extends FileProvider {}
