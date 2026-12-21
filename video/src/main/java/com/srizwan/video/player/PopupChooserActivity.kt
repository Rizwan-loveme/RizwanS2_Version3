package com.srizwan.video.player

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.MimeTypeMap
import com.srizwan.chooser.picker.FilePicker
import com.srizwan.chooser.picker.FilePickerActivity
import com.srizwan.video.R
import com.srizwan.video.ui.GlassToast
import java.io.File

/**
 * Invisible helper behind the popup's chooser button (a window has no activity results of its own): opens the
 * built-in file picker for videos and audio, then plays the choice in the popup. Cancel leaves everything as it was.
 */
class PopupChooserActivity : Activity() {

    /** The popup is hidden while the picker is in front, and comes back if the picker is left (Home). */
    private val pickerWatch = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityResumed(activity: Activity) {
            if (activity is FilePickerActivity) FloatingPlayer.setHidden(true)
        }
        override fun onActivityStopped(activity: Activity) {
            if (activity is FilePickerActivity) FloatingPlayer.setHidden(false)
        }
        override fun onActivityCreated(activity: Activity, state: Bundle?) {}
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, out: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        application.registerActivityLifecycleCallbacks(pickerWatch)
        if (savedInstanceState != null) return
        try {
            startActivityForResult(
                FilePicker.intent(this, multiple = true, mimeTypes = listOf("video/*", "audio/*")), REQUEST
            )
        } catch (e: Throwable) {
            finish()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST) return
        if (resultCode == RESULT_OK) play(data)
        finish()
    }

    private fun play(data: Intent?) {
        // plain paths when the picker gives them (the .srt beside a video is then found), else the content uris
        val picked = FilePicker.paths(data).ifEmpty { FilePicker.uris(data).map { it.toString() } }
        val first = picked.firstOrNull() ?: return
        try {
            VideoEngine.setQueue(if (picked.size > 1) picked else folderOf(first), first)
            VideoEngine.load(this, first, playWhenReady = true)
            VideoEngine.setVideoEnabled(true)
            PlaybackService.start(this)
            // the popup was closed meanwhile (player freed): show it again
            if (!FloatingPlayer.isShowing) FloatingPlayer.show(applicationContext)
        } catch (e: Throwable) {
            android.util.Log.w("PopupChooser", "cannot play", e)
            GlassToast.show(applicationContext, R.drawable.vp_ic_error)
        }
    }

    /** One file picked: the files of the same kind beside it, for previous / next. */
    private fun folderOf(source: String): List<String> {
        if (!source.startsWith("/")) return emptyList()
        fun kind(f: File) = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(f.extension.lowercase())?.substringBefore('/')
        val file = File(source)
        val wanted = kind(file) ?: return emptyList()
        return file.parentFile?.listFiles()
            ?.filter { it.isFile && kind(it) == wanted }
            ?.sortedBy { it.name.lowercase() }
            ?.map { it.absolutePath }
            .orEmpty()
    }

    override fun onDestroy() {
        application.unregisterActivityLifecycleCallbacks(pickerWatch)
        FloatingPlayer.setHidden(false)
        super.onDestroy()
    }

    companion object {
        private const val REQUEST = 41

        fun intent(context: Context): Intent =
            Intent(context, PopupChooserActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
