package com.srizwan.video.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Subtitle (.srt) files for the player.
 *
 * A picked file (any storage provider) or the file that sits beside the video is copied into the app's cache as clean
 * UTF-8 without a BOM (UTF-16 and the old Windows code page are converted), so the player reads it the same way
 * everywhere, the file stays readable after the picker closes, and the floating window / background service can use it.
 * Everything here reads and writes files: call it from a background thread.
 */
object SubtitleFiles {

    /** A subtitle ready for the player: the cleaned copy and the name to show. */
    class Result(val file: File, val name: String)

    private const val MAX_BYTES = 4 * 1024 * 1024
    private const val DIR = "vp_subs"
    private const val KEEP = 24

    /** Copies the picked [uri] into the cache. Null when it cannot be read or is not a subtitle file. */
    fun importUri(context: Context, uri: Uri): Result? {
        return try {
            val app = context.applicationContext
            val bytes = app.contentResolver.openInputStream(uri)?.use { readLimited(it) } ?: return null
            val name = displayName(app, uri) ?: uri.lastPathSegment?.substringAfterLast('/') ?: "subtitle.srt"
            Result(store(app, bytes, uri.toString()) ?: return null, name)
        } catch (e: Throwable) {
            null
        }
    }

    /**
     * The subtitle that belongs to the video at [source] (a file path, or a content / file
     * uri of a local file): `Name.srt` or `Name.<tag>.srt` in the same folder. Null for a web link, or when there is none.
     */
    fun sidecarFor(context: Context, source: String): Result? {
        return try {
            val s = localPath(context, source.trim()) ?: return null
            val file = findBeside(File(s)) ?: return null
            if (file.length() > MAX_BYTES) return null
            val bytes = file.inputStream().use { readLimited(it) }
            Result(store(context.applicationContext, bytes, file.absolutePath + file.lastModified()) ?: return null, file.name)
        } catch (e: Throwable) {
            null
        }
    }

    private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "ts", "flv", "wmv", "mpg", "mpeg")
    private val SEPARATORS = Regex("[\\s._\\-]+")

    /** Case and the separators (space . _ -) do not matter when names are compared. */
    private fun norm(name: String) = name.lowercase().replace(SEPARATORS, " ").trim()

    /** True when [sub] is [video] itself, or [video] followed by a tag: "Name.English", "Name_bn", "Name (1)". */
    private fun belongs(sub: String, video: String) =
        video.isNotEmpty() && sub.startsWith(video) && (sub.length == video.length || sub[video.length] in " ([{")

    /**
     * The .srt in the video's folder that carries the video's name. The exact name wins, then Bangla, then English,
     * then any other tag. A subtitle that fits a longer video name in the folder is left to that video.
     */
    private fun findBeside(video: File): File? {
        val dir = video.parentFile ?: return null
        val base = video.nameWithoutExtension
        // a folder that cannot be listed: only the exact name can be tried
        val all = dir.listFiles()
            ?: return File(dir, "$base.srt").takeIf { it.isFile && it.canRead() }
        val key = norm(base)
        val longer = all.filter { it.extension.lowercase() in VIDEO_EXT }
            .map { norm(it.nameWithoutExtension) }
            .filter { it.length > key.length }
        fun rank(f: File): Int {
            val tag = norm(f.nameWithoutExtension).removePrefix(key)
            val words = tag.split(' ', '(', ')', '[', ']', '{', '}').filter { it.isNotEmpty() }
            return when {
                words.isEmpty() -> 0
                words.any { it == "bn" || it == "ben" || it == "bangla" || it == "bengali" } -> 1
                words.any { it == "en" || it == "eng" || it == "english" } -> 2
                else -> 3
            }
        }
        return all.filter { f ->
            val sub = norm(f.nameWithoutExtension)
            f.extension.equals("srt", ignoreCase = true) && f.isFile && f.canRead() &&
                belongs(sub, key) && longer.none { belongs(sub, it) }
        }.minWithOrNull(compareBy<File> { rank(it) }.thenBy { it.name.lowercase() })
    }

    /** The real file behind [source], or null (web link, cloud file). */
    private fun localPath(context: Context, source: String): String? {
        if (source.startsWith("/")) return source
        val uri = Uri.parse(source)
        if (uri.scheme == "file") return uri.path
        if (uri.scheme != "content") return null
        // 1) MediaStore and many file managers tell the path
        val data = runCatching {
            context.contentResolver.query(uri, arrayOf("_data"), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        if (data != null && data.startsWith("/")) return data
        // 2) otherwise ask the system which file the opened descriptor points to
        val link = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { android.system.Os.readlink("/proc/self/fd/${it.fd}") }
        }.getOrNull() ?: return null
        return link.replaceFirst(Regex("^/mnt/(user|pass_through)/\\d+/"), "/storage/")
            .replaceFirst("/mnt/media_rw/", "/storage/")
            .takeIf { it.startsWith("/storage/") }
    }

    private fun readLimited(input: java.io.InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_BYTES) throw java.io.IOException("subtitle file too large")
        }
        return out.toByteArray()
    }

    private fun displayName(context: Context, uri: Uri): String? {
        if (uri.scheme != "content") return null
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Throwable) {
            null
        }
    }

    private fun store(context: Context, bytes: ByteArray, key: String): File? {
        val text = decode(bytes)
        if (!text.contains("-->")) return null          // not a subtitle file
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        val file = File(dir, "sub_" + Integer.toHexString(key.hashCode()) + ".srt")
        file.writeText(text, Charsets.UTF_8)
        prune(dir, keep = file)
        return file
    }

    private fun prune(dir: File, keep: File) {
        val all = dir.listFiles() ?: return
        if (all.size <= KEEP) return
        all.filter { it != keep }.sortedBy { it.lastModified() }.take(all.size - KEEP).forEach { it.delete() }
    }

    private fun decode(b: ByteArray): String {
        if (b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte())
            return String(b, 3, b.size - 3, Charsets.UTF_8)
        if (b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte())
            return String(b, 2, b.size - 2, Charsets.UTF_16LE)
        if (b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte())
            return String(b, 2, b.size - 2, Charsets.UTF_16BE)
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(b)).toString()
        } catch (e: CharacterCodingException) {
            String(b, Charset.forName("windows-1252"))
        }
    }
}
