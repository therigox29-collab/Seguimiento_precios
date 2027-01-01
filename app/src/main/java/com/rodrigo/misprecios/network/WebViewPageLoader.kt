package com.rodrigo.misprecios.network

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

/** Agrega https:// si el usuario pegó la dirección sin eso. */
fun withScheme(url: String): String = url.trim().let {
    if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
}

/**
 * Cliente común a los dos navegadores (el invisible y el visible). Las tiendas intentan abrir
 * su propia app con direcciones como meli:// o intent://, que un WebView no entiende y termina
 * mostrando una página de error: se ignoran para quedarse en la página web.
 */
open class StoreWebViewClient : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val scheme = request.url.scheme?.lowercase()
        return scheme != "http" && scheme != "https"
    }
}

/** Lee el HTML de lo que muestra [webView] en este momento; entrega null si no se pudo. */
fun readPage(webView: WebView, onRead: (LoadedPage?) -> Unit) {
    webView.evaluateJavascript("document.documentElement.outerHTML") { raw ->
        val html = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
        val current = webView.url
        onRead(if (html.isNullOrBlank() || current == null) null else LoadedPage(html, current))
    }
}

/** HTML de una página abierta en el navegador interno, con la dirección final (tras redirecciones). */
class LoadedPage(val html: String, val finalUrl: String)

/**
 * Abre una página en un navegador interno invisible (WebView) y devuelve su HTML ya armado.
 *
 * Sirve para páginas que necesitan JavaScript o una sesión iniciada. Comparte las cookies con
 * el navegador visible (StoreBrowser): si el usuario ingresó a su cuenta ahí, las revisiones
 * automáticas ven la página con esa misma sesión.
 */
object WebViewPageLoader {

    private const val TIMEOUT_MS = 40_000L
    private const val SETTLE_MS = 2_500L
    private const val RETRY_MS = 2_000L
    private const val MAX_RETRIES = 3

    suspend fun load(context: Context, url: String): LoadedPage? = withTimeoutOrNull(TIMEOUT_MS) {
        withContext(Dispatchers.Main) { loadOnMain(context.applicationContext, url) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun loadOnMain(context: Context, url: String): LoadedPage? =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            val webView = WebView(context)
            var done = false

            fun finish(page: LoadedPage?) {
                if (done) return
                done = true
                handler.removeCallbacksAndMessages(null)
                runCatching {
                    webView.stopLoading()
                    webView.destroy()
                }
                if (cont.isActive) cont.resume(page)
            }

            // Lee el HTML actual. Si está en la página de ingreso espera un poco más, por si con
            // la sesión ya iniciada redirige sola al producto. Si no, se entrega igual y el
            // scraper avisa que hay que iniciar sesión.
            fun grab(attempt: Int) {
                if (done) return
                readPage(webView) { page ->
                    val waiting = page == null || PriceScraper.isLoginPage(page.finalUrl)
                    if (waiting && attempt < MAX_RETRIES) {
                        handler.postDelayed({ grab(attempt + 1) }, RETRY_MS)
                    } else {
                        finish(page)
                    }
                }
            }

            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.loadsImagesAutomatically = false
            webView.webViewClient = object : StoreWebViewClient() {
                override fun onPageFinished(view: WebView, finishedUrl: String) {
                    // Puede llamarse varias veces (redirecciones): se espera a la última.
                    handler.removeCallbacksAndMessages(null)
                    handler.postDelayed({ grab(0) }, SETTLE_MS)
                }
            }
            cont.invokeOnCancellation { handler.post { finish(null) } }
            webView.loadUrl(url)
        }
}
