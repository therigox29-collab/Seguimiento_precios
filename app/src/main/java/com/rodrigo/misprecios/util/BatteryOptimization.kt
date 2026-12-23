package com.rodrigo.misprecios.util

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/** true si Android ya no restringe a Mis Precios por ahorro de batería. */
fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    return powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
}

/**
 * Abre el diálogo del sistema que pregunta si Mis Precios puede correr en segundo plano sin
 * restricciones de batería. Si el fabricante no lo soporta, cae a la lista general de apps
 * con optimización de batería.
 */
@SuppressLint("BatteryLife")
fun requestIgnoreBatteryOptimizations(context: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
    }
    runCatching { context.startActivity(direct) }.onFailure {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
    }
}

/** true en celulares Xiaomi / Redmi / POCO, que además piden permiso de "Inicio automático". */
fun isXiaomiFamily(): Boolean {
    val maker = android.os.Build.MANUFACTURER.lowercase()
    return maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco")
}

/**
 * Abre la pantalla de "Inicio automático" de Xiaomi (MIUI / HyperOS). Sin ese permiso el
 * sistema puede no dejar correr el chequeo en segundo plano aunque la batería esté sin
 * restricciones. Si no se puede abrir, cae a la información de la app.
 */
fun openAutostartSettings(context: Context) {
    val autostart = Intent().setClassName(
        "com.miui.securitycenter",
        "com.miui.permcenter.autostart.AutoStartManagementActivity"
    )
    val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
    }
    runCatching { context.startActivity(autostart) }.onFailure {
        runCatching { context.startActivity(appDetails) }
    }
}
