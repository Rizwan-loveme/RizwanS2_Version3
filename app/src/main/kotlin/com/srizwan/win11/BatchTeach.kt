package com.srizwan.win11

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.srizwan.chooser.data.ChooserPrefs

/**
 * Teach the batch upload which page element to touch (started from the chooser's Batch settings: "Teach the + button / Upload item / Send button").
 *
 * A small bar floats over the page with a Pick (target) icon and a Cancel icon. The page works normally until Pick is pressed, so the user
 * can first get the page into the right state (type something, attach a file, open the + menu so the Upload item is visible). After Pick the
 * next tap is NOT given to the page: it is turned into the element under the finger (a CSS selector plus its aria-label / text) and saved
 * for this website. [BatchAuto] then uses that element instead of its automatic search.
 */
internal object BatchTeach {

    private var bar: View? = null
    private var overlay: View? = null
    private var label: TextView? = null

    fun start(a: MainActivity, role: String) {
        cancel()
        val wv = BatchAuto.targetWebView(a)
        val host = BatchAuto.hostOf(wv)
        if (wv == null || host == null || role !in setOf("plus", "upload", "send")) {
            Toast.makeText(a, "Open the web page first", Toast.LENGTH_SHORT).show()
            return
        }
        val host0 = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        val d = a.resources.displayMetrics.density
        fun dp(v: Float) = (v * d).toInt()
        val name = when (role) { "plus" -> "+ (attach) button"; "upload" -> "Upload item (open the + menu first)"; else -> "Send button (type or attach something first)" }

        val text = TextView(a).apply {
            setTextColor(Color.WHITE); textSize = 13f; maxLines = 3
            text = "Teach: $name. Press the target icon, then tap it on the page."
        }
        label = text
        val pick = ImageView(a).apply {
            setImageResource(R.drawable.ic_batch_pick)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#43D17A")) }
            contentDescription = "Pick the element"
            setOnClickListener { armPicker(a, role, host) }
        }
        val close = ImageView(a).apply {
            setImageResource(R.drawable.ic_batch_stop)
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#FF4D4F")) }
            contentDescription = "Cancel"
            setOnClickListener { cancel() }
        }
        val row = LinearLayout(a).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(8f), dp(10f), dp(8f))
            background = GradientDrawable().apply { cornerRadius = dp(26f).toFloat(); setColor(Color.parseColor("#E6202124")) }
            elevation = 16 * d
            addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8f) })
            addView(pick, LinearLayout.LayoutParams(dp(44f), dp(44f)).apply { marginEnd = dp(8f) })
            addView(close, LinearLayout.LayoutParams(dp(44f), dp(44f)))
        }
        host0.addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            leftMargin = dp(12f); rightMargin = dp(12f); bottomMargin = dp(96f)
        })
        bar = row
    }

    /** From now on the next tap picks the element: a transparent layer over the page takes the touch. */
    private fun armPicker(a: MainActivity, role: String, host: String) {
        val host0 = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        val wv = BatchAuto.targetWebView(a) ?: run { cancel(); return }
        if (overlay != null) return
        label?.text = "Tap the element on the page now"
        val layer = View(a).apply {
            setBackgroundColor(Color.parseColor("#22FFFFFF"))
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    val loc = IntArray(2)
                    wv.getLocationOnScreen(loc)
                    val fx = (ev.rawX - loc[0]) / wv.width
                    val fy = (ev.rawY - loc[1]) / wv.height
                    if (fx in 0f..1f && fy in 0f..1f) describe(a, wv, role, host, fx, fy)
                    else Toast.makeText(a, "Tap inside the page", Toast.LENGTH_SHORT).show()
                }
                true
            }
        }
        host0.addView(layer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        overlay = layer
        bar?.bringToFront()
    }

    private fun describe(a: MainActivity, wv: android.webkit.WebView, role: String, host: String, fx: Float, fy: Float) {
        wv.evaluateJavascript("($DESCRIBE_JS)($fx,$fy)") { raw ->
            val j = BatchAuto.parseJson(raw)
            if (j.optString("sel").isBlank()) {
                Toast.makeText(a, "No element there, try again", Toast.LENGTH_SHORT).show()
            } else {
                ChooserPrefs.setBatchRule(a, host, role, j.toString())
                val what = j.optString("aria").ifBlank { j.optString("text") }.ifBlank { j.optString("tag") }
                Toast.makeText(a, "Saved for $host: $what", Toast.LENGTH_LONG).show()
                cancel()
            }
        }
    }

    fun cancel() {
        overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
        bar?.let { (it.parent as? ViewGroup)?.removeView(it) }
        overlay = null
        bar = null
        label = null
    }

    /** The element at (fx, fy) (fractions of the view) -> {sel, aria, text, tag}: its nearest clickable parent and a selector for it. */
    private const val DESCRIBE_JS = """function(fx,fy){
 var x=fx*innerWidth,y=fy*innerHeight;var e=document.elementFromPoint(x,y);if(!e)return JSON.stringify({});
 var t=e,n=0,cl='button,a,[role=button],[role=menuitem],[role=option],[role=tab],label,li,summary,[tabindex],[onclick]';
 while(t&&n<6){if(t.matches&&t.matches(cl))break;t=t.parentElement;n++;}
 if(!t||n>=6)t=e;
 function esc(s){return(window.CSS&&CSS.escape)?CSS.escape(s):s;}
 function uniq(sel){try{return document.querySelectorAll(sel).length===1;}catch(z){return false;}}
 function q(v){return v.replace(/"/g,'\\"');}
 var sel='',id=t.id,tid=t.getAttribute('data-testid'),al=t.getAttribute('aria-label');
 if(id&&uniq('#'+esc(id)))sel='#'+esc(id);
 else if(tid&&uniq('[data-testid="'+q(tid)+'"]'))sel='[data-testid="'+q(tid)+'"]';
 else if(al&&uniq('[aria-label="'+q(al)+'"]'))sel='[aria-label="'+q(al)+'"]';
 if(!sel){
  var parts=[],c=t,d=0;
  while(c&&c.nodeType===1&&d<10){
   var seg=c.tagName.toLowerCase();
   if(c.id&&uniq('#'+esc(c.id))){parts.unshift('#'+esc(c.id));break;}
   var p=c.parentElement;
   if(p){var k=1,s2=c;while((s2=s2.previousElementSibling))if(s2.tagName===c.tagName)k++;seg+=':nth-of-type('+k+')';}
   parts.unshift(seg);
   if(c===document.body)break;
   c=p;d++;
  }
  sel=parts.join(' > ');
 }
 return JSON.stringify({sel:sel,aria:((al||'')+' '+(t.getAttribute('title')||'')).trim().toLowerCase(),text:(t.textContent||'').trim().toLowerCase().replace(/\s+/g,' ').slice(0,40),tag:t.tagName.toLowerCase()});
}"""
}
