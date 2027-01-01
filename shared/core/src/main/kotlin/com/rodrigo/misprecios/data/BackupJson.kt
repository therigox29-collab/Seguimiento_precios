package com.rodrigo.misprecios.data

import org.json.JSONArray
import org.json.JSONObject

/** Resultado de importar una copia de seguridad: cuántos productos se agregaron y cuántos
 * ya existían (mismo URL) y por lo tanto se dejaron como estaban, para no duplicar. */
data class BackupResult(val imported: Int, val skipped: Int)

/** Un producto con su historial de precios completo, tal como va en la copia de seguridad. */
data class BackupEntry(val product: Product, val history: List<PriceHistoryEntry>)

/**
 * Formato JSON de la copia de seguridad, el mismo en Android y escritorio: un archivo
 * exportado en una app se puede importar en la otra.
 */
object BackupJson {

    const val BACKUP_VERSION = 1

    /** Arma el JSON de respaldo con todos los productos y su historial. */
    fun encode(entries: List<BackupEntry>, exportedAt: Long = System.currentTimeMillis()): String {
        val root = JSONObject()
        root.put("app", "MisPrecios")
        root.put("backupVersion", BACKUP_VERSION)
        root.put("exportedAt", exportedAt)

        val productsArray = JSONArray()
        for ((p, history) in entries) {
            val obj = JSONObject()
            obj.put("url", p.url)
            obj.put("alias", p.alias)
            obj.put("name", p.name)
            obj.put("imageUrl", p.imageUrl)
            obj.put("storeName", p.storeName)
            obj.put("currentPrice", p.currentPrice)
            obj.put("previousPrice", p.previousPrice)
            obj.put("currencySymbol", p.currencySymbol)
            obj.put("lastCheckedAt", p.lastCheckedAt)
            obj.put("inStock", p.inStock)
            obj.put("outOfStockKeyword", p.outOfStockKeyword)
            obj.put("priceSelector", p.priceSelector)
            obj.put("watchText", p.watchText)

            val historyArray = JSONArray()
            for (h in history) {
                val historyObj = JSONObject()
                historyObj.put("price", h.price)
                historyObj.put("checkedAt", h.checkedAt)
                historyArray.put(historyObj)
            }
            obj.put("history", historyArray)
            productsArray.put(obj)
        }
        root.put("products", productsArray)
        return root.toString(2)
    }

    /**
     * Lee un archivo de respaldo. Los productos vuelven con id = 0 (todavía no guardados) y el
     * historial con productId = 0; quien los guarde debe asignar el id nuevo. Se ignoran las
     * entradas sin URL.
     */
    fun decode(json: String, now: Long = System.currentTimeMillis()): List<BackupEntry> {
        val root = JSONObject(json)
        val productsArray = root.optJSONArray("products") ?: JSONArray()
        val result = mutableListOf<BackupEntry>()

        for (i in 0 until productsArray.length()) {
            val obj = productsArray.optJSONObject(i) ?: continue
            val url = obj.optString("url")
            if (url.isBlank()) continue

            val product = Product(
                url = url,
                alias = obj.optString("alias", url),
                name = obj.optString("name", url),
                imageUrl = obj.optNullableString("imageUrl"),
                storeName = obj.optString("storeName", "Tienda"),
                currentPrice = obj.optDouble("currentPrice", 0.0),
                previousPrice = if (obj.isNull("previousPrice")) null else obj.optDouble("previousPrice"),
                currencySymbol = obj.optString("currencySymbol", "$"),
                lastCheckedAt = obj.optLong("lastCheckedAt", now),
                inStock = obj.optBoolean("inStock", true),
                outOfStockKeyword = obj.optNullableString("outOfStockKeyword"),
                priceSelector = obj.optNullableString("priceSelector"),
                watchText = obj.optNullableString("watchText")
            )

            val historyArray = obj.optJSONArray("history") ?: JSONArray()
            val history = (0 until historyArray.length()).mapNotNull { j ->
                val historyObj = historyArray.optJSONObject(j) ?: return@mapNotNull null
                PriceHistoryEntry(
                    productId = 0,
                    price = historyObj.optDouble("price", 0.0),
                    checkedAt = historyObj.optLong("checkedAt", now)
                )
            }
            result.add(BackupEntry(product, history))
        }
        return result
    }

    /**
     * Importa un respaldo usando las funciones de guardado de cada app. Los productos cuyo URL
     * ya existe (o que se repiten dentro del mismo archivo) se omiten, para no duplicar si el
     * usuario importa el mismo archivo más de una vez.
     */
    suspend fun import(
        json: String,
        existingUrls: Set<String>,
        insertProduct: suspend (Product) -> Long,
        insertHistory: suspend (PriceHistoryEntry) -> Unit
    ): BackupResult {
        val knownUrls = existingUrls.toMutableSet()
        var imported = 0
        var skipped = 0
        for ((product, history) in decode(json)) {
            if (!knownUrls.add(product.url)) {
                skipped++
                continue
            }
            val newId = insertProduct(product)
            for (h in history) insertHistory(h.copy(productId = newId))
            imported++
        }
        return BackupResult(imported = imported, skipped = skipped)
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (isNull(key)) null else optString(key).ifBlank { null }
}
