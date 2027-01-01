package com.rodrigo.misprecios

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.rodrigo.misprecios.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Actualizar la app no puede cerrarla ni perder los productos guardados: la versión nueva tiene
 * que poder leer las bases de datos que dejaron las versiones ya instaladas, incluidas las de
 * prueba. Si se agrega una versión de la base, hay que agregar acá su caso.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppUpdateTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun resetDatabase() {
        // AppDatabase es un singleton y cada test necesita el suyo.
        val field = AppDatabase::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }
        (field.get(null) as? AppDatabase)?.close()
        field.set(null, null)
        context.deleteDatabase("misprecios.db")
    }

    @Test
    fun conservaLosProductosDeLaBaseVersion4() {
        createInstalledDatabase(version = 4)
        assertProductIsReadable()
    }

    @Test
    fun conservaLosProductosDeLaBaseVersion5() {
        createInstalledDatabase(version = 5)
        assertProductIsReadable()
    }

    @Test
    fun laPantallaPrincipalAbreSinDatos() {
        ActivityScenario.launch(MainActivity::class.java).use {
            assertEquals(Lifecycle.State.RESUMED, it.state)
        }
    }

    private fun assertProductIsReadable() = runBlocking {
        val dao = AppDatabase.getInstance(context).productDao()
        val products = dao.getAll()
        assertEquals(listOf("https://tienda.cl/antena"), products.map { it.url })
        assertEquals(listOf(90.0), dao.getHistoryOnce(products.single().id).map { it.price })
    }

    /** Crea el archivo tal como lo deja en el celular una versión anterior de la app. */
    private fun createInstalledDatabase(version: Int) {
        val file = context.getDatabasePath("misprecios.db")
        file.parentFile!!.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE products (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "url TEXT NOT NULL, alias TEXT NOT NULL, name TEXT NOT NULL, imageUrl TEXT, " +
                    "storeName TEXT NOT NULL, currentPrice REAL NOT NULL, previousPrice REAL, " +
                    "currencySymbol TEXT NOT NULL, lastCheckedAt INTEGER NOT NULL, " +
                    "notifyOnlyOnDrop INTEGER NOT NULL, inStock INTEGER NOT NULL DEFAULT 1, " +
                    "outOfStockKeyword TEXT, priceSelector TEXT, suspectPrice REAL)"
            )
            db.execSQL(
                "CREATE TABLE price_history (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "productId INTEGER NOT NULL, price REAL NOT NULL, checkedAt INTEGER NOT NULL)"
            )
            if (version >= 5) {
                db.execSQL("ALTER TABLE products ADD COLUMN watchText TEXT")
                db.execSQL("ALTER TABLE products ADD COLUMN watchTextFound INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE products ADD COLUMN watchTextSnippet TEXT")
            }
            db.execSQL(
                "INSERT INTO products (id, url, alias, name, storeName, currentPrice, " +
                    "currencySymbol, lastCheckedAt, notifyOnlyOnDrop) " +
                    "VALUES (7, 'https://tienda.cl/antena', 'Antena', 'Antena', 'Tienda', 90.0, 'CLP', 1, 0)"
            )
            db.execSQL("INSERT INTO price_history (productId, price, checkedAt) VALUES (7, 90.0, 1)")
            db.version = version
        }
    }
}
