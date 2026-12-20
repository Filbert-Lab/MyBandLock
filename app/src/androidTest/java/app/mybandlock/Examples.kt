package app.mybandlock

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.ui.platform.ComposeView
import java.io.File

/** Render a new, test-only Compose tree with fictional input. Never read the device screen. */
internal fun Instrumentation.renderExample(example: String) {
    val point = AccessPoint("Studio", "02:00:00:00:05:01", 5180, -48, setOf(Security.WPA3, Security.WPA2))
    val six = point.copy(bssid = "02:00:00:00:06:02", frequency = 6115, rssi = -55, modes = setOf(Security.WPA3))
    val low = point.copy(bssid = "02:00:00:00:02:03", frequency = 2437, rssi = -61, modes = setOf(Security.WPA2))
    val office = AccessPoint("Office-Mesh", "02:00:00:00:05:11", 5240, -64, setOf(Security.WPA2))
    val officeLow = office.copy(bssid = "02:00:00:00:02:12", frequency = 2412, rssi = -58)
    val ready = ScreenState(
        access = Access(true, true, true, true, true, true),
        connection = Connection(point.ssid, point.bssid, point.frequency, point.rssi, 866, true, true),
        registration = Registration.NONE
    )
    val sampleProfile = NetworkProfile(
        ssid = point.ssid,
        allowedBssids = setOf(point.bssid, six.bssid),
        targetBand = TargetBand.FAST_FIRST,
        fallbackMode = FallbackMode.STRICT,
        security = Security.WPA3,
        created = 1793491200000L,
        remembered = true
    )
    val sixConn = Connection(point.ssid, six.bssid, six.frequency, -52, 1200, true, true)
    val (state, initialTab) = when (example) {
        "access" -> ready.copy(
            access = Access(false, true, true, false, false, false),
            connection = null
        ) to AppTab.STATUS
        "scan" -> ready.copy(
            groups = grouped(listOf(point, six, low, office, officeLow)),
            hiddenApCount = 2,
            selected = listOf(point, six)
        ) to AppTab.NETWORKS
        "profile" -> ready.copy(
            registration = Registration.REGISTERED,
            config = StoredConfig(lockEnabled = true, profiles = listOf(sampleProfile)),
            runtime = LockRuntimeState(
                serviceRunning = true,
                states = mapOf(point.ssid to NetworkLockState(pinnedBssid = point.bssid, totalRepins = 2, hasConnectedOnce = true))
            )
        ) to AppTab.STATUS
        "profile_light" -> ready.copy(
            connection = sixConn,
            groups = grouped(listOf(point, six, low)),
            registration = Registration.REGISTERED,
            config = StoredConfig(
                lockEnabled = true,
                profiles = listOf(sampleProfile.copy(fallbackMode = FallbackMode.SAFE_FALLBACK))
            ),
            runtime = LockRuntimeState(
                serviceRunning = true,
                states = mapOf(point.ssid to NetworkLockState(pinnedBssid = six.bssid, totalRepins = 1, hasConnectedOnce = true))
            )
        ) to AppTab.STATUS
        else -> error("Unknown example")
    }
    val activity = startActivitySync(
        Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    ) as MainActivity
    lateinit var view: ComposeView
    runOnMainSync {
        view = ComposeView(activity)
        val model = BandViewModel(activity.application)
        view.setContent {
            MyBandLockScreen(
                state = state,
                model = model,
                denied = false,
                requestLocation = {},
                requestBackgroundLocation = {},
                requestNotifications = {},
                appSettings = {},
                locationSettings = {},
                wifiSettings = {},
                batterySettings = {},
                initialTab = initialTab
            )
        }
        activity.setContentView(view)
    }
    waitForIdleSync()
    SystemClock.sleep(1000)
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    runOnMainSync {
        view.draw(Canvas(bitmap))
        activity.finish()
    }
    File(targetContext.cacheDir, "$example.png").outputStream().use {
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
    }
    bitmap.recycle()
    finish(Activity.RESULT_OK, Bundle().apply { putString("example", example) })
}
