package app.mybandlock

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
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
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.decorView.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        enableEdgeToEdge()
        setContent {
            val state by model.state.collectAsStateWithLifecycle()
            var denied by remember { mutableStateOf(false) }
            val launcher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestMultiplePermissions()
            ) { results ->
                val fine = Manifest.permission.ACCESS_FINE_LOCATION
                denied = results[fine] != true && !shouldShowRequestPermissionRationale(fine)
                model.resume()
            }
            MyBandLockScreen(
                state, model, denied,
                requestPermission = {
                    launcher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION))
                },
                appSettings = { settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) },
                locationSettings = { settings(Settings.ACTION_LOCATION_SOURCE_SETTINGS) },
                wifiSettings = { settings(Settings.ACTION_WIFI_SETTINGS) }
            )
        }
    }

    private fun settings(action: String) {
        val intent = Intent(action)
        if (action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
            intent.data = "package:$packageName".toUri()
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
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
