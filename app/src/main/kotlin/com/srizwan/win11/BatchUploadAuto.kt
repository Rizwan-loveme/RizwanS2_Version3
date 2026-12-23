package com.srizwan.win11

import android.graphics.Color
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.PowerManager
import android.webkit.ValueCallback
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import com.srizwan.chooser.data.ChooserFileProvider
import com.srizwan.chooser.data.ChooserPrefs
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File

/**
 * Batch upload, automatic part. When the built-in chooser is RED (batch mode) and a file was chosen for a page's upload, this takes over the page:
 *
 *  1. waits until the page's SEND button is really a send button (visible, enabled, not a stop / voice button), then touches it;
 *  2. waits until the answer is finished (the stop button has gone, the send button is not a stop button any more);
 *  3. if files are still queued: touches the page's "+" (attach) button, then its "Upload" menu item, which opens the built-in chooser;
 *     the chooser (red, queue not empty) hands the next file to the page and this starts again at step 1.
 *
 * The page elements are found by looking at the page itself (aria-label / title / data-testid / text), so it is not tied to one site. The
 * touches are real touch events sent to the WebView (so the page also gets its "user gesture", which a file chooser needs).
 * A red round Stop button floats on the screen while this runs; switching the chooser back to green also stops it.
 */
internal object BatchAuto {

    private enum class Phase { WAIT_SEND, SENT, OPEN_PLUS, WAIT_MENU, WAIT_PICK_OPEN, WAIT_PICK }

    private val handler = Handler(Looper.getMainLooper())
    private var act: MainActivity? = null
    private var phase = Phase.WAIT_SEND
    private var phaseAt = 0L
    private var deadline = 0L
    private var busy = false
    private var busyAt = 0L
    private var sendSeen = 0
    private var sendTries = 0
    private var plusTries = 0
    private var sawStop = false
    private var sent = 0
    private var stopBtn: View? = null
    private var lastWv: WebView? = null
    private val tickRunnable = Runnable { tick() }

    var running = false
        private set

    /** The page the batch upload belongs to. It stays the target when the user goes to another tab, screen or app. */
    private var pinned: WebView? = null
    private var wake: PowerManager.WakeLock? = null

    /** The page whose file request is open now (set by openFileChooser). */
    var pickerPage: WebView? = null

    /** `true` when [wv] is the page of the running batch: it must not be paused or hidden away. */
    fun holds(wv: WebView): Boolean = running && wv === pinned

    /** The user is looking at [wv] right now. */
    private fun inFront(a: MainActivity, wv: WebView): Boolean = a.isPageOnScreen() && target(a) === wv

    /**
     * The batch page asks for a file while the user is somewhere else: the next file of the queue is given to it at once, without
     * opening the chooser over what the user is doing. `false` = the chooser opens as usual.
     */
    fun feedInBackground(a: MainActivity, wv: WebView?, callback: ValueCallback<Array<Uri>>?): Boolean {
        if (wv == null || callback == null || !holds(wv) || inFront(a, wv) || !ChooserPrefs.batchOn(a)) return false
        val queue = ChooserPrefs.batchQueue(a).filter { File(it).isFile }.toMutableList()
        if (queue.isEmpty()) return false
        val uri = try { ChooserFileProvider.uriFor(a, File(queue.removeAt(0))) } catch (e: Exception) { return false }
        ChooserPrefs.setBatchQueue(a, queue)
        handler.post { callback.onReceiveValue(arrayOf(uri)) }
        plusTries = 0
        enter(Phase.WAIT_SEND, 120_000L)
        schedule(1500L)
        return true
    }

    /** Set by the Browser when the page opened the file chooser (see openFileChooser in BrowserUi.kt). */
    @Volatile var pickerOpened = false

    // ── entry points ─────────────────────────────────────────────────────

    /** The chooser closed: [picked] = a file of the batch chooser went to the page. Starts (or goes on with) the automatic send. */
    fun onPickerResult(a: MainActivity, picked: Boolean) {
        // a file request of some other page does not touch the running batch
        if (running && pickerPage !== pinned) return
        if (picked && ChooserPrefs.batchOn(a)) {
            act = a
            if (!running) {
                pinned = pickerPage ?: target(a)
                running = true
                sent = 0
                showStop(a)
                toast(a, "Batch upload: auto send is on")
                pinned?.let { keepKeyboardAway(a, it) }
                if (!a.canDrawOverApps()) a.askOverlayPermissionOnce()
                a.updatePopupService()
            }
            enter(Phase.WAIT_SEND, 120_000L)
            plusTries = 0
            schedule(1500L)
        } else if (running) {
            stop("Batch upload stopped: no file was chosen")
        }
    }

    fun stop(message: String?) {
        val a = act
        running = false
        handler.removeCallbacks(tickRunnable)
        hideStop()
        try { lastWv?.evaluateJavascript("($NOKB_OFF_JS)()", null) } catch (e: Exception) { }
        lastWv = null
        act = null
        val page = pinned
        pinned = null
        try { wake?.let { if (it.isHeld) it.release() } } catch (e: Exception) { }
        wake = null
        if (a != null && page != null && !a.isDestroyed) {
            a.releaseBatchPage(page)
            a.updatePopupService()
        }
        if (a != null && message != null) toast(a, message)
    }

    // ── state machine ────────────────────────────────────────────────────

    private fun enter(p: Phase, timeoutMs: Long) {
        phase = p
        phaseAt = SystemClock.uptimeMillis()
        deadline = phaseAt + timeoutMs
        sendSeen = 0
        sendTries = 0
        sawStop = false
        holdCpu()
    }

    /** The CPU stays awake while the batch runs (renewed at every step, so it cannot be held for ever). */
    private fun holdCpu() {
        val a = act ?: return
        try {
            val lock = wake ?: (a.getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "win11:batchUpload")
                .also { it.setReferenceCounted(false); wake = it }
            lock.acquire(10 * 60_000L)
        } catch (e: Exception) { }
    }

    private fun schedule(ms: Long) {
        handler.removeCallbacks(tickRunnable)
        if (running) handler.postDelayed(tickRunnable, ms)
    }

    private fun target(a: MainActivity): WebView? =
        a.topPopupOfCurrentTab()?.webView ?: a.webTabs.getOrNull(a.currentTabIndex)?.webView

    /** The page that asked for the upload (the top pop-up of the tab, else the tab itself). */
    fun targetWebView(a: MainActivity): WebView? = target(a)

    /** The website (host) of a page, or null. Taught page elements are kept per website. */
    fun hostOf(wv: WebView?): String? = try {
        wv?.url?.let { android.net.Uri.parse(it).host }?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
    } catch (e: Exception) { null }

    /** Reads the text a page returned from evaluateJavascript (a JSON string, or a JSON string inside a string). */
    fun parseJson(raw: String?): JSONObject = try {
        val v = JSONTokener(raw ?: "null").nextValue()
        JSONObject((v as? String) ?: v.toString())
    } catch (e: Exception) {
        JSONObject("{\"state\":\"none\"}")
    }

    /**
     * Keyboard behaviour of the automatic upload (chooser setting): when it is "hidden", the page's text fields get inputmode=none (so a touch
     * on them does not open the keyboard) and an open keyboard is closed. The fields are put back when the automatic upload ends.
     */
    private fun keepKeyboardAway(a: MainActivity, wv: WebView) {
        if (!ChooserPrefs.batchKeyboardOff(a)) return
        lastWv = wv
        try { wv.evaluateJavascript("($NOKB_ON_JS)()", null) } catch (e: Exception) { }
        hideKeyboardNow(a, wv)
    }

    private fun hideKeyboardNow(a: MainActivity, wv: WebView) {
        // the keyboard of another tab or screen, where the user is typing now, is left alone
        if (!inFront(a, wv)) return
        try {
            (a.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(wv.windowToken, 0)
        } catch (e: Exception) { }
    }

    private fun queueLeft(a: MainActivity): Int = ChooserPrefs.batchQueue(a).count { File(it).isFile }

    private fun tick() {
        val a = act ?: return
        if (!running) return
        if (a.isFinishing || a.isDestroyed) { stop(null); return }
        if (!ChooserPrefs.batchOn(a)) { stop("Batch upload is off (green)"); return }
        val now = SystemClock.uptimeMillis()

        if (pickerOpened && (phase == Phase.WAIT_MENU || phase == Phase.WAIT_PICK_OPEN)) {
            enter(Phase.WAIT_PICK, 0L)
        }
        if (phase == Phase.WAIT_PICK) { schedule(800L); return } // the chooser is on screen: its result goes on from onPickerResult

        if (now > deadline) {
            stop(when (phase) {
                Phase.WAIT_SEND -> "Batch upload stopped: no usable Send button was found"
                Phase.SENT -> "Batch upload stopped: the answer did not finish in time"
                Phase.OPEN_PLUS -> "Batch upload stopped: the + button was not found"
                else -> "Batch upload stopped: the Upload option did not open the chooser"
            })
            return
        }
        val wv = pinned
        if (wv == null || (a.webTabs.none { it.webView === wv } && a.popupWindows.none { it.webView === wv })) {
            stop("Batch upload stopped: its page was closed")
            return
        }
        if (!a.isBatchPageLive(wv)) {
            // the page cannot be touched now (no "Display over other apps" permission): wait, the time limit does not run
            deadline += 1000L
            phaseAt += 1000L
            schedule(1000L)
            return
        }
        keepKeyboardAway(a, wv)
        if (busy) {
            if (now - busyAt > 3000L) busy = false
            schedule(500L)
            return
        }

        when (phase) {
            Phase.WAIT_SEND, Phase.SENT -> probe(wv, "send") { j -> onSend(a, wv, j) }
            Phase.OPEN_PLUS -> probe(wv, "plus") { j ->
                if (j.optString("state") == "found") {
                    pickerOpened = false
                    touchAt(wv, j)
                    enter(Phase.WAIT_MENU, 20_000L)
                    schedule(900L)
                } else schedule(700L)
            }
            Phase.WAIT_MENU -> {
                if (now - phaseAt < 800L) { schedule(300L); return }
                probe(wv, "upload") { j ->
                    if (pickerOpened) {
                        enter(Phase.WAIT_PICK, 0L)
                        schedule(800L)
                    } else if (j.optString("state") == "found") {
                        touchAt(wv, j)
                        enter(Phase.WAIT_PICK_OPEN, 10_000L)
                        schedule(600L)
                    } else if (SystemClock.uptimeMillis() - phaseAt > 6000L) {
                        if (++plusTries > 2) stop("Batch upload stopped: the Upload option was not found")
                        else { enter(Phase.OPEN_PLUS, 20_000L); schedule(500L) }
                    } else schedule(500L)
                }
            }
            Phase.WAIT_PICK_OPEN -> schedule(300L)
            Phase.WAIT_PICK -> schedule(800L)
        }
    }

    private fun onSend(a: MainActivity, wv: WebView, j: JSONObject) {
        if (!running) return
        val st = j.optString("state")
        val now = SystemClock.uptimeMillis()
        if (phase == Phase.WAIT_SEND) {
            // the next step starts only when the Send button is visible and really a send button (two checks in a row)
            if (st == "send") sendSeen++ else sendSeen = 0
            if (sendSeen >= 2) {
                touchAt(wv, j)
                sent++
                toast(a, "Batch upload: sent $sent, ${queueLeft(a)} left")
                enter(Phase.SENT, 300_000L)
                schedule(1000L)
                return
            }
            schedule(700L)
            return
        }
        // SENT: wait until the answer is finished
        if (st == "stop") sawStop = true
        val el = now - phaseAt
        when {
            st == "send" && !sawStop && el > 4000L * (sendTries + 1) && sendTries < 2 -> {
                sendTries++ // the touch did not send: once more
                touchAt(wv, j)
                schedule(900L)
            }
            st != "stop" && ((st != "send" && (sawStop || el > 7000L)) || (st == "send" && sawStop)) -> {
                if (queueLeft(a) == 0) {
                    stop("Batch upload finished: $sent sent")
                } else {
                    plusTries = 0
                    enter(Phase.OPEN_PLUS, 20_000L)
                    schedule(1200L)
                }
            }
            else -> schedule(900L)
        }
    }

    // ── page access ──────────────────────────────────────────────────────

    private fun probe(wv: WebView, kind: String, cb: (JSONObject) -> Unit) {
        busy = true
        busyAt = SystemClock.uptimeMillis()
        try {
            // an element the user taught for this website (BatchTeach) is used instead of the automatic search
            val a = act
            val host = hostOf(wv)
            val rule = if (a != null && host != null) ChooserPrefs.batchRule(a, host, kind) else null
            wv.evaluateJavascript("($FIND_JS)('$kind', ${rule ?: "null"})") { raw ->
                busy = false
                val j = parseJson(raw)
                if (running) cb(j)
            }
        } catch (e: Exception) {
            busy = false
            schedule(1000L)
        }
    }

    /** A real touch (down + up) in the middle of the found element; the position comes as a fraction of the page's view. */
    private fun touchAt(wv: WebView, j: JSONObject) {
        val x = (j.optDouble("fx", 0.5) * wv.width).toFloat()
        val y = (j.optDouble("fy", 0.5) * wv.height).toFloat()
        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
        wv.dispatchTouchEvent(down)
        down.recycle()
        act?.let { a ->
            if (ChooserPrefs.batchKeyboardOff(a)) for (d in longArrayOf(120L, 400L, 900L)) handler.postDelayed({ hideKeyboardNow(a, wv) }, d)
        }
        handler.postDelayed({
            val t2 = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(t, t2, MotionEvent.ACTION_UP, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            wv.dispatchTouchEvent(up)
            up.recycle()
        }, 70L)
    }

    // ── floating Stop button ─────────────────────────────────────────────

    private fun showStop(a: MainActivity) {
        hideStop()
        val host = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        val d = a.resources.displayMetrics.density
        val btn = ImageView(a).apply {
            setImageResource(R.drawable.ic_batch_stop)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val p = (14 * d).toInt()
            setPadding(p, p, p, p)
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#FF4D4F")) }
            elevation = 12 * d
            contentDescription = "Stop batch upload"
            setOnClickListener { stop("Batch upload stopped") }
        }
        val lp = FrameLayout.LayoutParams((52 * d).toInt(), (52 * d).toInt(), Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = (12 * d).toInt()
            bottomMargin = (96 * d).toInt()
        }
        host.addView(btn, lp)
        stopBtn = btn
    }

    private fun hideStop() {
        stopBtn?.let { (it.parent as? ViewGroup)?.removeView(it) }
        stopBtn = null
    }

    private fun toast(a: MainActivity, msg: String) {
        try { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show() } catch (e: Exception) { }
    }

    /** Fields get inputmode=none (their original value is remembered); a MutationObserver does the same for fields the page adds later. */
    private const val NOKB_ON_JS = """function(){
 function fix(root){var l=root.querySelectorAll?root.querySelectorAll('textarea,input:not([type=file]):not([type=checkbox]):not([type=radio]),[contenteditable]'):[];
  for(var i=0;i<l.length;i++){var e=l[i];if(e.getAttribute('data-bu-im')===null){e.setAttribute('data-bu-im',e.getAttribute('inputmode')||'');}
   if(e.getAttribute('inputmode')!=='none')e.setAttribute('inputmode','none');}}
 fix(document);
 if(!window.__buObs){window.__buObs=new MutationObserver(function(){fix(document);});window.__buObs.observe(document.documentElement,{childList:true,subtree:true});}
}"""

    private const val NOKB_OFF_JS = """function(){
 if(window.__buObs){window.__buObs.disconnect();window.__buObs=null;}
 var l=document.querySelectorAll('[data-bu-im]');
 for(var i=0;i<l.length;i++){var e=l[i],o=e.getAttribute('data-bu-im');if(o)e.setAttribute('inputmode',o);else e.removeAttribute('inputmode');e.removeAttribute('data-bu-im');}
}"""

    /**
     * Looks at the page and answers {state, fx, fy} (fx / fy = the element's centre as a fraction of the view). kind:
     *  - send   : state stop (a stop / cancel-generating button is there), send (a visible, enabled Send button), send_disabled, none
     *  - plus   : the "+" / attach button of the composer (found / none)
     *  - upload : the "Upload" item of the opened menu (found / none)
     */
    private const val FIND_JS = """function(kind,rule){
 function rect(e){return e.getBoundingClientRect();}
 function vis(e){var r=rect(e);if(r.width<6||r.height<6)return false;var s=getComputedStyle(e);if(s.visibility==='hidden'||s.display==='none'||parseFloat(s.opacity)<0.05)return false;return r.bottom>0&&r.top<innerHeight&&r.right>0&&r.left<innerWidth;}
 function dis(e){if(e.disabled||e.getAttribute('aria-disabled')==='true'||e.hasAttribute('data-disabled'))return true;var s=getComputedStyle(e);return s.pointerEvents==='none'||parseFloat(s.opacity)<0.35;}
 function attr(e){return((e.getAttribute('aria-label')||'')+' '+(e.getAttribute('title')||'')+' '+(e.getAttribute('data-testid')||'')+' '+(e.getAttribute('name')||'')).toLowerCase();}
 function txt(e){return(e.textContent||'').trim().toLowerCase().replace(/\s+/g,' ');}
 function out(state,e){if(!e)return JSON.stringify({state:state});var r=rect(e);return JSON.stringify({state:state,fx:(r.left+r.width/2)/innerWidth,fy:(r.top+r.height/2)/innerHeight});}
 var els=[].slice.call(document.querySelectorAll('button,[role=button],[role=menuitem],[role=option],a,label,li,div[tabindex],span[tabindex]')).filter(vis);
 var i,e,a,t;
 function at(c){return((c.getAttribute('aria-label')||'')+' '+(c.getAttribute('title')||'')).trim().toLowerCase();}
 // taught element: undefined = no rule, null = rule but not on the page now, else the element
 function byRule(r){
  if(!r)return undefined;
  var el=null;
  try{if(r.sel)el=document.querySelector(r.sel);}catch(x){}
  if(el&&vis(el))return el;
  for(var j=0;j<els.length;j++){var c=els[j];if(r.aria&&at(c)===r.aria)return c;if(r.text&&txt(c)===r.text)return c;}
  return null;
 }
 var ru=byRule(rule);
 if(kind==='send'){
  var stopRe=/(stop|interrupt|abort|cancel generat|থাম)/,noRe=/(stop|cancel|voice|mic|dictat|record|audio|attach|upload|feedback|resend|retry|share|copy)/,sendRe=/(\bsend\b|send-?message|send-?button|submit|পাঠা)/;
  var stop=null,send=null;
  for(i=0;i<els.length;i++){e=els[i];a=attr(e);
   if(e.getAttribute('role')==='menuitem')continue;
   if(stopRe.test(a)&&!/send/.test(a)){stop=e;continue;}
   if(sendRe.test(a)&&!noRe.test(a)){if(!send||rect(e).top>=rect(send).top)send=e;}
  }
  if(stop)return out('stop',stop);
  if(ru!==undefined){
   if(!ru)return out('none');
   var ra=attr(ru);
   if(stopRe.test(ra)&&!/send/.test(ra))return out('stop',ru);
   return out(dis(ru)?'send_disabled':'send',ru);
  }
  if(!send){
   var subs=[].slice.call(document.querySelectorAll('form button[type=submit]')).filter(vis);
   for(i=0;i<subs.length;i++){var f=subs[i].form;if(f&&f.querySelector('textarea,[contenteditable],input[type=text]')&&!/(stop|cancel)/.test(attr(subs[i]))){send=subs[i];}}
  }
  if(send)return out(dis(send)?'send_disabled':'send',send);
  return out('none');
 }
 if(kind==='plus'){
  if(ru!==undefined)return ru?out('found',ru):out('none');
  var best=null,bs=0;
  for(i=0;i<els.length;i++){e=els[i];
   var role=e.getAttribute('role');if(role==='menuitem'||role==='option'||dis(e))continue;
   a=attr(e);t=txt(e);var s=0;
   if(t==='+'||a.trim()==='+')s=5;
   else if(/(add (files|file|photo|photos|image|images|attachment|attachments|content)|attach|upload|paperclip|add-?files)/.test(a))s=4;
   else if(/^\s*add\b/.test(a)||/^plus\b/.test(a))s=3;
   if(/(new chat|new tab|new project|bookmark|download|close)/.test(a))s=0;
   if(s===0)continue;
   var r=rect(e);if(r.width>140)continue;
   if(s>bs||(s===bs&&best&&r.top>rect(best).top)){best=e;bs=s;}
  }
  return best?out('found',best):out('none');
 }
 if(kind==='upload'){
  if(ru!==undefined)return ru?out('found',ru):out('none');
  var up=null,bl=999;
  var re=/^(upload( a)?( file| files| photo| photos| image| images| document| documents)?( from (device|computer|phone))?|add (a )?(file|files|photo|photos)|attach( a)? (file|files)|from (device|computer|phone|files))/;
  for(i=0;i<els.length;i++){e=els[i];t=txt(e);a=attr(e).trim();var k=t||a;
   if(k.length>40)continue;
   if(!re.test(k)&&!re.test(a))continue;
   if(/(artifact|project|drive|github|library)/.test(k))continue;
   if(k.length<bl){up=e;bl=k.length;}
  }
  return up?out('found',up):out('none');
 }
 return out('none');
}"""
}
