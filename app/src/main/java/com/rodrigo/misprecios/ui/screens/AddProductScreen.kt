package com.rodrigo.misprecios.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.rodrigo.misprecios.ui.AppViewModel
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProductScreen(viewModel: AppViewModel, onDone: () -> Unit) {
    var url by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var outOfStockKeyword by remember { mutableStateOf("") }
    var priceSelector by remember { mutableStateOf("") }
    var watchText by remember { mutableStateOf("") }
    var browserOpen by remember { mutableStateOf(false) }
    val previewState by viewModel.previewState.collectAsState()

    if (browserOpen) {
        StoreBrowser(
            url = url,
            onClose = { browserOpen = false },
            onRead = { page ->
                // Se sigue la página que el usuario tenía a la vista, no el link que pegó.
                url = page.finalUrl.substringBefore('#')
                browserOpen = false
                viewModel.previewPage(page, priceSelector)
            }
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Nuevo producto") },
                navigationIcon = {
                    IconButton(onClick = { viewModel.resetPreview(); onDone() }) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Volver")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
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
                    "precio (en la PC: clic derecho sobre el precio > Inspeccionar). Volvé a tocar " +
                    "\"Detectar precio\" para probarlo.",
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
                onClick = { viewModel.previewUrl(url, priceSelector) },
                enabled = url.isNotBlank() && previewState !is AppViewModel.PreviewState.Loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🔍 Detectar precio")
            }

            when (val state = previewState) {
                is AppViewModel.PreviewState.Loading -> {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is AppViewModel.PreviewState.Error -> {
                    Text(
                        state.message,
                        color = MaterialTheme.colorScheme.error
                    )
                    OutlinedButton(
                        onClick = { browserOpen = true },
                        enabled = url.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("🌐 Abrir la página y leer el precio")
                    }
                    Text(
                        "Si la tienda pide iniciar sesión, podés hacerlo ahí una sola vez.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                is AppViewModel.PreviewState.Success -> {
                    val scraped = state.scraped
                    val format = NumberFormat.getNumberInstance()

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = scraped.imageUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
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

                    Button(
                        onClick = {
                            viewModel.saveProduct(url, alias, scraped, outOfStockKeyword, priceSelector, watchText)
                            onDone()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("✓ Guardar y empezar a seguir")
                    }
                }
                AppViewModel.PreviewState.Idle -> {}
            }
        }
    }
}
