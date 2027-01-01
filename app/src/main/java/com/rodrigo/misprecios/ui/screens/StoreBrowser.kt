package com.rodrigo.misprecios.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.rodrigo.misprecios.network.LoadedPage
import com.rodrigo.misprecios.network.StoreWebViewClient
import com.rodrigo.misprecios.network.readPage
import com.rodrigo.misprecios.network.withScheme

/**
 * Navegador visible dentro de la app, para tiendas que no muestran el producto sin iniciar
 * sesión (Mercado Libre). El usuario ingresa a su cuenta en la página de la propia tienda; la app
 * no ve ni guarda la contraseña, solo quedan las cookies de la sesión, como en cualquier
 * navegador. WebViewPageLoader usa esas mismas cookies en las revisiones automáticas.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreBrowser(url: String, onClose: () -> Unit, onRead: (LoadedPage) -> Unit) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var host by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var readFailed by remember { mutableStateOf(false) }

    BackHandler {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onClose()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                // El dominio a la vista, para que se sepa en qué sitio se está escribiendo la clave.
                title = { Text(host.ifBlank { "Abriendo..." }, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                    }
                }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            Text(
                if (readFailed) "Todavía no se pudo leer la página. Esperá a que cargue y tocá de nuevo."
                else "Si te pide iniciar sesión, hacelo acá. Cuando veas el producto, tocá el botón de abajo.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { context ->
                    WebView(context).apply {
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        webViewClient = object : StoreWebViewClient() {
                            override fun onPageStarted(view: WebView, startedUrl: String, favicon: android.graphics.Bitmap?) {
                                host = Uri.parse(startedUrl).host.orEmpty()
                                loading = true
                            }

                            override fun onPageFinished(view: WebView, finishedUrl: String) {
                                loading = false
                                // Guarda la sesión en disco ya mismo, por si se cierra la app.
                                CookieManager.getInstance().flush()
                            }
                        }
                        loadUrl(withScheme(url))
                        webView = this
                    }
                },
                onRelease = { it.stopLoading(); it.destroy() }
            )
            Button(
                onClick = {
                    webView?.let { view ->
                        readPage(view) { page -> if (page == null) readFailed = true else onRead(page) }
                    }
                },
                enabled = webView != null && !loading,
                modifier = Modifier.fillMaxWidth().padding(16.dp)
            ) {
                Text(if (loading) "Cargando..." else "Leer el precio de esta página")
            }
        }
    }
}
