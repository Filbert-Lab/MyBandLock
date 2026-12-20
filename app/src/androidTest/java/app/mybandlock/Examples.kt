package app.mybandlock

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.ui.platform.ComposeView
import java.io.File

/** Render a new, test-only Compose tree with fictional input. Never read the device screen. */
internal fun Instrumentation.renderExample(example: String) {
    if (example == "icon_preview") {
        renderIconPreview()
        return
    }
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

private fun Instrumentation.renderIconPreview() {
    val bmp = Bitmap.createBitmap(1024, 620, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    // Split canvas: light top half, OLED dark bottom half
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    bgPaint.color = Color.parseColor("#F5F5F7")
    c.drawRect(0f, 0f, 1024f, 310f, bgPaint)
    bgPaint.color = Color.parseColor("#0A0A0D")
    c.drawRect(0f, 310f, 1024f, 620f, bgPaint)

    val adaptive = targetContext.resources.getDrawable(R.mipmap.ic_launcher, targetContext.theme)
    val inApp = targetContext.resources.getDrawable(R.drawable.ic_launcher, targetContext.theme)
    val mono = targetContext.resources.getDrawable(R.drawable.ic_launcher_monochrome, targetContext.theme)

    fun drawMasked(cx: Float, cy: Float, size: Float, shape: String, drawable: android.graphics.drawable.Drawable) {
        val half = size / 2f
        val rect = RectF(cx - half, cy - half, cx + half, cy + half)
        c.save()
        val path = Path()
        when (shape) {
            "circle" -> path.addOval(rect, Path.Direction.CW)
            "squircle" -> path.addRoundRect(rect, size * 0.28f, size * 0.28f, Path.Direction.CW)
            else -> path.addRoundRect(rect, size * 0.18f, size * 0.18f, Path.Direction.CW)
        }
        c.clipPath(path)
        // AdaptiveIconDrawable already maps the 72dp safe region to its bounds; only raw monochrome needs 1.5x scaling.
        val full = if (drawable === mono) size * 1.5f else size
        val fh = full / 2f
        drawable.setBounds((cx - fh).toInt(), (cy - fh).toInt(), (cx + fh).toInt(), (cy + fh).toInt())
        drawable.draw(c)
        c.restore()
    }

    // Row 1 (Light): Circle, Squircle, Rounded Square, In-App 48dp mark
    drawMasked(160f, 155f, 190f, "circle", adaptive)
    drawMasked(400f, 155f, 190f, "squircle", adaptive)
    drawMasked(640f, 155f, 190f, "roundrect", adaptive)
    drawMasked(880f, 155f, 190f, "squircle", inApp)

    // Row 2 (Dark): Circle, Squircle, Material You Tinted Monochrome (Light tint & Dark tint)
    drawMasked(160f, 465f, 190f, "circle", adaptive)
    drawMasked(400f, 465f, 190f, "squircle", adaptive)
    // Material You themed icon preview
    val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1D2E46") }
    c.drawCircle(640f, 465f, 95f, circlePaint)
    mono.mutate().setTint(Color.parseColor("#B6D8FF"))
    drawMasked(640f, 465f, 190f, "circle", mono)

    val circlePaint2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DCEBFF") }
    c.drawCircle(880f, 465f, 95f, circlePaint2)
    mono.mutate().setTint(Color.parseColor("#004A99"))
    drawMasked(880f, 465f, 190f, "circle", mono)

    File(targetContext.cacheDir, "icon_preview.png").outputStream().use {
        check(bmp.compress(Bitmap.CompressFormat.PNG, 100, it))
    }
    bmp.recycle()
    finish(Activity.RESULT_OK, Bundle().apply { putString("example", "icon_preview") })
}
