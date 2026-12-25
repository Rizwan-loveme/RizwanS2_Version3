package com.srizwan.video.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * Fallback player (libVLC, software decoding) for videos that Media3 cannot decode.
 * Play / pause, seek, speed, resume position, side-by-side SRT and the next video of the list.
 * No floating popup or background playback here.
 */
class VlcPlayerActivity : AppCompatActivity() {

    private var vlc: LibVLC? = null
    private var player: MediaPlayer? = null
    private var file: ParcelFileDescriptor? = null
    private lateinit var video: VLCVideoLayout
    private lateinit var bar: LinearLayout
    private lateinit var playButton: TextView
    private lateinit var timeText: TextView
    private lateinit var seek: SeekBar
    private var source = ""
    private var queue: List<String> = emptyList()
    private var position = 0L
    private var length = 0L
    private var dragging = false
    private var hardware = false
    private lateinit var status: TextView

    private val stuck = Runnable {
        if (!hardware) {
            hardware = true
            close()
            open()
        } else {
            status.text = "VLC: this video does not start on this device"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        source = intent.getStringExtra(EXTRA_SOURCE).orEmpty()
        queue = intent.getStringArrayListExtra(EXTRA_QUEUE).orEmpty()
        if (source.isBlank()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildUi()
        position = savedInstanceState?.getLong(STATE_POSITION)
            ?: VideoPrefs.resumePosition(this, VideoEngine.keyOf(source))
    }

    private fun label(text: String, onClick: (TextView) -> Unit) = TextView(this).apply {
        this.text = text
        textSize = 18f
        setTextColor(Color.WHITE)
        val p = (14 * resources.displayMetrics.density).toInt()
        setPadding(p, p, p, p)
        setOnClickListener { onClick(this) }
    }

    private fun buildUi() {
        video = VLCVideoLayout(this)
        playButton = label("❚❚") {
            val p = player ?: return@label
            if (p.isPlaying) p.pause() else p.play()
        }
        timeText = label("0:00 / 0:00") {}
        val speed = label(VideoPrefs.speedLabel(VideoPrefs.speed(this))) { view ->
            val speeds = VideoPrefs.SPEEDS.toList()
            val next = speeds[(speeds.indexOf(VideoPrefs.speed(this)) + 1) % speeds.size]
            VideoPrefs.setSpeed(this, next)
            player?.rate = next
            view.text = VideoPrefs.speedLabel(next)
        }
        seek = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, value: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(s: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(s: SeekBar) {
                    dragging = false
                    if (length > 0) player?.setTime(length * s.progress / 1000)
                }
            })
        }
        bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0x99000000.toInt())
            fitsSystemWindows = true
            addView(playButton)
            addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(timeText)
            addView(speed)
        }
        status = label("VLC · loading…") {}
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(video, FrameLayout.LayoutParams(-1, -1))
            // a tap on the picture shows / hides the controls
            addView(View(context).apply {
                setOnClickListener { bar.visibility = if (bar.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
            }, FrameLayout.LayoutParams(-1, -1))
            addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        if (source.isNotBlank()) open()
    }

    private fun open() {
        try {
            val lib = LibVLC(this, arrayListOf("--audio-time-stretch"))
            vlc = lib
            val mp = MediaPlayer(lib)
            player = mp
            mp.attachViews(video, null, true, false)
            val uri = VideoEngine.uriOf(source)
            val media = when (uri.scheme) {
                "file" -> Media(lib, uri.path)
                "content" -> {
                    val pfd = contentResolver.openFileDescriptor(uri, "r") ?: error("cannot open")
                    file = pfd
                    Media(lib, pfd.fileDescriptor)
                }
                else -> Media(lib, uri)
            }
            media.setHWDecoderEnabled(hardware, hardware)
            if (!hardware) {
                // lighter software decoding for weak phones
                media.addOption(":avcodec-skiploopfilter=4")
                media.addOption(":avcodec-fast")
            }
            status.text = if (hardware) "VLC · trying hardware decoder…" else "VLC · loading…"
            status.visibility = View.VISIBLE
            video.postDelayed(stuck, 12000L)
            if (position > 0) media.addOption(":start-time=${position / 1000}")
            mp.media = media
            media.release()
            SubtitleFiles.sidecarFor(this, source)?.let {
                mp.addSlave(IMedia.Slave.Type.Subtitle, Uri.fromFile(it.file), true)
            }
            mp.setEventListener { e -> onEvent(e) }
            mp.play()
            mp.rate = VideoPrefs.speed(this)
        } catch (e: Throwable) {
            fail()
        }
    }

    private fun onEvent(e: MediaPlayer.Event) {
        when (e.type) {
            MediaPlayer.Event.Playing -> playButton.text = "❚❚"
            MediaPlayer.Event.Paused -> playButton.text = "▶"
            MediaPlayer.Event.Vout -> if (e.voutCount > 0) {
                video.removeCallbacks(stuck)
                status.visibility = View.GONE
            }
            MediaPlayer.Event.LengthChanged -> length = e.lengthChanged
            MediaPlayer.Event.TimeChanged -> {
                position = e.timeChanged
                if (!dragging && length > 0) seek.progress = (position * 1000 / length).toInt()
                timeText.text = "${format(position)} / ${format(length)}"
            }
            MediaPlayer.Event.EndReached -> {
                position = length
                val next = queue.getOrNull(queue.indexOf(source).let { if (it < 0) queue.size else it + 1 })
                // the next video goes to the normal player first
                if (next != null) VideoPlayerActivity.start(this, next, null, queue)
                finish()
            }
            MediaPlayer.Event.EncounteredError -> fail()
        }
    }

    private fun fail() {
        Toast.makeText(this, "Could not play this video", Toast.LENGTH_LONG).show()
        finish()
    }

    private fun format(ms: Long): String {
        val t = ms / 1000
        val mmss = String.format(java.util.Locale.US, "%02d:%02d", t / 60 % 60, t % 60)
        return if (t >= 3600) "${t / 3600}:$mmss" else mmss
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_POSITION, position)
    }

    override fun onStop() {
        close()
        super.onStop()
    }

    private fun close() {
        video.removeCallbacks(stuck)
        if (player != null) VideoPrefs.setResumePosition(this, VideoEngine.keyOf(source), position, length)
        player?.setEventListener(null)
        player?.stop()
        player?.detachViews()
        player?.release()
        player = null
        vlc?.release()
        vlc = null
        runCatching { file?.close() }
        file = null
    }

    companion object {
        private const val EXTRA_SOURCE = "vlc_source"
        private const val EXTRA_QUEUE = "vlc_queue"
        private const val STATE_POSITION = "vlc_position"

        fun intent(context: Context, source: String, title: String?, queue: List<String>): Intent =
            Intent(context, VlcPlayerActivity::class.java)
                .putExtra(EXTRA_SOURCE, source)
                .putExtra(Intent.EXTRA_TITLE, title)
                .putStringArrayListExtra(EXTRA_QUEUE, ArrayList(queue))
    }
}
