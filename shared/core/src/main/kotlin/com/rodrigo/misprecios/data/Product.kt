package com.rodrigo.misprecios.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Modelo de producto común a Android y escritorio.
 *
 * Las anotaciones de Room solo las usa la app Android (para su base de datos); en escritorio
 * se compilan con `room-common` como dependencia de solo compilación y no tienen ningún efecto.
 *
 * Importante: no cambiar el orden ni los nombres de los campos sin agregar una migración de
 * Room en AppDatabase, porque Room compara el esquema con la base ya instalada en el celular.
 */
@Entity(tableName = "products")
data class Product(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val url: String,
    val alias: String,
    val name: String,
    val imageUrl: String?,
    val storeName: String,
    val currentPrice: Double,
    val previousPrice: Double?,
    val currencySymbol: String,
    val lastCheckedAt: Long,
    /** Columna heredada de la base de Android (sin uso: el ajuste real está en Ajustes). */
    val notifyOnlyOnDrop: Boolean = false,
    val inStock: Boolean = true,
    val outOfStockKeyword: String? = null,
    /** Selector CSS opcional para tiendas donde la detección automática toma mal el precio. */
    val priceSelector: String? = null,
    /**
     * Precio "sospechoso" visto en la última revisión (cambio demasiado brusco). Solo se acepta
     * si la revisión siguiente lo confirma; así se evitan alertas falsas por lecturas erróneas.
     */
    val suspectPrice: Double? = null,
    /**
     * Texto a vigilar en la página (ej: "cupón"). Si aparece, se avisa al usuario. Sirve para
     * cosas que no son el precio, como un cupón de descuento que aparece de vez en cuando.
     */
    val watchText: String? = null,
    /** Si [watchText] estaba en la página en la última revisión. */
    val watchTextFound: Boolean = false,
    /** Fragmento de la página donde se encontró [watchText] la última vez (para mostrarlo). */
    val watchTextSnippet: String? = null
)

@Entity(tableName = "price_history")
data class PriceHistoryEntry(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val productId: Long,
    val price: Double,
    val checkedAt: Long
)
