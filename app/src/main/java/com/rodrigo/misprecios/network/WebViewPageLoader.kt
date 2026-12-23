package com.rodrigo.misprecios.network

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener
import kotlin.coroutines.resume

/** HTML de una página abierta en el navegador interno, con la dirección final (tras redirecciones). */
class LoadedPage(val html: String, val finalUrl: String)

/**
 * Abre una página en un navegador interno invisible (WebView) y devuelve su HTML ya armado.
 *
 * Algunas tiendas (Mercado Libre, por ejemplo) rechazan las descargas simples y muestran una
 * verificación que solo pasa un navegador de verdad, con JavaScript y cookies. El WebView se
 * comporta como el navegador del celular, así que la página llega como la vería el usuario.
 * Las cookies quedan guardadas, de modo que las siguientes revisiones suelen pasar directo.
 */
object WebViewPageLoader {

    private const val TIMEOUT_MS = 40_000L
    private const val SETTLE_MS = 2_500L
    private const val RETRY_MS = 2_000L
    private const val MAX_RETRIES = 8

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

            // Lee el HTML actual. Si todavía está en la verificación anti-bot, espera un poco
            // más: la página de verificación suele redirigir sola al producto.
            fun grab(attempt: Int) {
                if (done) return
                webView.evaluateJavascript("document.documentElement.outerHTML") { raw ->
                    val html = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull()
                    val current = webView.url ?: url
                    val waitingVerification = current.contains("account-verification") ||
                        html.isNullOrBlank()
                    if (waitingVerification && attempt < MAX_RETRIES) {
                        handler.postDelayed({ grab(attempt + 1) }, RETRY_MS)
                    } else {
                        finish(html?.let { LoadedPage(it, current) })
                    }
                }
            }

            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)
            webView.settings.javaScriptEnabled = true
            webView.settings.domStorageEnabled = true
            webView.settings.loadsImagesAutomatically = false
            webView.webViewClient = object : WebViewClient() {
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
