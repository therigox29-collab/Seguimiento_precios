package com.rodrigo.misprecios

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.rodrigo.misprecios.ui.AppViewModel
import com.rodrigo.misprecios.ui.navigation.AppNavHost
import com.rodrigo.misprecios.ui.theme.MisPreciosTheme

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* no-op */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Desde Android 15 la app siempre dibuja detrás de las barras del sistema; esto hace que
        // se vea igual en versiones anteriores y que los íconos de la barra se lean bien.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            MisPreciosTheme {
                AppNavHost(viewModel = viewModel)
                BatteryOptimizationPrompt()
            }
        }
    }
}

/**
 * Al abrir la app, si todavía no se le dio permiso para ignorar las restricciones de batería,
 * muestra un cartel explicando por qué hace falta. Si el usuario elige "Ahora no", no vuelve
 * a insistir en esa misma apertura de la app, pero sí la próxima vez. Una vez concedido, no
 * se muestra más.
 */
@Composable
private fun BatteryOptimizationPrompt() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showDialog by remember { mutableStateOf(!isIgnoringBatteryOptimizations(context)) }
    var dismissedThisSession by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                showDialog = !isIgnoringBatteryOptimizations(context) && !dismissedThisSession
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = {
                showDialog = false
                dismissedThisSession = true
            },
            title = { Text("Permitir que corra en segundo plano") },
            text = {
                Text(
                    "Para que Mis Precios pueda seguir revisando precios aunque no tengas la " +
                        "app abierta, Android necesita permiso para ignorar las restricciones " +
                        "de batería. Sin esto, el sistema puede frenar las revisiones después " +
                        "de un tiempo sin avisarte.\n\n" +
                        "En algunos celulares (Xiaomi, OnePlus, Samsung y otros) este permiso " +
                        "no alcanza por sí solo: puede hacer falta además activar \"Inicio " +
                        "automático\" o quitar restricciones extra de batería desde los ajustes " +
                        "propios del fabricante."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDialog = false
                    requestIgnoreBatteryOptimizations(context)
                }) {
                    Text("Permitir")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDialog = false
                    dismissedThisSession = true
                }) {
                    Text("Ahora no")
                }
            }
        )
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    return powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: true
}

@SuppressLint("BatteryLife")
private fun requestIgnoreBatteryOptimizations(context: Context) {
    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
        data = Uri.parse("package:${context.packageName}")
    }
    runCatching { context.startActivity(intent) }
}
