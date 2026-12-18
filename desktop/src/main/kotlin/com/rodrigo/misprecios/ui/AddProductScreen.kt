package com.rodrigo.misprecios.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rodrigo.misprecios.data.Repository
import com.rodrigo.misprecios.network.ScrapedProduct
import kotlinx.coroutines.launch
import java.text.NumberFormat

private sealed class PreviewState {
    object Idle : PreviewState()
    object Loading : PreviewState()
    data class Success(val scraped: ScrapedProduct) : PreviewState()
    data class Error(val message: String) : PreviewState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProductScreen(onDone: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var outOfStockKeyword by remember { mutableStateOf("") }
    var priceSelector by remember { mutableStateOf("") }
    var watchText by remember { mutableStateOf("") }
    var previewState by remember { mutableStateOf<PreviewState>(PreviewState.Idle) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nuevo producto") },
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("URL del producto") },
                placeholder = { Text("https://www.tienda.com/producto/...") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = priceSelector,
                onValueChange = { priceSelector = it },
                label = { Text("Selector CSS del precio (opcional, avanzado)") },
                placeholder = { Text("Ej: .product-info .price-final") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Text(
                "Solo si el precio detectado sale mal: indicá qué elemento de la página tiene el " +
                    "precio (clic derecho sobre el precio en el navegador > Inspeccionar). Volvé a tocar " +
                    "\"Detectar precio\" para probarlo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = {
                    previewState = PreviewState.Loading
                    scope.launch {
                        previewState = try {
                            PreviewState.Success(Repository.preview(url, priceSelector.ifBlank { null }))
                        } catch (e: Exception) {
                            PreviewState.Error(e.message ?: "No pudimos leer esa página")
                        }
                    }
                },
                enabled = url.isNotBlank() && previewState !is PreviewState.Loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🔍 Detectar precio")
            }

            when (val state = previewState) {
                is PreviewState.Loading -> {
                    Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                        CircularProgressIndicator()
                    }
                }
                is PreviewState.Error -> {
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                }
                is PreviewState.Success -> {
                    val scraped = state.scraped
                    val format = NumberFormat.getNumberInstance()

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NetworkImage(url = scraped.imageUrl, modifier = Modifier.size(56.dp))
                            Column {
                                Text(scraped.name, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                Text(
                                    "${scraped.currencySymbol}${format.format(scraped.price)}",
                                    fontWeight = FontWeight.ExtraBold,
                                    style = MaterialTheme.typography.headlineSmall
                                )
                                Text(
                                    "Detectado con: ${scraped.source.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it },
                        label = { Text("Alias (opcional)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    OutlinedTextField(
                        value = outOfStockKeyword,
                        onValueChange = { outOfStockKeyword = it },
                        label = { Text("Frase de \"agotado\" (opcional)") },
                        placeholder = { Text("Ej: Fuera de stock") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Text(
                        "Si la detección automática no funciona para esta tienda, escribí acá " +
                            "la frase exacta que la página muestra cuando no hay stock. Mientras " +
                            "esa frase esté en la página, la app va a marcar el producto como agotado.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = watchText,
                        onValueChange = { watchText = it },
                        label = { Text("Avisarme si aparece este texto (opcional)") },
                        placeholder = { Text("Ej: cupón") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Text(
                        WATCH_TEXT_HELP,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = {
                            scope.launch {
                                Repository.addProduct(url, alias, scraped, outOfStockKeyword, priceSelector, watchText)
                                requestRefresh()
                                onDone()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("✓ Guardar y empezar a seguir")
                    }
                }
                PreviewState.Idle -> {}
            }
        }
    }
}
