package app.mybandlock

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val model by viewModels<BandViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Main Status & Networks screens stay capture-friendly for screen sharing/demos;
        // password dialogs (ConfigureDialog / RetypePasswordDialog) enforce FLAG_SECURE individually.
        window.decorView.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        enableEdgeToEdge()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            var denied by remember { mutableStateOf(false) }

            val locationLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val fine = Manifest.permission.ACCESS_FINE_LOCATION
                denied = results[fine] != true && !shouldShowRequestPermissionRationale(fine)
                model.resume()
            }

            val notificationLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { _ ->
                model.resume()
            }

            val backgroundLocationLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                val bg = Manifest.permission.ACCESS_BACKGROUND_LOCATION
                if (!granted && !shouldShowRequestPermissionRationale(bg)) {
                    settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                }
                model.resume()
            }

            MyBandLockScreen(
                state = state,
                model = model,
                denied = denied,
                requestLocation = {
                    locationLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                            Manifest.permission.ACCESS_FINE_LOCATION
                        )
                    )
                },
                requestBackgroundLocation = {
                    backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                },
                requestNotifications = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                appSettings = { settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) },
                locationSettings = { settings(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
                wifiSettings = { settings(Settings.ACTION_WIFI_SETTINGS) },
                batterySettings = { openBatterySettings() }
            )
        }
    }

    private fun openBatterySettings() {
        // App Details -> Battery -> Unrestricted works consistently across Android 11+ OEMs
        // without requiring users to search through a long system app list.
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = "package:$packageName".toUri()
        }
        try {
            startActivity(appDetails)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                model.notice("Buka Info Aplikasi MyBandLock di Setelan untuk mengatur baterai.")
            }
        }
    }

    private fun settings(action: String) {
        val intent = Intent(action)
        if (action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
            intent.data = "package:$packageName".toUri()
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            model.notice("Buka Setelan Android secara manual.")
        }
    }

    override fun onResume() {
        super.onResume()
        model.resume()
    }

    override fun onStop() {
        model.pause()
        super.onStop()
    }
}
