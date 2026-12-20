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
    val ready = ScreenState(
        access = Access(true, true, true),
        connection = Connection(point.ssid, point.bssid, point.frequency, point.rssi),
        registration = Registration.NONE
    )
    val state = when (example) {
        "access" -> ready.copy(access = Access(false, true, true), connection = null)
        "scan" -> ready.copy(groups = grouped(listOf(point, six, low)),
            selected = listOf(point, six), security = Security.WPA3)
        "profile" -> ready.copy(registration = Registration.REGISTERED,
            profile = Profile(point.ssid, setOf(point.bssid, six.bssid), Security.WPA3, 1793491200000L, false))
        else -> error("Unknown example")
    }
    val activity = startActivitySync(Intent(targetContext, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
    lateinit var view: ComposeView
    runOnMainSync {
        view = ComposeView(activity)
        val model = BandViewModel(activity.application)
        view.setContent { MyBandLockScreen(state, model, false, {}, {}, {}, {}) }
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
