package com.srizwan.whatsapp

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.media.MediaScannerConnection
import android.util.Base64
import android.webkit.MimeTypeMap
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/** Saves what WhatsApp Web downloads into Downloads/WhatsApp Web (MediaStore on Android 10+, the Downloads folder before). */
internal object WaDownloads {
    const val FOLDER = "WhatsApp Web"
    private val main = Handler(Looper.getMainLooper())

    private class Job(
        val name: String, val mime: String, val out: OutputStream,
        val uri: Uri?, val file: File?
    )

    private val jobs = ConcurrentHashMap<String, Job>()

    private fun clean(raw: String, mime: String): String {
        var n = raw.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim().trimStart('.')
        if (n.isEmpty()) n = "WhatsApp-" + System.currentTimeMillis()
        if (n.length > 120) n = n.take(120)
        if (!n.contains('.')) {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (!ext.isNullOrEmpty()) n += ".$ext"
        }
        return n
    }

    private fun mimeFor(name: String, given: String): String {
        if (given.isNotEmpty() && given != "application/octet-stream") return given
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun toast(ctx: Context, msg: String) = main.post { Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show() }

    fun begin(ctx: Context, id: String, rawName: String, rawMime: String): Boolean {
        return try {
            val name0 = clean(rawName, rawMime)
            val mime = mimeFor(name0, rawMime)
            if (Build.VERSION.SDK_INT >= 29) {
                val cv = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name0)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: return false
                val out = ctx.contentResolver.openOutputStream(uri) ?: return false
                jobs[id] = Job(name0, mime, out, uri, null)
            } else {
                val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
                dir.mkdirs()
                var f = File(dir, name0)
                var i = 1
                while (f.exists()) {
                    val base = name0.substringBeforeLast('.', name0)
                    val ext = name0.substringAfterLast('.', "")
                    f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
                    i++
                }
                jobs[id] = Job(f.name, mime, FileOutputStream(f), null, f)
            }
            true
        } catch (e: Throwable) {
            toast(ctx, ctx.getString(R.string.wa_save_failed))
            false
        }
    }

    fun chunk(ctx: Context, id: String, base64: String, last: Boolean) {
        val job = jobs[id] ?: return
        try {
            if (base64.isNotEmpty()) job.out.write(Base64.decode(base64, Base64.DEFAULT))
            if (last) finish(ctx, id, job)
        } catch (e: Throwable) {
            abort(ctx, id)
            toast(ctx, ctx.getString(R.string.wa_save_failed))
        }
    }

    private fun finish(ctx: Context, id: String, job: Job) {
        jobs.remove(id)
        try { job.out.flush(); job.out.close() } catch (_: Throwable) {}
        var openUri: Uri? = job.uri
        if (job.uri != null) {
            val cv = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            ctx.contentResolver.update(job.uri, cv, null, null)
        } else if (job.file != null) {
            MediaScannerConnection.scanFile(ctx, arrayOf(job.file.absolutePath), arrayOf(job.mime), null)
            openUri = null // before Android 10 there is no safe content address to hand to other apps
        }
        toast(ctx, ctx.getString(R.string.wa_saved, job.name))
        WaNotifier.downloaded(ctx, job.name, openUri, job.mime)
    }

    fun abort(ctx: Context, id: String) {
        val job = jobs.remove(id) ?: return
        try { job.out.close() } catch (_: Throwable) {}
        try {
            if (job.uri != null) ctx.contentResolver.delete(job.uri, null, null)
            job.file?.delete()
        } catch (_: Throwable) {}
    }
}
