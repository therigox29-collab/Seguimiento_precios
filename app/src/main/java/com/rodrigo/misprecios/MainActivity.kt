package com.rodrigo.misprecios

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.rodrigo.misprecios.data.SettingsRepository
import com.rodrigo.misprecios.ui.AppViewModel
import com.rodrigo.misprecios.ui.navigation.AppNavHost
import com.rodrigo.misprecios.ui.theme.MisPreciosTheme
import com.rodrigo.misprecios.util.isIgnoringBatteryOptimizations
import com.rodrigo.misprecios.util.requestIgnoreBatteryOptimizations
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    private val settingsRepository by lazy { SettingsRepository(applicationContext) }

    /** Aviso del primer arranque para sacar a la app de la optimización de batería. */
    private var showBatteryPrompt by mutableStateOf(false)

    // Primero se pide el permiso de notificaciones y, cuando el usuario responde, recién
    // ahí se ofrece lo de batería, para no encimar dos diálogos.
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            maybeShowBatteryPrompt()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            maybeShowBatteryPrompt()
        }

        setContent {
            MisPreciosTheme {
                AppNavHost(viewModel = viewModel)

                if (showBatteryPrompt) {
                    AlertDialog(
                        onDismissRequest = { dismissBatteryPrompt() },
                        title = { Text("🔋 Chequeo en segundo plano") },
                        text = {
                            Text(
                                "Para que Mis Precios pueda revisar los precios y avisarte aunque " +
                                    "no la tengas abierta, conviene que Android no la restrinja " +
                                    "por ahorro de batería. En la siguiente pantalla tocá " +
                                    "\"Permitir\".\n\nSi lo salteás, lo podés activar después " +
                                    "desde Ajustes."
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                dismissBatteryPrompt()
                                requestIgnoreBatteryOptimizations(this@MainActivity)
                            }) { Text("Configurar") }
                        },
                        dismissButton = {
                            TextButton(onClick = { dismissBatteryPrompt() }) { Text("Ahora no") }
                        }
                    )
                }
            }
        }
    }

    private fun maybeShowBatteryPrompt() {
        if (isIgnoringBatteryOptimizations(this)) return
        lifecycleScope.launch {
            if (!settingsRepository.wasBatteryPromptShown()) {
                showBatteryPrompt = true
            }
        }
    }

    private fun dismissBatteryPrompt() {
        showBatteryPrompt = false
        lifecycleScope.launch { settingsRepository.setBatteryPromptShown() }
    }
}
