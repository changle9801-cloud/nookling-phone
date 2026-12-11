package org.nookling.phone

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.util.Log
import android.view.View
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader

/**
 * The pages the app carries (assets/web: the box home, her over the other apps, three.js, her model and the
 * furniture), served to its WebViews from the app itself at https://appassets.androidplatform.net/assets/web/.
 * Nothing is fetched from anywhere else.
 */
object Pages {
    const val TAG = "Nookling"
    private const val BASE = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}/assets/web/"
    const val ROOM = "${BASE}room.html"
    const val PET = "${BASE}pet.html"
    const val SETTINGS = "${BASE}settings.html"
    const val MEMORY = "${BASE}memory.html"

    fun roomUrl(model: String, style: String = Prefs.STYLE_FIGURINE, accCsv: String = ""): String =
        "$ROOM?model=${android.net.Uri.encode(model)}&style=${android.net.Uri.encode(style)}" +
            if (accCsv.isNotBlank()) "&acc=${android.net.Uri.encode(accCsv)}" else ""

    fun petUrl(model: String, style: String = Prefs.STYLE_FIGURINE, accCsv: String = ""): String =
        "$PET?model=${android.net.Uri.encode(model)}&style=${android.net.Uri.encode(style)}" +
            if (accCsv.isNotBlank()) "&acc=${android.net.Uri.encode(accCsv)}" else ""

    fun ours(url: String?): Boolean = url != null && url.startsWith(BASE)

    /**
     * A WebView for one of the pages, with ``bridge`` as window.nooklingAndroid. ``seeThrough``: nothing drawn
     * behind the page (her over another app).
     */
    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun webView(context: Context, bridge: Any, seeThrough: Boolean, onGone: (WebView) -> Unit): WebView {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG) // chrome://inspect on the computer, over adb
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
        val v = WebView(context)
        if (seeThrough) v.setBackgroundColor(Color.TRANSPARENT)
        v.isVerticalScrollBarEnabled = false
        v.isHorizontalScrollBarEnabled = false
        v.overScrollMode = View.OVER_SCROLL_NEVER
        with(v.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = true
        }
        v.addJavascriptInterface(bridge, "nooklingAndroid")
        v.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (ours(request.url.toString())) return false
                if (request.isForMainFrame) {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, request.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                }
                return true
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                // The page's process died (out of memory, say). Not handled, the whole app would go with it.
                Log.w(TAG, "a page's process is gone (crashed: ${detail.didCrash()})")
                onGone(view)
                return true
            }
        }
        v.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                Log.d(TAG, "page: ${m.message()} (${m.sourceId()}:${m.lineNumber()})")
                return true
            }
        }
        return v
    }

    /** Tells the page to draw or to stop drawing altogether (her.js drawLoop). */
    fun setAwake(v: WebView?, yes: Boolean) {
        v?.evaluateJavascript("window.nookling&&window.nookling.setAwake($yes)", null)
    }
}
