package com.rodrigo.misprecios.data

import com.rodrigo.misprecios.network.PriceScraper
import com.rodrigo.misprecios.network.ScrapedProduct
import com.rodrigo.misprecios.notifications.NotificationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object Repository {

    suspend fun preview(url: String, priceSelector: String? = null): ScrapedProduct =
        PriceScraper.fetch(url, priceSelector = priceSelector)

    suspend fun getAll(): List<Product> = withContext(Dispatchers.IO) { Database.getAllProducts() }

    suspend fun get(id: Long): Product? = withContext(Dispatchers.IO) { Database.getProduct(id) }

    suspend fun getHistory(id: Long): List<PriceHistoryEntry> = withContext(Dispatchers.IO) { Database.getHistory(id) }

    suspend fun addProduct(
        url: String,
        alias: String,
        scraped: ScrapedProduct,
        outOfStockKeyword: String? = null,
        priceSelector: String? = null,
        watchText: String? = null
    ): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val product = Product(
            url = url.trim(),
            alias = alias.ifBlank { scraped.name },
            name = scraped.name,
            imageUrl = scraped.imageUrl,
            storeName = scraped.storeName,
            currentPrice = scraped.price,
            previousPrice = null,
            currencySymbol = scraped.currencySymbol,
            lastCheckedAt = now,
            inStock = scraped.inStock,
            outOfStockKeyword = outOfStockKeyword?.trim()?.ifBlank { null },
            priceSelector = priceSelector?.trim()?.ifBlank { null },
            // Empieza en "no encontrado": si el texto ya está, la primera revisión avisa.
            watchText = watchText?.trim()?.ifBlank { null }
        )
        val id = Database.insertProduct(product)
        Database.insertHistory(PriceHistoryEntry(productId = id, price = scraped.price, checkedAt = now))
        id
    }

    /**
     * Actualiza solo los datos editables de un producto ya guardado (URL, alias, frase de
     * "agotado" y selector de precio), sin tocar el precio actual ni el historial. Los cambios
     * se aplican recién en la próxima revisión.
     */
    suspend fun updateProductFields(
        productId: Long,
        url: String,
        alias: String,
        outOfStockKeyword: String,
        priceSelector: String,
        watchText: String = ""
    ): Unit = withContext(Dispatchers.IO) {
        val existing = Database.getProduct(productId) ?: return@withContext
        val newWatchText = watchText.trim().ifBlank { null }
        val updated = existing.copy(
            url = url.trim().ifBlank { existing.url },
            alias = alias.trim().ifBlank { existing.alias },
            outOfStockKeyword = outOfStockKeyword.trim().ifBlank { null },
            priceSelector = priceSelector.trim().ifBlank { null },
            watchText = newWatchText
        ).let {
            // Si cambió el texto vigilado, se olvida el estado anterior para avisar de nuevo.
            if (it.watchText == existing.watchText) it
            else it.copy(watchTextFound = false, watchTextSnippet = null)
        }
        Database.updateProduct(updated)
    }

    suspend fun deleteProduct(product: Product) = withContext(Dispatchers.IO) {
        Database.deleteProduct(product.id)
    }

    /**
     * Arma un archivo de respaldo en formato JSON con todos los productos guardados y su
     * historial de precios completo, para guardarlo donde se quiera y poder recuperarlo si
     * hace falta. El formato es el mismo que en Android (ver [BackupJson]).
     */
    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        BackupJson.encode(Database.getAllProducts().map { BackupEntry(it, Database.getHistory(it.id)) })
    }

    /**
     * Carga productos desde un archivo de respaldo generado por [exportBackupJson]. Los
     * productos cuyo URL ya existe se omiten (para no duplicar); el resto se agrega como
     * nuevo, con su historial de precios completo.
     */
    suspend fun importBackupJson(json: String): BackupResult = withContext(Dispatchers.IO) {
        BackupJson.import(
            json = json,
            existingUrls = Database.getAllProducts().map { it.url }.toSet(),
            insertProduct = { Database.insertProduct(it) },
            insertHistory = { Database.insertHistory(it) }
        )
    }

    /**
     * Revisa todos los productos, actualiza los que cambiaron de precio o disponibilidad
     * y dispara notificaciones. Devuelve la cantidad de productos que cambiaron de precio.
     * La regla de qué cuenta como cambio está en [PriceChangeDetector].
     */
    suspend fun checkAllPrices(notifyOnlyOnDrop: Boolean): Int = withContext(Dispatchers.IO) {
        val products = Database.getAllProducts()
        var changedCount = 0

        for (product in products) {
            val scraped = runCatching {
                PriceScraper.fetch(product.url, product.outOfStockKeyword, product.priceSelector, product.watchText)
            }.getOrNull() ?: continue

            val outcome = PriceChangeDetector.evaluate(product, scraped, notifyOnlyOnDrop)
            val updated = outcome.updated
            Database.updateProduct(updated)
            outcome.historyEntry?.let {
                Database.insertHistory(it)
                changedCount++
            }

            when (val alert = outcome.alert) {
                is PriceAlert.BackInStock -> NotificationHelper.showBackInStockNotification(
                    productName = updated.alias,
                    price = alert.price,
                    currencySymbol = updated.currencySymbol,
                    productUrl = updated.url
                )
                is PriceAlert.PriceChanged -> NotificationHelper.showPriceChangeNotification(
                    productName = updated.alias,
                    oldPrice = alert.oldPrice,
                    newPrice = alert.newPrice,
                    currencySymbol = updated.currencySymbol,
                    productUrl = updated.url
                )
                // El aviso de texto vigilado viaja aparte, en outcome.watchAlert.
                is PriceAlert.WatchTextAppeared, null -> Unit
            }
            outcome.watchAlert?.let { watch ->
                NotificationHelper.showWatchTextNotification(
                    productName = updated.alias,
                    watchText = watch.watchText,
                    snippet = watch.snippet,
                    productUrl = updated.url
                )
            }
        }
        changedCount
    }
}
