package com.srizwan.chooser.picker

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.srizwan.chooser.R
import com.srizwan.chooser.data.ChooserFileProvider
import com.srizwan.chooser.data.ChooserPrefs
import com.srizwan.chooser.ui.GlassBar
import com.srizwan.chooser.ui.GlassButtons
import com.srizwan.chooser.ui.GlassDrawable
import com.srizwan.chooser.ui.GlassEmptyState
import com.srizwan.chooser.ui.GlassSheet
import com.srizwan.chooser.ui.GlassToast
import com.srizwan.chooser.ui.GlassUi
import com.srizwan.chooser.ui.VectorLabelDrawable
import com.srizwan.chooser.ui.VectorText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The own file picker (step 8): a transparent glass DIALOG card (not a full screen) with a drawer (Recent, Image, Video, Documents and every
 * storage: internal, SD card, USB), the storage roots, folders, a breadcrumb, a list or grid of the files (pictures and
 * videos show a thumbnail), recursive search, sort / hidden-files / "only the kind that was asked for" options, one-file or many-file
 * choosing, and a folder mode. Start it with [FilePicker.intent]; the result is described there.
 *
 *  - Back goes up one folder (then to the storage screen, then closes); while files are ticked it first clears the ticks; while searching it closes the search.
 *  - Single choice: tapping a file returns it. Many files: tapping ticks, the bottom bar's "Select" returns them.
 *  - Reads files with `java.io.File`, so it needs the storage access `:app` already holds. Without it the screen asks for it (an "Allow" button).
 *  - Only this app's own callers may set the start folder or use the folder mode, and only they get plain paths back ([PickerOptions.fromIntent]).
 *    Since step 9 the activity is exported with filters for `GET_CONTENT` / `OPEN_DOCUMENT` / `PICK`, so other apps list it as their file picker.
 *    A foreign caller may tick at most [MAX_FOREIGN] files at once.
 */
class FilePickerActivity : AppCompatActivity() {

    private lateinit var options: PickerOptions
    private var trusted = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var generation = 0

    /** The folder on screen; null = the storage screen (roots and usual folders). */
    private var currentDir: File? = null
    private var roots: List<PickerEntry> = emptyList()
    private var sort = PickerSort.NAME
    private var showHidden = true
    private var filterOn = false
    private var grid = false
    private var searching = false
    private var showingSearchResults = false
    private var needsPermission = false
    private var navBottom = 0
    private val selected = LinkedHashSet<String>()

    /** A drawer place (Recent / Image / Video / Documents) on screen; null = the folders. */
    private var category: PickerCategory? = null
    private var categoryCache: List<PickerEntry> = emptyList()

    private lateinit var root: FrameLayout
    private lateinit var card: FrameLayout
    private lateinit var drawer: PickerDrawer
    private lateinit var topArea: LinearLayout
    private lateinit var bar: GlassBar
    private lateinit var crumbScroll: HorizontalScrollView
    private lateinit var crumbRow: LinearLayout
    private lateinit var searchRow: LinearLayout
    private lateinit var searchField: EditText
    private lateinit var recycler: RecyclerView
    private lateinit var layoutManager: GridLayoutManager
    private lateinit var adapter: PickerAdapter
    private lateinit var empty: GlassEmptyState
    private lateinit var bottom: FrameLayout
    private lateinit var bottomText: VectorText
    private lateinit var selectButton: ImageView
    private lateinit var thumbs: PickerThumbs
    private lateinit var viewToggle: ImageView

    // ── Batch upload (the Browser's uploads): green = normal, red = files are queued and go to the page one by one ──
    private var batchOn = false
    /** The highlighted file is scrolled into view once, not after every refresh. */
    private var highlightShown = false
    private var batchToggle: ImageView? = null
    private var queuePanel: FrameLayout? = null
    private var queueRows: LinearLayout? = null
    private var queueInfo: VectorText? = null
    private var countdownJob: Job? = null
    private val batchAvailable get() = options.batchButton && trusted && !options.foldersOnly
    private val batchActive get() = batchAvailable && batchOn

    /** Many files may be ticked: the page asked for it, or batch mode is red (then the ticked files become the queue). */
    private val multi get() = options.multiple || batchActive

    private fun dp(v: Float) = GlassUi.dp(this, v)

    // ── lifecycle ────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trusted = callingActivity?.packageName == packageName
        options = PickerOptions.fromIntent(intent, trusted)
        if (options.foldersOnly && !trusted) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }

        sort = try { PickerSort.valueOf(ChooserPrefs.pickerSort(this).orEmpty()) } catch (e: IllegalArgumentException) { PickerSort.NAME }
        showHidden = ChooserPrefs.pickerShowHidden(this)
        grid = ChooserPrefs.pickerGrid(this)
        filterOn = options.mimeTypes.isNotEmpty()
        thumbs = PickerThumbs()

        if (savedInstanceState != null) {
            currentDir = if (savedInstanceState.getBoolean(STATE_HOME)) null else savedInstanceState.getString(STATE_DIR)?.let { File(it) }
            savedInstanceState.getStringArrayList(STATE_SELECTED)?.let { selected.addAll(it) }
            filterOn = savedInstanceState.getBoolean(STATE_FILTER, filterOn)
            category = savedInstanceState.getString(STATE_CATEGORY)?.let { n -> PickerCategory.values().firstOrNull { it.name == n } }
        } else {
            currentDir = options.startDir?.takeIf { it.isDirectory }
                ?: ChooserPrefs.pickerDir(this)?.let { File(it) }?.takeIf { it.isDirectory }
                ?: PickerRoots.internal()
        }

        batchOn = batchAvailable && ChooserPrefs.batchOn(this, options.batchSession)

        edgeToEdge()
        buildUi()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })
        updateChrome()
        reload()
        // red + files waiting: the next one is selected by itself and goes to the page (the queue can be changed first)
        if (batchActive && pruneQueue().isNotEmpty()) showQueue(autoStart = true)
    }

    override fun onStart() {
        super.onStart()
        GlassToast.host = this
    }

    override fun onStop() {
        super.onStop()
        if (GlassToast.host === this) GlassToast.host = null
    }

    override fun onResume() {
        super.onResume()
        // back from the "all files access" screen
        if (::adapter.isInitialized && needsPermission && hasAccess()) reload()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        if (::thumbs.isInitialized) thumbs.shutdown()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_HOME, currentDir == null)
        outState.putString(STATE_DIR, currentDir?.absolutePath)
        outState.putStringArrayList(STATE_SELECTED, ArrayList(selected))
        outState.putBoolean(STATE_FILTER, filterOn)
        outState.putString(STATE_CATEGORY, category?.name)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::adapter.isInitialized) {
            layoutManager.spanCount = spanCount()
            adapter.notifyDataSetChanged()
            updatePadding()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_STORAGE && hasAccess()) reload()
    }

    // ── window and views ─────────────────────────────────────────────────

    /** The picker is a dialog card over the screen that opened it: the system bars stay normal, the dim is the window background (Theme.Chooser.Picker). */
    private fun edgeToEdge() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 31) {
            // the screen behind is blurred (the same window blur the sheets use)
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.attributes = window.attributes.also { it.blurBehindRadius = 34 }
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }

    /** The root of the dialog: sizes the glass card (at most 620 x 86 % of the screen, 16 dp from the edges) and closes the picker on a tap outside it. */
    private inner class DialogRoot : FrameLayout(this@FilePickerActivity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            val m = dp(16f)
            val cw = minOf(w - 2 * m, dp(620f))
            val ch = minOf(h - 2 * m, maxOf(dp(420f), (h * 0.86f).toInt()))
            val lp = card.layoutParams
            if (lp.width != cw || lp.height != ch) {
                lp.width = cw
                lp.height = ch
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    private fun buildUi() {
        thumbs = if (::thumbs.isInitialized) thumbs else PickerThumbs()

        adapter = PickerAdapter(this, thumbs, onTap = { onEntryTap(it) }, onHold = { onEntryHold(it) })
        adapter.selected = selected
        adapter.highlight = options.highlight?.absolutePath
        adapter.setGrid(grid)
        layoutManager = GridLayoutManager(this, spanCount())
        // in the grid the playing file takes two columns
        layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val playing = adapter.grid && adapter.items.getOrNull(position)?.path == adapter.highlight
                return if (playing) minOf(2, layoutManager.spanCount) else 1
            }
        }
        recycler = RecyclerView(this).apply {
            clipToPadding = false
            layoutManager = this@FilePickerActivity.layoutManager
            adapter = this@FilePickerActivity.adapter
            itemAnimator = null
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        // top: bar + breadcrumb (or the search field)
        bar = GlassBar(this).apply {
            setBackVisible(true) { goBack() }
            // Camera button (the Browser's uploads): the caller opens its own camera when it gets RESULT_CAMERA
            if (options.cameraButton && trusted) addAction(R.drawable.ch_ic_camera, R.string.ch_cd_camera) {
                setResult(FilePicker.RESULT_CAMERA)
                finish()
            }
            // Batch upload toggle: green (default) / red, a vector icon only
            if (batchAvailable) {
                batchToggle = addAction(R.drawable.ch_ic_batch, R.string.ch_cd_batch) { toggleBatch() }
                addAction(R.drawable.ch_ic_settings, R.string.ch_cd_batch_settings) { showBatchSettings() }
            }
            addAction(R.drawable.ch_ic_menu, R.string.ch_cd_menu) { toggleDrawer() }
            addAction(R.drawable.ch_ic_search, R.string.ch_cd_search) { openSearch() }
        }
        viewToggle = bar.addAction(
            if (grid) R.drawable.ch_ic_list else R.drawable.ch_ic_grid,
            if (grid) R.string.ch_cd_view_list else R.string.ch_cd_view_grid
        ) { toggleGrid() }
        bar.addAction(R.drawable.ch_ic_sort, R.string.ch_cd_options) { showOptions() }
        paintBatchToggle()

        crumbRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        crumbScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            setPadding(dp(12f), 0, dp(12f), dp(6f))
            addView(crumbRow, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        searchField = EditText(this).apply {
            background = null
            setTextColor(Color.WHITE)
            setHintTextColor(0x80FFFFFF.toInt())
            hint = getString(R.string.ch_picker_search_hint)
            contentDescription = getString(R.string.ch_cd_search)
            textSize = 16f
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setPadding(dp(16f), 0, dp(8f), 0)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    hideKeyboard()
                    true
                } else false
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    if (searching) onQueryChanged(s?.toString().orEmpty())
                }
            })
        }
        val fieldPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassDrawable(this@FilePickerActivity, 24f)
            addView(searchField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        }
        val closeButton = GlassUi.iconButton(this, R.drawable.ch_ic_close, R.string.ch_cd_close, sizeDp = 44f, glass = true) {
            closeSearch(refresh = true)
        }
        searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(12f), 0, dp(12f), dp(6f))
            addView(fieldPill, LinearLayout.LayoutParams(0, dp(44f), 1f))
            addView(closeButton, LinearLayout.LayoutParams(dp(44f), dp(44f)).apply { marginStart = dp(8f) })
        }

        topArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(crumbScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(searchRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePadding() }
        }

        empty = GlassEmptyState(this).apply { visibility = View.GONE }

        // bottom: "n selected" + Select, or the folder name + Use this folder
        bottomText = VectorText(this)
        selectButton = GlassButtons.pill(
            this,
            getString(if (options.foldersOnly) R.string.ch_picker_use_folder else R.string.ch_picker_select),
            primary = true,
            icon = R.drawable.ch_ic_check
        ) { finishPicked() }
        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GlassDrawable(this@FilePickerActivity, 30f, strong = true)
            setPadding(dp(18f), dp(8f), dp(8f), dp(8f))
            addView(bottomText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) })
            addView(selectButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        bottom = FrameLayout(this).apply {
            visibility = View.GONE
            clipToPadding = false
            addView(pill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            GlassUi.padForInsets(this, 12f, top = false, bottom = true)
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updatePadding() }
        }

        val content = FrameLayout(this).apply {
            addView(recycler, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(empty, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            addView(topArea, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))
            addView(this@FilePickerActivity.bottom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        }
        drawer = PickerDrawer(this, onCategory = { openCategory(it) }, onStorage = { navigate(it) })
        card = FrameLayout(this).apply {
            background = GlassDrawable(this@FilePickerActivity, 28f)
            isClickable = true // taps on the card do not reach the dim behind it
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(28f).toFloat())
                }
            }
            clipToOutline = true
            addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(drawer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        root = DialogRoot().apply {
            setOnClickListener {
                setResult(RESULT_CANCELED)
                finish()
            }
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        setContentView(root)
    }

    /** The list scrolls under the floating bars: padding = the height of the bars, so the first and last rows can be reached. */
    private fun updatePadding() {
        if (!::recycler.isInitialized) return
        val top = (if (topArea.bottom > 0) topArea.bottom else dp(130f)) + dp(4f)
        val bottomSpace = if (bottom.visibility == View.VISIBLE && bottom.height > 0) bottom.height else navBottom + dp(8f)
        val b = bottomSpace + dp(8f)
        if (recycler.paddingTop != top || recycler.paddingBottom != b) {
            recycler.setPadding(dp(6f), top, dp(6f), b)
        }
    }

    private fun spanCount(): Int {
        val dm = resources.displayMetrics
        val cardPx = minOf(dm.widthPixels - dp(32f), dp(620f))
        val widthDp = cardPx / dm.density
        return if (grid) (widthDp / 110f).toInt().coerceIn(3, 7) else if (widthDp >= 640f) 2 else 1
    }

    // ── loading ──────────────────────────────────────────────────────────

    private class Loaded(val roots: List<PickerEntry>, val entries: List<PickerEntry>?)

    private fun reload() {
        loadJob?.cancel()
        searchJob?.cancel()
        showingSearchResults = false
        val gen = ++generation
        if (!hasAccess()) {
            showPermission()
            return
        }
        needsPermission = false
        val self = this
        val dir = currentDir
        val filters = options.mimeTypes
        val applyFilters = filterOn
        val foldersOnly = options.foldersOnly
        val hidden = showHidden
        val order = sort
        val cat = category
        loadJob = scope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) {
                    val rts = PickerRoots.storages(self)
                    val entries = if (cat != null) {
                        PickerCategories.query(self, cat, filters, applyFilters, hidden)
                    } else if (dir == null) {
                        rts + PickerRoots.shortcuts(self)
                    } else {
                        PickerLister.list(dir, filters, applyFilters, foldersOnly, hidden, order)
                    }
                    Loaded(rts, entries)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Loaded(emptyList(), null)
            }
            if (gen != generation) return@launch
            roots = loaded.roots
            val list = loaded.entries
            if (list == null) {
                showMessage(R.drawable.ch_ic_lock, getString(R.string.ch_picker_unreadable_title), getString(R.string.ch_picker_unreadable_text), null)
            } else {
                if (cat != null) categoryCache = list
                showList(list, if (cat != null) Reason.CATEGORY else if (filterOn && options.mimeTypes.isNotEmpty()) Reason.FILTERED else Reason.EMPTY)
            }
            rebuildCrumbs()
            updateChrome()
        }
    }

    private enum class Reason { EMPTY, FILTERED, NO_MATCH, CATEGORY }

    private fun showList(list: List<PickerEntry>, reasonIfEmpty: Reason) {
        adapter.selected = selected
        adapter.submit(list)
        recycler.scrollToPosition(0)
        val playing = if (highlightShown) -1 else list.indexOfFirst { it.path == adapter.highlight }
        if (playing >= 0) {
            highlightShown = true
            recycler.post { layoutManager.scrollToPositionWithOffset(playing, recycler.height / 3) }
        }
        if (list.isNotEmpty()) {
            empty.visibility = View.GONE
            return
        }
        when (reasonIfEmpty) {
            Reason.EMPTY -> showMessage(R.drawable.ch_ic_folder, getString(R.string.ch_picker_empty_title), getString(R.string.ch_picker_empty_text), null)
            Reason.FILTERED -> showMessage(R.drawable.ch_ic_filter, getString(R.string.ch_picker_filtered_title), getString(R.string.ch_picker_filtered_text), null)
            Reason.NO_MATCH -> showMessage(R.drawable.ch_ic_search, getString(R.string.ch_picker_nomatch_title), getString(R.string.ch_picker_nomatch_text), null)
            Reason.CATEGORY -> showMessage(R.drawable.ch_ic_folder, getString(R.string.ch_picker_cat_empty_title), getString(R.string.ch_picker_cat_empty_text), null)
        }
    }

    private fun showMessage(@DrawableRes icon: Int, title: String, text: String, button: Pair<String, () -> Unit>?) {
        adapter.submit(emptyList())
        empty.show(icon, title, text, button?.first, button?.second)
        empty.visibility = View.VISIBLE
    }

    // ── storage access ───────────────────────────────────────────────────

    private fun hasAccess(): Boolean {
        val read = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        return if (Build.VERSION.SDK_INT >= 30) read || Environment.isExternalStorageManager() else read
    }

    private fun showPermission() {
        needsPermission = true
        showMessage(
            R.drawable.ch_ic_lock,
            getString(R.string.ch_picker_perm_title),
            getString(R.string.ch_picker_perm_text),
            getString(R.string.ch_picker_allow) to { requestAccess() }
        )
        rebuildCrumbs()
        updateChrome()
    }

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                } catch (e2: Exception) {
                    GlassToast.showOn(this, R.drawable.ch_ic_error)
                }
            }
        } else {
            requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE), REQ_STORAGE)
        }
    }

    // ── navigation ───────────────────────────────────────────────────────

    private fun navigate(dir: File?) {
        if (searching) closeSearch(refresh = false)
        category = null
        currentDir = dir
        if (dir != null) ChooserPrefs.setPickerDir(this, dir.absolutePath)
        reload()
        rebuildCrumbs()
        updateChrome()
    }

    private fun goBack() {
        val dir = currentDir
        when {
            queuePanel != null -> hideQueue()
            ::drawer.isInitialized && drawer.isOpen -> drawer.close()
            searching -> closeSearch(refresh = true)
            multi && selected.isNotEmpty() -> clearSelection()
            category != null -> closeCategory()
            dir != null -> navigate(parentOrHome(dir))
            else -> {
                setResult(RESULT_CANCELED)
                finish()
            }
        }
    }

    // ── drawer ───────────────────────────────────────────────────────────

    private fun toggleDrawer() {
        if (drawer.isOpen) {
            drawer.close()
            return
        }
        hideKeyboard()
        val dir = currentDir
        val storages = roots.ifEmpty {
            listOf(PickerEntry(PickerRoots.internal(), getString(R.string.ch_picker_internal), PickerEntry.Kind.ROOT, -1L, 0L, "", null, R.drawable.ch_ic_storage))
        }
        val rootPath = if (dir != null) PickerRoots.rootOf(dir, storages)?.path else null
        drawer.setContent(category, rootPath, storages, showCategories = !options.foldersOnly)
        drawer.open()
    }

    private fun openCategory(cat: PickerCategory) {
        if (searching) closeSearch(refresh = false)
        category = cat
        categoryCache = emptyList()
        reload()
        rebuildCrumbs()
        updateChrome()
    }

    private fun closeCategory() {
        category = null
        reload()
        rebuildCrumbs()
        updateChrome()
    }

    /** The folder above [dir]; null (= the storage screen) at a storage root or when the parent cannot be read. */
    private fun parentOrHome(dir: File): File? {
        val path = dir.absolutePath
        if (roots.any { it.path == path } || path == PickerRoots.internal().absolutePath) return null
        val parent = dir.parentFile ?: return null
        return if (parent.canRead()) parent else null
    }

    private fun rebuildCrumbs() {
        crumbRow.removeAllViews()
        val dir = currentDir
        val cat = category
        addCrumb(getString(R.string.ch_picker_home), R.drawable.ch_ic_home, last = dir == null && cat == null) { navigate(null) }
        if (cat != null) {
            addChevron()
            addCrumb(getString(cat.label), cat.icon, last = true) { }
        } else if (dir != null) {
            val rootEntry = PickerRoots.rootOf(dir, roots)
            val base = rootEntry?.file ?: File("/")
            val basePath = base.absolutePath.trimEnd('/')
            val parts = dir.absolutePath.removePrefix(basePath).split('/').filter { it.isNotEmpty() }
            if (rootEntry != null || parts.isNotEmpty()) {
                addChevron()
                addCrumb(rootEntry?.name ?: "/", 0, last = parts.isEmpty()) { navigate(base) }
            }
            var acc = base
            parts.forEachIndexed { i, part ->
                acc = File(acc, part)
                val target = acc
                addChevron()
                addCrumb(part, 0, last = i == parts.lastIndex) { navigate(target) }
            }
        }
        crumbScroll.post { crumbScroll.fullScroll(View.FOCUS_RIGHT) }
    }

    private fun addCrumb(label: String, @DrawableRes icon: Int, last: Boolean, onClick: () -> Unit) {
        val v = ImageView(this).apply {
            setImageDrawable(VectorLabelDrawable(this@FilePickerActivity, label, icon, textSizeDp = 13f, iconSizeDp = 18f))
            contentDescription = label
            isClickable = true
            isFocusable = true
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            alpha = if (last) 1f else 0.72f
            background = if (last) {
                GradientDrawable().apply {
                    cornerRadius = dp(16f).toFloat()
                    setColor(0x33FFFFFF)
                }
            } else null
            setOnClickListener { if (!last) onClick() }
        }
        crumbRow.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun addChevron() {
        val v = ImageView(this).apply {
            setImageResource(R.drawable.ch_ic_chevron)
            alpha = 0.5f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        crumbRow.addView(v, LinearLayout.LayoutParams(dp(18f), dp(18f)))
    }

    // ── taps and selection ───────────────────────────────────────────────

    private fun onEntryTap(e: PickerEntry) {
        when {
            e.isDir -> navigate(e.file)
            options.foldersOnly -> Unit
            multi -> toggle(e)
            else -> deliver(listOf(e.file))
        }
    }

    private fun onEntryHold(e: PickerEntry) {
        if (e.kind == PickerEntry.Kind.FILE && multi && !options.foldersOnly) toggle(e)
    }

    private fun toggle(e: PickerEntry) {
        if (!selected.remove(e.path)) {
            if (!trusted && selected.size >= MAX_FOREIGN) {
                GlassToast.showOn(this, R.drawable.ch_ic_error)
                return
            }
            selected.add(e.path)
        }
        adapter.changed(e.path)
        updateChrome()
    }

    private fun clearSelection() {
        val old = selected.toList()
        selected.clear()
        old.forEach { adapter.changed(it) }
        updateChrome()
    }

    /** Title, back icon, bottom bar and the Select button follow the state. */
    private fun updateChrome() {
        if (!::bar.isInitialized) return
        val cat = category
        val title = when {
            multi && selected.isNotEmpty() -> getString(R.string.ch_picker_selected, selected.size)
            options.title != null -> options.title
            cat != null -> getString(cat.label)
            options.foldersOnly -> getString(R.string.ch_picker_title_folder)
            multi -> getString(R.string.ch_picker_title_files)
            else -> getString(R.string.ch_picker_title_file)
        }
        bar.setTitle(title)
        val atHome = currentDir == null && category == null && !searching && selected.isEmpty()
        bar.setBackIcon(
            if (atHome) R.drawable.ch_ic_close else R.drawable.ch_ic_back,
            if (atHome) R.string.ch_cd_close else R.string.ch_cd_back
        )

        val showBottom = options.foldersOnly || (multi && selected.isNotEmpty())
        bottom.visibility = if (showBottom) View.VISIBLE else View.GONE
        if (showBottom) {
            val text = if (options.foldersOnly) currentDir?.name?.ifEmpty { "/" }.orEmpty() else getString(R.string.ch_picker_selected, selected.size)
            bottomText.set(text, 15f, Color.WHITE, bold = true, maxLines = Int.MAX_VALUE)
            GlassButtons.setEnabled(selectButton, !options.foldersOnly || currentDir != null)
            ViewCompat.requestApplyInsets(bottom)
        }
        updatePadding()
    }

    // ── result ───────────────────────────────────────────────────────────

    private fun finishPicked() {
        if (options.foldersOnly) {
            val dir = currentDir ?: return
            val out = Intent().putStringArrayListExtra(FilePicker.EXTRA_RESULT_PATHS, arrayListOf(dir.absolutePath))
            setResult(RESULT_OK, out)
            finish()
            return
        }
        if (batchActive) {
            // red: the ticked files join the queue (in the order they were ticked); the first one goes to the page
            val queue = LinkedHashSet(ChooserPrefs.batchQueue(this, options.batchSession))
            queue.addAll(selected)
            ChooserPrefs.setBatchQueue(this, queue.toList(), options.batchSession)
            clearSelection()
            showQueue(autoStart = true)
            return
        }
        deliver(selected.map { File(it) })
    }

    // ── batch upload ─────────────────────────────────────────────────────

    /** Batch settings: teach the page's "+", "Upload" and "Send" elements (per website), forget them, keyboard behaviour. */
    private fun showBatchSettings() {
        val host = options.batchHost
        fun taught(role: String) = host != null && ChooserPrefs.batchRule(this, host, role) != null
        val rows = ArrayList<GlassSheet.Row>()
        rows.add(GlassSheet.Row(R.drawable.ch_ic_target, getString(R.string.ch_batch_teach_plus), taught("plus")))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_target, getString(R.string.ch_batch_teach_upload), taught("upload")))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_target, getString(R.string.ch_batch_teach_send), taught("send")))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_delete, getString(R.string.ch_batch_forget), false))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_keyboard, getString(R.string.ch_batch_keyboard_off), ChooserPrefs.batchKeyboardOff(this)))
        GlassSheet.show(this, rows) { index ->
            when (index) {
                0, 1, 2 -> {
                    if (host == null) {
                        GlassToast.showOn(this, R.drawable.ch_ic_error, getString(R.string.ch_batch_no_site))
                    } else {
                        // the page's own element picker starts (see BatchTeach in :app); the page's file request is cancelled
                        setResult(
                            FilePicker.RESULT_BATCH_TEACH,
                            Intent().putExtra(FilePicker.EXTRA_TEACH_ROLE, arrayOf("plus", "upload", "send")[index])
                        )
                        finish()
                    }
                }
                3 -> {
                    if (host != null) ChooserPrefs.clearBatchRules(this, host)
                    GlassToast.showOn(this, R.drawable.ch_ic_check, getString(R.string.ch_batch_forgotten))
                }
                4 -> {
                    val off = !ChooserPrefs.batchKeyboardOff(this)
                    ChooserPrefs.setBatchKeyboardOff(this, off)
                    GlassToast.showOn(
                        this, R.drawable.ch_ic_check,
                        getString(if (off) R.string.ch_batch_kb_off_toast else R.string.ch_batch_kb_on_toast)
                    )
                }
            }
        }
    }

    private fun paintBatchToggle() {
        batchToggle?.setColorFilter(if (batchOn) BATCH_RED else BATCH_GREEN)
    }

    private fun toggleBatch() {
        batchOn = !batchOn
        ChooserPrefs.setBatchOn(this, batchOn, options.batchSession)
        paintBatchToggle()
        GlassToast.showOn(
            this, R.drawable.ch_ic_check,
            getString(if (batchOn) R.string.ch_batch_toast_on else R.string.ch_batch_toast_off)
        )
        if (!batchOn && !options.multiple) clearSelection() else updateChrome()
        if (batchOn && pruneQueue().isNotEmpty()) showQueue(autoStart = false)
    }

    /** The queue without files that vanished; saved back. */
    private fun pruneQueue(): List<String> {
        val all = ChooserPrefs.batchQueue(this, options.batchSession)
        val ok = all.filter { File(it).isFile }
        if (ok.size != all.size) ChooserPrefs.setBatchQueue(this, ok, options.batchSession)
        return ok
    }

    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        queueInfo?.let { info ->
            val n = pruneQueue().size
            info.set(if (n == 0) getString(R.string.ch_batch_empty) else getString(R.string.ch_batch_count, n), 13f, 0xB3FFFFFF.toInt())
        }
    }

    private fun hideQueue() {
        cancelCountdown()
        queuePanel?.let { (it.parent as? ViewGroup)?.removeView(it) }
        queuePanel = null
        queueRows = null
        queueInfo = null
    }

    /** Sends the first file of the queue to the page and keeps the rest for the next time the chooser opens. */
    private fun uploadNext() {
        val queue = pruneQueue().toMutableList()
        val first = queue.firstOrNull()
        if (first == null) {
            cancelCountdown()
            renderQueue()
            return
        }
        queue.removeAt(0)
        ChooserPrefs.setBatchQueue(this, queue, options.batchSession)
        countdownJob?.cancel()
        deliver(listOf(File(first)))
    }

    private fun moveInQueue(from: Int, to: Int) {
        val q = ChooserPrefs.batchQueue(this, options.batchSession).toMutableList()
        if (from !in q.indices || to !in q.indices) return
        val item = q.removeAt(from)
        q.add(to, item)
        ChooserPrefs.setBatchQueue(this, q, options.batchSession)
        renderQueue()
    }

    private fun removeFromQueue(index: Int) {
        val q = ChooserPrefs.batchQueue(this, options.batchSession).toMutableList()
        if (index !in q.indices) return
        q.removeAt(index)
        ChooserPrefs.setBatchQueue(this, q, options.batchSession)
        renderQueue()
    }

    private fun renderQueue() {
        val rows = queueRows ?: return
        rows.removeAllViews()
        val q = ChooserPrefs.batchQueue(this, options.batchSession)
        queueInfo?.let { info ->
            if (countdownJob == null) {
                info.set(if (q.isEmpty()) getString(R.string.ch_batch_empty) else getString(R.string.ch_batch_count, q.size), 13f, 0xB3FFFFFF.toInt())
            }
        }
        q.forEachIndexed { i, path ->
            val num = VectorText(this).apply { set((i + 1).toString(), 14f, if (i == 0) BATCH_RED else 0xB3FFFFFF.toInt(), bold = true) }
            val name = VectorText(this).apply { set(File(path).name, 14f, Color.WHITE, bold = i == 0, maxLines = Int.MAX_VALUE) }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GlassDrawable(this@FilePickerActivity, 18f, strong = i == 0)
                setPadding(dp(12f), dp(4f), dp(4f), dp(4f))
                addView(num, LinearLayout.LayoutParams(dp(26f), ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6f) })
                val up = GlassUi.iconButton(this@FilePickerActivity, R.drawable.ch_ic_arrow_up, R.string.ch_cd_move_up, sizeDp = 38f) {
                    cancelCountdown(); moveInQueue(i, i - 1)
                }
                val down = GlassUi.iconButton(this@FilePickerActivity, R.drawable.ch_ic_arrow_down, R.string.ch_cd_move_down, sizeDp = 38f) {
                    cancelCountdown(); moveInQueue(i, i + 1)
                }
                val del = GlassUi.iconButton(this@FilePickerActivity, R.drawable.ch_ic_close, R.string.ch_cd_batch_remove, sizeDp = 38f) {
                    cancelCountdown(); removeFromQueue(i)
                }
                up.alpha = if (i == 0) 0.3f else 1f
                down.alpha = if (i == q.size - 1) 0.3f else 1f
                addView(up); addView(down); addView(del)
            }
            rows.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6f)
            })
        }
    }

    /**
     * The queue panel over the picker card: the files waiting (the first one is the next to go), with up / down / remove icons.
     * [autoStart] = the first file goes to the page after a 3 second countdown; a tap anywhere on the panel stops it.
     */
    private fun showQueue(autoStart: Boolean) {
        hideQueue()
        val title = VectorText(this).apply { set(getString(R.string.ch_batch_title), 18f, Color.WHITE, bold = true) }
        val info = VectorText(this)
        queueInfo = info
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        queueRows = rows
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(rows, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val uploadBtn = GlassButtons.pill(this, getString(R.string.ch_batch_upload_now), primary = true, icon = R.drawable.ch_ic_check) {
            uploadNext()
        }
        val addBtn = GlassButtons.pill(this, getString(R.string.ch_batch_add), primary = false, icon = R.drawable.ch_ic_folder) {
            hideQueue()
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(addBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10f) })
            addView(uploadBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val closeBtn = GlassUi.iconButton(this, R.drawable.ch_ic_close, R.string.ch_cd_close, sizeDp = 42f) { hideQueue() }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(closeBtn)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            addView(head, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(info, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4f); bottomMargin = dp(10f)
            })
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10f) })
        }
        val panel = object : FrameLayout(this) {
            // any touch stops the countdown (the touch itself still goes on to the buttons)
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_DOWN && countdownJob != null) cancelCountdown()
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            background = GlassDrawable(this@FilePickerActivity, 28f, strong = true)
            isClickable = true
            addView(column, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        queuePanel = panel
        card.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        renderQueue()
        if (autoStart && pruneQueue().isNotEmpty()) {
            countdownJob = scope.launch {
                for (s in 3 downTo 1) {
                    info.set(getString(R.string.ch_batch_auto, s), 13f, BATCH_RED, bold = true)
                    delay(1000)
                }
                countdownJob = null
                uploadNext()
            }
        }
    }

    /** Hands the files back as `content://` uris (own FileProvider) with a read grant; files that vanished are left out. */
    private fun deliver(files: List<File>) {
        val uris = ArrayList<Uri>()
        val paths = ArrayList<String>()
        for (f in files) {
            if (!f.isFile) continue
            try {
                uris.add(ChooserFileProvider.uriFor(this, f))
                paths.add(f.absolutePath)
            } catch (e: Exception) {
                // a path the provider cannot serve: skip it
            }
        }
        if (uris.isEmpty()) {
            GlassToast.showOn(this, R.drawable.ch_ic_error, getString(R.string.ch_picker_toast_gone))
            selected.clear()
            reload()
            updateChrome()
            return
        }
        val clip = ClipData("files", arrayOf("*/*"), ClipData.Item(uris[0]))
        for (i in 1 until uris.size) clip.addItem(ClipData.Item(uris[i]))
        val result = Intent()
        result.data = uris[0]
        result.clipData = clip
        result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (trusted) result.putStringArrayListExtra(FilePicker.EXTRA_RESULT_PATHS, paths)
        setResult(RESULT_OK, result)
        finish()
    }

    // ── view, sort and filter options ────────────────────────────────────

    private fun toggleGrid() {
        grid = !grid
        ChooserPrefs.setPickerGrid(this, grid)
        adapter.setGrid(grid)
        layoutManager.spanCount = spanCount()
        GlassUi.setIcon(
            viewToggle,
            if (grid) R.drawable.ch_ic_list else R.drawable.ch_ic_grid,
            if (grid) R.string.ch_cd_view_list else R.string.ch_cd_view_grid
        )
    }

    private fun showOptions() {
        val rows = ArrayList<GlassSheet.Row>()
        rows.add(GlassSheet.Row(R.drawable.ch_ic_sort, getString(R.string.ch_picker_sort_name), sort == PickerSort.NAME))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_sort, getString(R.string.ch_picker_sort_date), sort == PickerSort.DATE))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_sort, getString(R.string.ch_picker_sort_size), sort == PickerSort.SIZE))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_sort, getString(R.string.ch_picker_sort_type), sort == PickerSort.TYPE))
        rows.add(GlassSheet.Row(R.drawable.ch_ic_file, getString(R.string.ch_picker_show_hidden), showHidden))
        val hasFilter = options.mimeTypes.isNotEmpty() && !options.foldersOnly
        if (hasFilter) rows.add(GlassSheet.Row(R.drawable.ch_ic_filter, getString(R.string.ch_picker_only_matching), filterOn))
        GlassSheet.show(this, rows) { index ->
            when (index) {
                0, 1, 2, 3 -> {
                    sort = PickerSort.values()[index]
                    ChooserPrefs.setPickerSort(this, sort.name)
                }
                4 -> {
                    showHidden = !showHidden
                    ChooserPrefs.setPickerShowHidden(this, showHidden)
                }
                5 -> filterOn = !filterOn
            }
            refreshListing()
        }
    }

    /** Lists again after an option changed: the search is run again when one is open. */
    private fun refreshListing() {
        if (searching && query.isNotBlank()) runSearch(query) else reload()
    }

    // ── search ───────────────────────────────────────────────────────────

    private var query = ""

    private fun openSearch() {
        if (searching) return
        searching = true
        query = ""
        crumbScroll.visibility = View.GONE
        searchRow.visibility = View.VISIBLE
        searchField.setText("")
        searchField.post {
            searchField.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.showSoftInput(searchField, InputMethodManager.SHOW_IMPLICIT)
        }
        updateChrome()
    }

    private fun closeSearch(refresh: Boolean) {
        if (!searching) return
        searching = false
        query = ""
        searchJob?.cancel()
        hideKeyboard()
        searchRow.visibility = View.GONE
        crumbScroll.visibility = View.VISIBLE
        searchField.setText("")
        updateChrome()
        if (refresh) reload()
    }

    private fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(searchField.windowToken, 0)
    }

    private fun onQueryChanged(text: String) {
        query = text
        if (text.isBlank()) {
            searchJob?.cancel()
            if (showingSearchResults) reload()
            return
        }
        runSearch(text)
    }

    private fun runSearch(text: String) {
        searchJob?.cancel()
        loadJob?.cancel()
        if (!hasAccess()) return
        val gen = ++generation
        val cat = category
        if (cat != null) {
            // inside Recent / Image / Video / Documents the search narrows that list by name
            val q = text.trim().lowercase()
            showingSearchResults = true
            showList(categoryCache.filter { it.name.lowercase().contains(q) }, Reason.NO_MATCH)
            return
        }
        val base = currentDir ?: PickerRoots.internal()
        val filters = options.mimeTypes
        val applyFilters = filterOn
        val foldersOnly = options.foldersOnly
        val hidden = showHidden
        val order = sort
        searchJob = scope.launch {
            delay(250L)
            val hits = try {
                withContext(Dispatchers.IO) {
                    PickerLister.search(base, text, filters, applyFilters, foldersOnly, hidden, order) { !isActive }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            if (gen != generation) return@launch
            showingSearchResults = true
            showList(hits, Reason.NO_MATCH)
        }
    }

    companion object {
        private const val STATE_HOME = "picker_home"
        private const val STATE_DIR = "picker_dir"
        private const val STATE_SELECTED = "picker_selected"
        private const val STATE_FILTER = "picker_filter"
        private const val STATE_CATEGORY = "picker_category"
        private const val REQ_STORAGE = 7801
        private const val MAX_FOREIGN = 200
        private const val BATCH_GREEN = 0xFF43D17A.toInt()
        private const val BATCH_RED = 0xFFFF4D4F.toInt()
    }
}
