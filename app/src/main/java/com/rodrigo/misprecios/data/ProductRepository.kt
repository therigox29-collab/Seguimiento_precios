package com.rodrigo.misprecios.data

import android.content.Context
import com.rodrigo.misprecios.network.PriceScraper
import com.rodrigo.misprecios.network.ScrapedProduct
import com.rodrigo.misprecios.notifications.NotificationHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** Resumen de una revisión de precios. */
data class CheckReport(
    val okCount: Int,
    val failedCount: Int,
    val changedCount: Int,
    val errors: List<String>
)

class ProductRepository(context: Context) {

    private val dao = AppDatabase.getInstance(context).productDao()
    private val notificationHelper = NotificationHelper(context)
    private val settingsRepository = SettingsRepository(context)

    fun observeAll(): Flow<List<Product>> = dao.observeAll()

    fun observeById(id: Long): Flow<Product?> = dao.observeById(id)

    fun observeHistory(id: Long): Flow<List<PriceHistoryEntry>> = dao.observeHistory(id)

    /** Detecta los datos de un producto a partir de su URL, sin guardarlo todavía. */
    suspend fun preview(url: String, priceSelector: String? = null): ScrapedProduct =
        PriceScraper.fetch(url, priceSelector = priceSelector)

    suspend fun addProduct(
        url: String,
        alias: String,
        scraped: ScrapedProduct,
        outOfStockKeyword: String? = null,
        priceSelector: String? = null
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
            priceSelector = priceSelector?.trim()?.ifBlank { null }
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
        priceSelector: String
    ) {
        val existing = dao.getById(productId) ?: return
        val updated = existing.copy(
            url = url.trim().ifBlank { existing.url },
            alias = alias.trim().ifBlank { existing.alias },
            outOfStockKeyword = outOfStockKeyword.trim().ifBlank { null },
            priceSelector = priceSelector.trim().ifBlank { null }
        )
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
     * una notificación. La regla de qué cuenta como cambio está en [PriceChangeDetector].
     *
     * Guarda un resumen (cuántos se leyeron bien, cuáles fallaron y por qué) para que se
     * pueda ver en Ajustes si el chequeo automático corre y qué tiendas dan error.
     *
     * @param auto true si la revisión la disparó el chequeo automático (no el botón ↻).
     */
    suspend fun checkAllPrices(auto: Boolean): CheckReport {
        val products = dao.getAll()
        val settings = settingsSnapshot()
        var changedCount = 0
        var okCount = 0
        val errors = mutableListOf<String>()

        for (product in products) {
            val scraped = try {
                PriceScraper.fetch(product.url, product.outOfStockKeyword, product.priceSelector)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors += "${product.alias}: ${describeError(e)}"
                continue
            }
            okCount++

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
                null -> Unit
            }
        }

        val report = CheckReport(okCount = okCount, failedCount = errors.size, changedCount = changedCount, errors = errors)
        runCatching {
            settingsRepository.saveCheckResult(
                at = System.currentTimeMillis(),
                auto = auto,
                ok = okCount,
                failed = errors.size,
                errors = errors.joinToString("\n")
            )
        }
        return report
    }

    private fun describeError(e: Exception): String {
        val message = e.message?.takeIf { it.isNotBlank() }?.take(140)
        return when (e) {
            is java.net.SocketTimeoutException -> "la tienda tardó demasiado en responder"
            is java.net.UnknownHostException -> "sin conexión a internet"
            else -> message ?: e.javaClass.simpleName
        }
    }

    private suspend fun settingsSnapshot(): AppSettings = settingsRepository.settingsFlow.first()
}
