package com.rodrigo.misprecios.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "misprecios_settings")

/**
 * Modo de actualización de la app.
 * FAST = servicio en primer plano, intervalo configurable en minutos (mínimo 1).
 * BACKGROUND = WorkManager periódico, intervalo mínimo real de Android es 15 minutos.
 */
enum class RefreshMode { FAST, BACKGROUND }

data class AppSettings(
    val refreshMode: RefreshMode = RefreshMode.BACKGROUND,
    val fastIntervalMinutes: Int = 5,
    val backgroundIntervalMinutes: Int = 15,
    val notifyOnlyOnDrop: Boolean = true
)

/**
 * Resultado de la última revisión de precios, para poder ver desde la app si el chequeo
 * automático está corriendo y qué tiendas fallan (antes los errores se descartaban en
 * silencio y solo se veía "hace 1 d").
 */
data class CheckDiagnostics(
    /** Última revisión de cualquier tipo (automática o con el botón ↻). 0 = nunca. */
    val lastCheckAt: Long = 0,
    val lastCheckWasAuto: Boolean = false,
    val okCount: Int = 0,
    val failedCount: Int = 0,
    /** Una línea por producto que falló: "Alias: motivo". */
    val errors: String = "",
    /** Última revisión hecha por el chequeo automático (WorkManager o modo rápido). 0 = nunca. */
    val lastAutoCheckAt: Long = 0
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val REFRESH_MODE = intPreferencesKey("refresh_mode")
        val FAST_INTERVAL = intPreferencesKey("fast_interval_minutes")
        val BACKGROUND_INTERVAL = intPreferencesKey("background_interval_minutes")
        val NOTIFY_ONLY_ON_DROP = booleanPreferencesKey("notify_only_on_drop")
        val BATTERY_PROMPT_SHOWN = booleanPreferencesKey("battery_prompt_shown")
        val LAST_CHECK_AT = longPreferencesKey("last_check_at")
        val LAST_CHECK_AUTO = booleanPreferencesKey("last_check_auto")
        val LAST_CHECK_OK = intPreferencesKey("last_check_ok")
        val LAST_CHECK_FAILED = intPreferencesKey("last_check_failed")
        val LAST_CHECK_ERRORS = stringPreferencesKey("last_check_errors")
        val LAST_AUTO_CHECK_AT = longPreferencesKey("last_auto_check_at")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            refreshMode = if (prefs[Keys.REFRESH_MODE] == 1) RefreshMode.FAST else RefreshMode.BACKGROUND,
            fastIntervalMinutes = prefs[Keys.FAST_INTERVAL] ?: 5,
            backgroundIntervalMinutes = prefs[Keys.BACKGROUND_INTERVAL] ?: 15,
            notifyOnlyOnDrop = prefs[Keys.NOTIFY_ONLY_ON_DROP] ?: true
        )
    }

    suspend fun setRefreshMode(mode: RefreshMode) {
        context.dataStore.edit { it[Keys.REFRESH_MODE] = if (mode == RefreshMode.FAST) 1 else 0 }
    }

    suspend fun setFastIntervalMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.FAST_INTERVAL] = minutes.coerceIn(1, 14) }
    }

    suspend fun setBackgroundIntervalMinutes(minutes: Int) {
        context.dataStore.edit { it[Keys.BACKGROUND_INTERVAL] = minutes.coerceIn(15, 180) }
    }

    suspend fun setNotifyOnlyOnDrop(value: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_ONLY_ON_DROP] = value }
    }

    /** Si ya se mostró el aviso de batería del primer arranque (se muestra una sola vez). */
    suspend fun wasBatteryPromptShown(): Boolean =
        context.dataStore.data.map { it[Keys.BATTERY_PROMPT_SHOWN] ?: false }.first()

    suspend fun setBatteryPromptShown() {
        context.dataStore.edit { it[Keys.BATTERY_PROMPT_SHOWN] = true }
    }

    val diagnosticsFlow: Flow<CheckDiagnostics> = context.dataStore.data.map { prefs ->
        CheckDiagnostics(
            lastCheckAt = prefs[Keys.LAST_CHECK_AT] ?: 0,
            lastCheckWasAuto = prefs[Keys.LAST_CHECK_AUTO] ?: false,
            okCount = prefs[Keys.LAST_CHECK_OK] ?: 0,
            failedCount = prefs[Keys.LAST_CHECK_FAILED] ?: 0,
            errors = prefs[Keys.LAST_CHECK_ERRORS] ?: "",
            lastAutoCheckAt = prefs[Keys.LAST_AUTO_CHECK_AT] ?: 0
        )
    }

    suspend fun saveCheckResult(at: Long, auto: Boolean, ok: Int, failed: Int, errors: String) {
        context.dataStore.edit {
            it[Keys.LAST_CHECK_AT] = at
            it[Keys.LAST_CHECK_AUTO] = auto
            it[Keys.LAST_CHECK_OK] = ok
            it[Keys.LAST_CHECK_FAILED] = failed
            it[Keys.LAST_CHECK_ERRORS] = errors
            if (auto) it[Keys.LAST_AUTO_CHECK_AT] = at
        }
    }
}
