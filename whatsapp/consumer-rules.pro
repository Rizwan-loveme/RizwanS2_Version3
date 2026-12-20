# The JavaScript bridge of the built-in WhatsApp Web: WebView finds these methods by name.
-keepclassmembers class com.srizwan.whatsapp.WaBridge {
    @android.webkit.JavascriptInterface <methods>;
}
