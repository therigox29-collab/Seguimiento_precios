package com.rodrigo.misprecios.data

import com.rodrigo.misprecios.network.ScrapedProduct
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PriceChangeDetectorTest {

    private val now = 1_000L

    private fun product(price: Double = 100.0, inStock: Boolean = true, suspect: Double? = null) = Product(
        id = 7, url = "https://tienda/x", alias = "Mi producto", name = "Producto", imageUrl = "img",
        storeName = "Tienda", currentPrice = price, previousPrice = null, currencySymbol = "$",
        lastCheckedAt = 0, inStock = inStock, suspectPrice = suspect
    )

    private fun scraped(price: Double, inStock: Boolean = true) = ScrapedProduct(
        name = "Producto nuevo", price = price, currencySymbol = "$", imageUrl = null,
        storeName = "Tienda", inStock = inStock
    )

    @Test
    fun sinCambiosSoloActualizaLaFecha() {
        val out = PriceChangeDetector.evaluate(product(suspect = 5.0), scraped(100.0), notifyOnlyOnDrop = false, now = now)
        assertEquals(now, out.updated.lastCheckedAt)
        assertNull(out.updated.suspectPrice)
        assertEquals("Producto", out.updated.name)
        assertNull(out.historyEntry)
        assertNull(out.alert)
    }

    @Test
    fun bajaDePrecioGuardaHistorialYAvisa() {
        val out = PriceChangeDetector.evaluate(product(), scraped(80.0), notifyOnlyOnDrop = true, now = now)
        assertEquals(80.0, out.updated.currentPrice)
        assertEquals(100.0, out.updated.previousPrice)
        assertEquals("img", out.updated.imageUrl) // se conserva si la tienda no trae imagen
        assertEquals(PriceHistoryEntry(productId = 7, price = 80.0, checkedAt = now), out.historyEntry)
        assertEquals(PriceAlert.PriceChanged(100.0, 80.0), out.alert)
        assertTrue(out.priceChanged)
    }

    @Test
    fun subidaNoAvisaSiSoloSeQuierenBajas() {
        val out = PriceChangeDetector.evaluate(product(), scraped(120.0), notifyOnlyOnDrop = true, now = now)
        assertTrue(out.priceChanged)
        assertNull(out.alert)
        val outAll = PriceChangeDetector.evaluate(product(), scraped(120.0), notifyOnlyOnDrop = false, now = now)
        assertEquals(PriceAlert.PriceChanged(100.0, 120.0), outAll.alert)
    }

    @Test
    fun saltoBruscoQuedaPendienteHastaConfirmarse() {
        val first = PriceChangeDetector.evaluate(product(), scraped(10.0), notifyOnlyOnDrop = false, now = now)
        assertEquals(10.0, first.updated.suspectPrice)
        assertEquals(100.0, first.updated.currentPrice)
        assertFalse(first.priceChanged)
        assertNull(first.alert)

        val second = PriceChangeDetector.evaluate(first.updated, scraped(10.0), notifyOnlyOnDrop = false, now = now + 1)
        assertEquals(10.0, second.updated.currentPrice)
        assertNull(second.updated.suspectPrice)
        assertTrue(second.priceChanged)
        assertEquals(PriceAlert.PriceChanged(100.0, 10.0), second.alert)
    }

    @Test
    fun vueltaDeStockAvisaAunqueSuba() {
        val out = PriceChangeDetector.evaluate(product(inStock = false), scraped(120.0, inStock = true), notifyOnlyOnDrop = true, now = now)
        assertTrue(out.updated.inStock)
        assertTrue(out.priceChanged)
        assertEquals(PriceAlert.BackInStock(120.0), out.alert)
    }

    @Test
    fun agotadoSinCambioDePrecioActualizaSinHistorialNiAviso() {
        val out = PriceChangeDetector.evaluate(product(), scraped(100.0, inStock = false), notifyOnlyOnDrop = false, now = now)
        assertFalse(out.updated.inStock)
        assertEquals("Producto nuevo", out.updated.name)
        assertNull(out.historyEntry)
        assertNull(out.alert)
    }

    // ---------------------------------------------------------------------------------
    // Texto vigilado (cupones)
    // ---------------------------------------------------------------------------------

    private fun watched(found: Boolean = false) = product().copy(watchText = "cupón", watchTextFound = found)

    @Test
    fun avisaCuandoApareceElCupon() {
        val out = PriceChangeDetector.evaluate(
            watched(), scraped(100.0).copy(watchTextSnippet = "Cupón 10% OFF"), notifyOnlyOnDrop = false, now = now
        )
        assertEquals(PriceAlert.WatchTextAppeared("cupón", "Cupón 10% OFF"), out.watchAlert)
        assertTrue(out.updated.watchTextFound)
        assertEquals("Cupón 10% OFF", out.updated.watchTextSnippet)
        assertNull(out.alert)
    }

    @Test
    fun noRepiteElAvisoMientrasElCuponSigue() {
        val out = PriceChangeDetector.evaluate(
            watched(found = true), scraped(100.0).copy(watchTextSnippet = "Cupón"), notifyOnlyOnDrop = false, now = now
        )
        assertNull(out.watchAlert)
        assertTrue(out.updated.watchTextFound)
    }

    @Test
    fun cuandoDesapareceSeVuelveAAvisarLaProximaVez() {
        val gone = PriceChangeDetector.evaluate(watched(found = true), scraped(100.0), notifyOnlyOnDrop = false, now = now)
        assertNull(gone.watchAlert)
        assertFalse(gone.updated.watchTextFound)
        assertNull(gone.updated.watchTextSnippet)
        val back = PriceChangeDetector.evaluate(
            gone.updated, scraped(100.0).copy(watchTextSnippet = "Cupón"), notifyOnlyOnDrop = false, now = now
        )
        assertEquals(PriceAlert.WatchTextAppeared("cupón", "Cupón"), back.watchAlert)
    }

    @Test
    fun cuponYBajaDePrecioEnLaMismaRevisionAvisanAmbos() {
        val out = PriceChangeDetector.evaluate(
            watched(), scraped(80.0).copy(watchTextSnippet = "Cupón"), notifyOnlyOnDrop = true, now = now
        )
        assertEquals(PriceAlert.PriceChanged(100.0, 80.0), out.alert)
        assertEquals(PriceAlert.WatchTextAppeared("cupón", "Cupón"), out.watchAlert)
    }

    @Test
    fun precioSospechosoIgualActualizaElCupon() {
        val out = PriceChangeDetector.evaluate(
            watched(), scraped(10.0).copy(watchTextSnippet = "Cupón"), notifyOnlyOnDrop = false, now = now
        )
        assertEquals(10.0, out.updated.suspectPrice)
        assertTrue(out.updated.watchTextFound)
        assertTrue(out.watchAlert != null)
    }
}
