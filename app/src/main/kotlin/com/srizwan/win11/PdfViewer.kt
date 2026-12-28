package com.srizwan.win11

import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.text.InputType
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.*
import com.srizwan.chooser.openwith.OpenWith
import java.io.File
import java.util.concurrent.Executors

/** "Open with": built-in screen, the in-app browser, or another app. */
internal fun MainActivity.showOpenChooser(file: File) {
    val items = arrayOf("Built-in viewer", "Open in browser", "Another app")
    W11Dialog.Builder(this).setTitle(file.name).setItems(items) { _, i ->
        when (i) {
            0 -> if (file.name.endsWith(".pdf", true)) openPdfFile(file) else openFile(file)
            1 -> openFileInBrowser(file)
            else -> OpenWith.show(this, file)
        }
    }.show()
}

/**
 * The built-in PDF viewer is OpenManager's (:openmanager): pinch zoom, reading themes, view modes, go to page,
 * copy text, document info, share, resume. The small reader below is used only if it cannot be started.
 */
internal fun MainActivity.openPdfFile(file: File) {
    if (!openInOmPdfViewer(Uri.fromFile(file))) openPdfSimple(file)
}

internal fun MainActivity.openInOmPdfViewer(uri: Uri): Boolean = try {
    me.zhanghai.android.files.app.OpenManagerInit.init(application)
    // explicit component of our own package, so a file:// address is allowed here
    startActivity(
        Intent(this, me.zhanghai.android.files.viewer.pdf.PdfViewerActivity::class.java)
            .setDataAndType(uri, "application/pdf")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    )
    true
} catch (e: Throwable) {
    AppLog.e("PdfViewer", "cannot start the OpenManager PDF viewer", e)
    false
}

/** Fallback: continuous scrolling reader with zoom, go to page and last page. */
private fun MainActivity.openPdfSimple(file: File) {
    val pfd: ParcelFileDescriptor
    val renderer: PdfRenderer
    try {
        pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(pfd)
    } catch (e: Exception) {
        Toast.makeText(this, "Cannot open this PDF (damaged or password protected)", Toast.LENGTH_LONG).show()
        return
    }
    val count = renderer.pageCount
    val worker = Executors.newSingleThreadExecutor() // the only thread that touches the renderer
    val prefs = getSharedPreferences("pdf_pages", 0)
    var zoom = 1f
    var closed = false
    val screen = resources.displayMetrics.widthPixels
    val list = ListView(this).apply { dividerHeight = dp(8) }
    val adapter = object : BaseAdapter() {
        override fun getCount() = count
        override fun getItem(p: Int) = p
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, old: View?, parent: ViewGroup): View {
            val image = old as? ImageView ?: ImageView(this@openPdfSimple).apply { adjustViewBounds = true }
            val width = (screen * zoom).toInt()
            val key = "$p@$width"
            image.tag = key
            image.setImageDrawable(null)
            image.minimumHeight = (width * 1.4f).toInt()
            worker.execute {
                if (closed || image.tag != key) return@execute
                try {
                    val page = renderer.openPage(p)
                    val bmp = try {
                        Bitmap.createBitmap(width, width * page.height / page.width, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    } finally { page.close() }
                    runOnUiThread { if (image.tag == key) { image.minimumHeight = 0; image.setImageBitmap(bmp) } }
                } catch (e: Throwable) { AppLog.w("PdfViewer", "page $p failed", e as? Exception) }
            }
            return image
        }
    }
    list.adapter = adapter
    val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
    val title = TextView(this).apply {
        setTextColor(Color.WHITE); setSingleLine(true); ellipsize = TextUtils.TruncateAt.MIDDLE
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val scroller = HorizontalScrollView(this).apply {
        addView(list, FrameLayout.LayoutParams(screen, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label; minWidth = 0; minimumWidth = 0; setOnClickListener { onClick() }
    }
    val bar = LinearLayout(this).apply {
        setPadding(dp(8), dp(4), dp(4), dp(4))
        addView(title)
        addView(button("Go") {
            val input = EditText(this@openPdfSimple).apply { inputType = InputType.TYPE_CLASS_NUMBER }
            android.app.AlertDialog.Builder(this@openPdfSimple).setTitle("Page 1 - $count").setView(input)
                .setPositiveButton("Go") { _, _ ->
                    input.text.toString().toIntOrNull()?.let { list.setSelection(it.coerceIn(1, count) - 1) }
                }.show()
        })
        addView(button("Zoom") {
            zoom = if (zoom >= 2f) 1f else zoom + 0.5f
            val at = list.firstVisiblePosition
            list.layoutParams = list.layoutParams.apply { width = (screen * zoom).toInt() }
            adapter.notifyDataSetChanged()
            list.setSelection(at)
        })
        addView(button("✕") { dialog.dismiss() })
    }
    list.setOnScrollListener(object : AbsListView.OnScrollListener {
        override fun onScrollStateChanged(v: AbsListView?, s: Int) {}
        override fun onScroll(v: AbsListView?, first: Int, visible: Int, total: Int) {
            title.text = "${first + 1}/$count  ${file.name}"
        }
    })
    dialog.setContentView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(bar)
        addView(scroller, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    })
    dialog.setOnDismissListener {
        prefs.edit().putInt(file.absolutePath, list.firstVisiblePosition).apply()
        closed = true
        worker.execute { try { renderer.close(); pfd.close() } catch (e: Exception) { } }
        worker.shutdown()
    }
    list.setSelection(prefs.getInt(file.absolutePath, 0))
    dialog.show()
}

/** Shows any file in a browser tab. WebView cannot draw PDF itself, so its pages are turned into pictures first. */
internal fun MainActivity.openFileInBrowser(file: File) {
    Toast.makeText(this, "Opening…", Toast.LENGTH_SHORT).show()
    Thread {
        try {
            val dir = File(cacheDir, "browser_view/${file.absolutePath.hashCode()}_${file.lastModified()}").apply { mkdirs() }
            val src = Uri.fromFile(file).toString()
            val body = when (file.extension.lowercase()) {
                "pdf" -> ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { r ->
                        val shown = minOf(r.pageCount, 100)
                        (0 until shown).joinToString("") { i ->
                            r.openPage(i).use { page ->
                                val bmp = Bitmap.createBitmap(1080, 1080 * page.height / page.width, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                File(dir, "$i.jpg").outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                                bmp.recycle()
                            }
                            "<img loading=lazy src='$i.jpg'>"
                        } + if (shown < r.pageCount) "<p>First $shown of ${r.pageCount} pages. Use the built-in viewer for the rest.</p>" else ""
                    }
                }
                "jpg", "jpeg", "png", "gif", "webp", "bmp", "svg" -> "<img src='$src'>"
                "mp4", "webm", "mkv", "3gp", "m4v", "mov" -> "<video controls autoplay src='$src'></video>"
                "mp3", "m4a", "aac", "wav", "ogg", "opus", "flac" -> "<audio controls autoplay src='$src'></audio>"
                "txt", "log", "csv", "json", "md", "xml", "kt", "java", "js", "css", "py" ->
                    if (file.length() < 2_000_000) "<pre>${TextUtils.htmlEncode(file.readText())}</pre>" else null
                else -> null
            }
            val isHtml = file.extension.lowercase() in listOf("html", "htm")
            val page = if (isHtml) file else body?.let {
                File(dir, "index.html").apply {
                    writeText("<meta charset=utf-8><meta name=viewport content='width=device-width'>" +
                        "<title>${TextUtils.htmlEncode(file.name)}</title>" +
                        "<style>body{margin:0;background:#222;color:#eee}img,video,audio{display:block;width:100%;margin-bottom:8px}pre{white-space:pre-wrap;padding:12px}</style>$it")
                }
            }
            runOnUiThread {
                if (page != null) {
                    if (shellInit) shell.closeStart(animated = false)
                    switchToSection("browser")
                    addNewTab(Uri.fromFile(page).toString())
                } else {
                    Toast.makeText(this, "The browser cannot show this type", Toast.LENGTH_SHORT).show()
                    OpenWith.show(this, file)
                }
            }
        } catch (e: Throwable) {
            runOnUiThread { Toast.makeText(this, "Cannot open in browser", Toast.LENGTH_SHORT).show() }
        }
    }.start()
}
