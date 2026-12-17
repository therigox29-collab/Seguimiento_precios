package com.rodrigo.misprecios.data

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BackupJsonTest {

    private val product = Product(
        id = 3, url = "https://tienda/a", alias = "A", name = "Producto A", imageUrl = null,
        storeName = "Tienda", currentPrice = 9990.0, previousPrice = 10990.0, currencySymbol = "$",
        lastCheckedAt = 500, inStock = false, outOfStockKeyword = "Sin stock", priceSelector = null
    )
    private val history = listOf(
        PriceHistoryEntry(id = 1, productId = 3, price = 10990.0, checkedAt = 100),
        PriceHistoryEntry(id = 2, productId = 3, price = 9990.0, checkedAt = 500)
    )

    @Test
    fun exportarEImportarConservaLosDatos() {
        val json = BackupJson.encode(listOf(BackupEntry(product, history)), exportedAt = 42)
        val decoded = BackupJson.decode(json).single()

        assertEquals(product.copy(id = 0), decoded.product)
        assertNull(decoded.product.imageUrl)
        assertEquals(listOf(10990.0 to 100L, 9990.0 to 500L), decoded.history.map { it.price to it.checkedAt })
    }

    @Test
    fun leeRespaldosConCamposFaltantes() {
        val json = """{"products":[{"url":"https://x"},{"alias":"sin url"}]}"""
        val p = BackupJson.decode(json, now = 7).single().product
        assertEquals("https://x", p.alias)
        assertEquals("Tienda", p.storeName)
        assertEquals("$", p.currencySymbol)
        assertEquals(7, p.lastCheckedAt)
        assertNull(p.previousPrice)
    }

    @Test
    fun importarOmiteUrlsRepetidasYAsignaIdsNuevos() = runBlocking {
        val other = product.copy(url = "https://tienda/b")
        val json = BackupJson.encode(
            listOf(BackupEntry(product, history), BackupEntry(other, history), BackupEntry(other, emptyList()))
        )
        val inserted = mutableListOf<Product>()
        val insertedHistory = mutableListOf<PriceHistoryEntry>()

        val result = BackupJson.import(
            json = json,
            existingUrls = setOf("https://tienda/a"),
            insertProduct = { inserted.add(it); 99L },
            insertHistory = { insertedHistory.add(it) }
        )

        assertEquals(BackupResult(imported = 1, skipped = 2), result)
        assertEquals(listOf("https://tienda/b"), inserted.map { it.url })
        assertEquals(listOf(99L, 99L), insertedHistory.map { it.productId })
    }
}
