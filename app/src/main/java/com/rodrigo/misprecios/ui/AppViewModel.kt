package com.rodrigo.misprecios.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rodrigo.misprecios.data.AppSettings
import com.rodrigo.misprecios.data.BackupResult
import com.rodrigo.misprecios.data.PriceHistoryEntry
import com.rodrigo.misprecios.data.Product
import com.rodrigo.misprecios.data.ProductRepository
import com.rodrigo.misprecios.data.RefreshMode
import com.rodrigo.misprecios.data.SettingsRepository
import com.rodrigo.misprecios.network.LoadedPage
import com.rodrigo.misprecios.network.ScrapedProduct
import com.rodrigo.misprecios.service.PriceCheckForegroundService
import com.rodrigo.misprecios.work.PriceCheckWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProductRepository(application)
    private val settingsRepository = SettingsRepository(application)

    val products: StateFlow<List<Product>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _previewState = MutableStateFlow<PreviewState>(PreviewState.Idle)
    val previewState: StateFlow<PreviewState> = _previewState

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    fun observeHistory(productId: Long) = repository.observeHistory(productId)
    fun observeProduct(productId: Long) = repository.observeById(productId)

    fun previewUrl(url: String, priceSelector: String = "") {
        _previewState.value = PreviewState.Loading
        viewModelScope.launch {
            _previewState.value = try {
                PreviewState.Success(repository.preview(url, priceSelector.ifBlank { null }))
            } catch (e: Exception) {
                PreviewState.Error(e.message ?: "No pudimos leer esa página")
            }
        }
    }

    /** Igual que [previewUrl], pero con la página que el usuario tiene abierta en el navegador de la app. */
    fun previewPage(page: LoadedPage, priceSelector: String = "") {
        _previewState.value = PreviewState.Loading
        viewModelScope.launch {
            _previewState.value = try {
                PreviewState.Success(repository.previewFromPage(page, priceSelector.ifBlank { null }))
            } catch (e: Exception) {
                PreviewState.Error(e.message ?: "No pudimos leer esa página")
            }
        }
    }

    fun resetPreview() {
        _previewState.value = PreviewState.Idle
    }

    fun saveProduct(
        url: String,
        alias: String,
        scraped: ScrapedProduct,
        outOfStockKeyword: String = "",
        priceSelector: String = "",
        watchText: String = ""
    ) {
        viewModelScope.launch {
            repository.addProduct(url, alias, scraped, outOfStockKeyword, priceSelector, watchText)
            _previewState.value = PreviewState.Idle
        }
    }

    /** Actualiza los datos editables de un producto ya guardado (ver pantalla "Editar producto"). */
    fun updateProductFields(
        productId: Long,
        url: String,
        alias: String,
        outOfStockKeyword: String,
        priceSelector: String,
        watchText: String = ""
    ) {
        viewModelScope.launch {
            repository.updateProductFields(productId, url, alias, outOfStockKeyword, priceSelector, watchText)
        }
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch { repository.deleteProduct(product) }
    }

    /** Genera el contenido del archivo de respaldo (JSON) y lo entrega por callback. */
    fun exportBackup(onReady: (String) -> Unit) {
        viewModelScope.launch { onReady(repository.exportBackupJson()) }
    }

    /** Importa productos desde el contenido de un archivo de respaldo (JSON). */
    fun importBackup(json: String, onResult: (BackupResult) -> Unit) {
        viewModelScope.launch {
            val result = runCatching { repository.importBackupJson(json) }
                .getOrElse { BackupResult(imported = 0, skipped = 0) }
            onResult(result)
        }
    }

    /**
     * Fuerza un chequeo inmediato de todos los productos, sin esperar al temporizador
     * del modo rápido o del modo ahorro. Sirve para probar si el scraper detecta un
     * cambio de precio sin tener que esperar minutos.
     */
    fun refreshNow() {
        if (_isRefreshing.value) return
        viewModelScope.launch {
            _isRefreshing.value = true
            runCatching { repository.checkAllPrices() }
            _isRefreshing.value = false
        }
    }

    fun setRefreshMode(mode: RefreshMode) {
        viewModelScope.launch {
            settingsRepository.setRefreshMode(mode)
            applyRefreshMode(mode, settings.value.fastIntervalMinutes, settings.value.backgroundIntervalMinutes)
        }
    }

    fun setFastInterval(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.setFastIntervalMinutes(minutes)
            if (settings.value.refreshMode == RefreshMode.FAST) {
                PriceCheckForegroundService.start(getApplication(), minutes)
            }
        }
    }

    fun setBackgroundInterval(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.setBackgroundIntervalMinutes(minutes)
            if (settings.value.refreshMode == RefreshMode.BACKGROUND) {
                PriceCheckWorker.schedule(getApplication(), minutes)
            }
        }
    }

    fun setNotifyOnlyOnDrop(value: Boolean) {
        viewModelScope.launch { settingsRepository.setNotifyOnlyOnDrop(value) }
    }

    private fun applyRefreshMode(mode: RefreshMode, fastMinutes: Int, backgroundMinutes: Int) {
        val app = getApplication<Application>()
        when (mode) {
            RefreshMode.FAST -> {
                PriceCheckWorker.cancel(app)
                PriceCheckForegroundService.start(app, fastMinutes)
            }
            RefreshMode.BACKGROUND -> {
                PriceCheckForegroundService.stop(app)
                PriceCheckWorker.schedule(app, backgroundMinutes)
            }
        }
    }

    sealed class PreviewState {
        object Idle : PreviewState()
        object Loading : PreviewState()
        data class Success(val scraped: ScrapedProduct) : PreviewState()
        data class Error(val message: String) : PreviewState()
    }
}
