package com.rodrigo.misprecios.data

import com.rodrigo.misprecios.network.PriceChangeGuard
import com.rodrigo.misprecios.network.ScrapedProduct

/** Aviso que hay que mostrarle al usuario después de revisar un producto. */
sealed interface PriceAlert {
    /** El producto volvió a tener stock. */
    data class BackInStock(val price: Double) : PriceAlert

    /** El precio cambió (y el ajuste "solo avisar si baja" permite avisar). */
    data class PriceChanged(val oldPrice: Double, val newPrice: Double) : PriceAlert

    /** Apareció en la página el texto que el usuario pidió vigilar (ej: un cupón). */
    data class WatchTextAppeared(val watchText: String, val snippet: String) : PriceAlert
}

/**
 * Qué hacer con un producto después de revisarlo.
 *
 * @property updated cómo debe quedar guardado el producto (siempre hay que guardarlo).
 * @property historyEntry nueva entrada del historial, solo si el precio cambió.
 * @property alert aviso de precio o stock para el usuario, o null si no corresponde avisar.
 * @property watchAlert aviso de que apareció el texto vigilado (ej: un cupón), o null. Va
 *           aparte de [alert] porque puede coincidir con un cambio de precio en la misma revisión.
 */
data class PriceCheckOutcome(
    val updated: Product,
    val historyEntry: PriceHistoryEntry?,
    val alert: PriceAlert?,
    val watchAlert: PriceAlert.WatchTextAppeared? = null
) {
    val priceChanged: Boolean get() = historyEntry != null
}

/**
 * Compara el producto guardado con lo que se acaba de leer de la tienda y decide qué
 * cambió. Es la misma regla en Android y escritorio:
 *
 * - Si el precio cambia de forma muy brusca (ver [PriceChangeGuard]) no se acepta en el
 *   momento: se guarda como "sospechoso" y solo se confirma si la revisión siguiente
 *   devuelve el mismo valor. Así una lectura equivocada no genera alertas falsas.
 * - Si vuelve a haber stock, se avisa siempre (sin importar "solo avisar si baja").
 * - Si cambia el precio, se avisa salvo que sea una subida y el usuario solo quiera bajas.
 * - Si el producto tiene un texto a vigilar (ej: "cupón"), se avisa cuando aparece en la
 *   página y antes no estaba. Mientras siga apareciendo no se repite el aviso.
 */
object PriceChangeDetector {

    fun evaluate(
        product: Product,
        scraped: ScrapedProduct,
        notifyOnlyOnDrop: Boolean,
        now: Long = System.currentTimeMillis()
    ): PriceCheckOutcome {
        val base = evaluatePrice(product, scraped, notifyOnlyOnDrop, now)
        val watchText = product.watchText?.trim()?.ifBlank { null }
            ?: return base.copy(updated = base.updated.copy(watchTextFound = false, watchTextSnippet = null))

        val snippet = scraped.watchTextSnippet
        val found = snippet != null
        val watchAlert = if (found && !product.watchTextFound) {
            PriceAlert.WatchTextAppeared(watchText, snippet!!)
        } else {
            null
        }
        return base.copy(
            updated = base.updated.copy(
                watchTextFound = found,
                watchTextSnippet = snippet
            ),
            watchAlert = watchAlert
        )
    }

    private fun evaluatePrice(
        product: Product,
        scraped: ScrapedProduct,
        notifyOnlyOnDrop: Boolean,
        now: Long
    ): PriceCheckOutcome {
        val priceChanged = scraped.price != product.currentPrice
        if (priceChanged &&
            PriceChangeGuard.isSuspicious(product.currentPrice, scraped.price) &&
            product.suspectPrice != scraped.price
        ) {
            // Primera vez que vemos este salto: esperar confirmación.
            return PriceCheckOutcome(
                updated = product.copy(suspectPrice = scraped.price, lastCheckedAt = now),
                historyEntry = null,
                alert = null
            )
        }

        val stockChanged = product.inStock != scraped.inStock
        if (!priceChanged && !stockChanged) {
            return PriceCheckOutcome(
                updated = product.copy(lastCheckedAt = now, suspectPrice = null),
                historyEntry = null,
                alert = null
            )
        }

        val updated = product.copy(
            previousPrice = if (priceChanged) product.currentPrice else product.previousPrice,
            currentPrice = scraped.price,
            name = scraped.name,
            imageUrl = scraped.imageUrl ?: product.imageUrl,
            currencySymbol = scraped.currencySymbol,
            inStock = scraped.inStock,
            lastCheckedAt = now,
            suspectPrice = null
        )
        val historyEntry = if (priceChanged) {
            PriceHistoryEntry(productId = product.id, price = scraped.price, checkedAt = now)
        } else {
            null
        }
        val backInStock = !product.inStock && scraped.inStock
        val alert = when {
            backInStock -> PriceAlert.BackInStock(scraped.price)
            priceChanged && (!notifyOnlyOnDrop || scraped.price < product.currentPrice) ->
                PriceAlert.PriceChanged(oldPrice = product.currentPrice, newPrice = scraped.price)
            else -> null
        }
        return PriceCheckOutcome(updated, historyEntry, alert)
    }
}
