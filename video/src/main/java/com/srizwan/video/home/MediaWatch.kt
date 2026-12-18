package com.srizwan.video.home

import android.content.Context
import android.database.ContentObserver
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.FileObserver
import android.os.Handler
import android.os.Looper
import java.io.File

/**
 * Tells a list screen when pictures / videos appear, change or disappear, so it reloads by itself.
 *
 *  - a [ContentObserver] on the MediaStore tables (a scan finished: camera, download, another app), and
 *  - a [FileObserver] on the folders that matter (a file was written or deleted there). A new or deleted media file is
 *    also handed to the media scanner, so MediaStore learns about it even when nobody scanned it.
 *
 * Every signal is debounced into ONE [onChange] call on the main thread. Call [start] in onStart / onResume and [stop]
 * in onStop / onPause. [setDirs] says which folders to watch (the folders of the pictures / videos on screen).
 */
class MediaWatch(
    context: Context,
    private val uris: List<Uri>,
    private val extensions: Set<String>,
    private val baseDirs: List<String>,
    private val onChange: () -> Unit
) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val observers = HashMap<String, FileObserver>()
    private var content: ContentObserver? = null
    private var dirs: Set<String> = emptySet()
    private var running = false

    private val fire = Runnable { if (running) onChange() }

    fun start() {
        if (running) return
        running = true
        val o = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) = schedule(600L)
            override fun onChange(selfChange: Boolean, uri: Uri?) = schedule(600L)
        }
        content = o
        for (u in uris) {
            try { app.contentResolver.registerContentObserver(u, true, o) } catch (_: Throwable) { }
        }
        syncDirs()
    }

    fun stop() {
        running = false
        main.removeCallbacks(fire)
        content?.let { try { app.contentResolver.unregisterContentObserver(it) } catch (_: Throwable) { } }
        content = null
        for (o in observers.values) try { o.stopWatching() } catch (_: Throwable) { }
        observers.clear()
    }

    /** The folders to watch besides the base folders (at most [MAX_DIRS] in all). */
    fun setDirs(folders: Collection<String>) {
        dirs = LinkedHashSet(folders)
        if (running) syncDirs()
    }

    private fun schedule(delayMs: Long) {
        main.removeCallbacks(fire)
        main.postDelayed(fire, delayMs)
    }

    private fun syncDirs() {
        val want = LinkedHashSet<String>()
        for (d in baseDirs) want.add(d)
        for (d in dirs) { if (want.size >= MAX_DIRS) break; want.add(d) }
        // drop what is not wanted any more
        val it = observers.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in want) {
                try { e.value.stopWatching() } catch (_: Throwable) { }
                it.remove()
            }
        }
        for (d in want) {
            if (d in observers) continue
            val dir = File(d)
            if (!dir.isDirectory) continue
            val o = watcher(d)
            try {
                o.startWatching()
                observers[d] = o
            } catch (_: Throwable) { }
        }
    }

    @Suppress("DEPRECATION")
    private fun watcher(path: String): FileObserver {
        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or FileObserver.MOVED_FROM or
            FileObserver.DELETE or FileObserver.CREATE
        return object : FileObserver(path, mask) {
            override fun onEvent(event: Int, name: String?) {
                if (name == null || name.startsWith(".")) return
                val ext = name.substringAfterLast('.', "").lowercase()
                if (ext !in extensions) return
                val e = event and FileObserver.ALL_EVENTS
                val changed = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO or
                    FileObserver.MOVED_FROM or FileObserver.DELETE
                if ((e and changed) != 0) {
                    try { MediaScannerConnection.scanFile(app, arrayOf("$path/$name"), null, null) } catch (_: Throwable) { }
                }
                main.post { if (running) schedule(700L) }
            }
        }
    }

    private companion object {
        const val MAX_DIRS = 48
    }
}

/** The folders where new videos usually appear (watched even before the first load finishes). */
object MediaDirs {
    @Suppress("DEPRECATION")
    fun videos(): List<String> {
        val root = try { android.os.Environment.getExternalStorageDirectory().absolutePath } catch (_: Throwable) { return emptyList() }
        return listOf("Movies", "DCIM", "DCIM/Camera", "Download", "Video", "Videos").map { "$root/$it" }
    }
}

/** Video file types the list watches (a new or deleted file of these types is handed to the media scanner). */
internal val VIDEO_EXTENSIONS: Set<String> =
    setOf("mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "flv", "wmv", "mpg", "mpeg", "ogv")
