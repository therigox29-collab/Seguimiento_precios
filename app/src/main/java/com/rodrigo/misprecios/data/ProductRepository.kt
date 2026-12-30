package com.rodrigo.misprecios.data

import android.content.Context
import com.rodrigo.misprecios.network.LoadedPage
import com.rodrigo.misprecios.network.PriceScraper
import com.rodrigo.misprecios.network.ScrapeException
import com.rodrigo.misprecios.network.WebViewPageLoader
import com.rodrigo.misprecios.network.withScheme
import kotlin.coroutines.cancellation.CancellationException
import com.rodrigo.misprecios.network.ScrapedProduct
import com.rodrigo.misprecios.notifications.NotificationHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

class ProductRepository(context: Context) {

    private val appContext = context.applicationContext

    private val dao = AppDatabase.getInstance(context).productDao()
    private val notificationHelper = NotificationHelper(context)
    private val settingsRepository = SettingsRepository(context)

    fun observeAll(): Flow<List<Product>> = dao.observeAll()

    fun observeById(id: Long): Flow<Product?> = dao.observeById(id)

    fun observeHistory(id: Long): Flow<List<PriceHistoryEntry>> = dao.observeHistory(id)

    /** Detecta los datos de un producto a partir de su URL, sin guardarlo todavía. */
    suspend fun preview(url: String, priceSelector: String? = null): ScrapedProduct =
        scrape(url, priceSelector = priceSelector)

    /** Lee los datos de una página que el usuario ya tiene abierta en el navegador de la app. */
    suspend fun previewFromPage(page: LoadedPage, priceSelector: String? = null): ScrapedProduct =
        PriceScraper.extractFromHtml(page.html, page.finalUrl, priceSelector = priceSelector)

    /**
     * Lee la página con una descarga simple y, si falla, la vuelve a abrir en el navegador
     * interno del celular. Mercado Libre va directo al navegador interno, que conserva la
     * sesión que el usuario haya iniciado en la app (ver StoreBrowser).
     */
    private suspend fun scrape(
        url: String,
        outOfStockKeyword: String? = null,
        priceSelector: String? = null,
        watchText: String? = null
    ): ScrapedProduct {
        if (PriceScraper.prefersBrowser(url)) {
            val page = WebViewPageLoader.load(appContext, withScheme(url))
                ?: throw ScrapeException("La página de Mercado Libre tardó demasiado en abrir. Probá de nuevo.")
            return PriceScraper.extractFromHtml(page.html, page.finalUrl, outOfStockKeyword, priceSelector, watchText)
        }
        val firstError = try {
            return PriceScraper.fetch(url, outOfStockKeyword, priceSelector, watchText)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        val page = WebViewPageLoader.load(appContext, withScheme(url)) ?: throw firstError
        return PriceScraper.extractFromHtml(page.html, page.finalUrl, outOfStockKeyword, priceSelector, watchText)
    }

    suspend fun addProduct(
        url: String,
        alias: String,
        scraped: ScrapedProduct,
        outOfStockKeyword: String? = null,
        priceSelector: String? = null,
        watchText: String? = null
    ): Long {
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
        val id = dao.insert(product)
        dao.insertHistory(PriceHistoryEntry(productId = id, price = scraped.price, checkedAt = now))
        return id
    }

    /**
     * Actualiza solo los datos editables de un producto ya guardado (URL, alias, frase de
     * "agotado" y selector de precio), sin tocar el precio actual ni el historial. Los cambios
     * se aplican recién en la próxima revisión (automática o con "Revisar ahora").
     */
    suspend fun updateProductFields(
        productId: Long,
        url: String,
        alias: String,
        outOfStockKeyword: String,
        priceSelector: String,
        watchText: String = ""
    ) {
        val existing = dao.getById(productId) ?: return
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
        dao.update(updated)
    }

    suspend fun deleteProduct(product: Product) = dao.delete(product)

    /**
     * Arma un archivo de respaldo en formato JSON con todos los productos guardados y su
     * historial de precios completo, para que el usuario lo guarde donde quiera (Drive, el
     * propio celular, etc.) y pueda recuperarlo si alguna vez tiene que reinstalar la app.
     * El formato es el mismo que en escritorio (ver [BackupJson]).
     */
    suspend fun exportBackupJson(): String =
        BackupJson.encode(dao.getAll().map { BackupEntry(it, dao.getHistoryOnce(it.id)) })

    /**
     * Carga productos desde un archivo de respaldo generado por [exportBackupJson]. Los
     * productos cuyo URL ya existe en la base se omiten (para no duplicar si el usuario
     * importa el mismo archivo más de una vez); el resto se agrega como nuevo, con su
     * historial de precios completo.
     */
    suspend fun importBackupJson(json: String): BackupResult =
        BackupJson.import(
            json = json,
            existingUrls = dao.getAll().map { it.url }.toSet(),
            insertProduct = { dao.insert(it) },
            insertHistory = { dao.insertHistory(it) }
        )

    /**
     * Revisa todos los productos guardados: consulta el precio actual, lo compara con el
     * último guardado y, si cambió (precio o disponibilidad), actualiza la base y dispara
     * una notificación. Devuelve la cantidad de productos cuyo precio cambió.
     * La regla de qué cuenta como cambio está en [PriceChangeDetector].
     */
    suspend fun checkAllPrices(): Int {
        val products = dao.getAll()
        val settings = settingsSnapshot()
        var changedCount = 0

        for (product in products) {
            val scraped = runCatching {
                scrape(product.url, product.outOfStockKeyword, product.priceSelector, product.watchText)
            }.getOrNull() ?: continue

            val outcome = PriceChangeDetector.evaluate(product, scraped, settings.notifyOnlyOnDrop)
            val updated = outcome.updated
            dao.update(updated)
            outcome.historyEntry?.let {
                dao.insertHistory(it)
                changedCount++
            }

            when (val alert = outcome.alert) {
                is PriceAlert.BackInStock -> notificationHelper.showBackInStockNotification(
                    productId = product.id,
                    productName = updated.alias,
                    price = alert.price,
                    currencySymbol = updated.currencySymbol,
                    productUrl = updated.url
                )
                is PriceAlert.PriceChanged -> notificationHelper.showPriceChangeNotification(
                    productId = product.id,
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
                notificationHelper.showWatchTextNotification(
                    productId = product.id,
                    productName = updated.alias,
                    watchText = watch.watchText,
                    snippet = watch.snippet,
                    productUrl = updated.url
                )
            }
        }
        return changedCount
    }

    private suspend fun settingsSnapshot(): AppSettings = settingsRepository.settingsFlow.first()
}
