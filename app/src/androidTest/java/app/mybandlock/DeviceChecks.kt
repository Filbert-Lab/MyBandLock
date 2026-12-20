package app.mybandlock

import android.app.Activity
import android.app.Instrumentation
import android.app.job.JobScheduler
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import java.io.File
import java.util.UUID

/** Manual checks for a fresh emulator only. No test runner dependencies in the app. */
class DeviceChecks : Instrumentation() {
    private var preview: String? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        if (arguments?.getString("disposable") != "yes" || !Build.MODEL.startsWith("sdk_gphone")) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("reason", "Use a disposable SDK emulator") })
            return
        }
        preview = arguments.getString("preview")
        start()
    }

    override fun onStart() {
        preview?.let {
            renderExample(it)
            return
        }
        var step = "initial state"
        val output = Bundle()
        val passed = runCatching {
            val store = ProfileStore(targetContext)
            val wifi = WifiBandController(targetContext)
            try {
                LockService.stop(targetContext)
                WatchdogJobService.cancel(targetContext)
                wifi.removeAll()
                store.clear()
            } catch (_: Exception) {
                // Clean slate before running assertions.
            }

            check(store.load().profiles.isEmpty() && wifi.registration(StoredConfig()) == Registration.NONE)
            val password = UUID.randomUUID().toString()
            val password2 = UUID.randomUUID().toString()
            val profile = NetworkProfile(
                ssid = "Test-${UUID.randomUUID().toString().take(12)}",
                allowedBssids = setOf("02:00:00:00:10:01", "02:00:00:00:10:02"),
                targetBand = TargetBand.FIVE_ONLY,
                fallbackMode = FallbackMode.SAFE_FALLBACK,
                security = Security.WPA2,
                created = System.currentTimeMillis(),
                remembered = true
            )
            val profile2 = NetworkProfile(
                ssid = "Mesh-${UUID.randomUUID().toString().take(12)}",
                allowedBssids = emptySet(),
                targetBand = TargetBand.FAST_FIRST,
                fallbackMode = FallbackMode.STRICT,
                security = Security.WPA2,
                created = System.currentTimeMillis(),
                remembered = true
            )
            try {
                step = "opt out"
                val staticProfile = profile.copy(remembered = false)
                store.saveProfile(staticProfile, password)
                val file = File(targetContext.noBackupFilesDir, "profile")
                check("secrets" !in file.readText())
                check(store.passwordFor(staticProfile) == null)
                store.clear()

                step = "Keystore multi-network and restart"
                store.saveProfile(profile, password)
                store.saveProfile(profile2, password2)
                val raw = file.readText()
                check(profile.ssid !in raw && password !in raw && profile2.ssid !in raw && password2 !in raw)
                val reopened = ProfileStore(targetContext)
                check(reopened.load().profiles.size == 2)
                check(reopened.passwordFor(profile) == password)
                check(reopened.passwordFor(profile2) == password2)
                check(runCatching { reopened.passwordFor(profile.copy(ssid = "Other")) }.isFailure)

                step = "remove single profile preserves other"
                reopened.removeProfile(profile2.ssid)
                check(reopened.load().profiles == listOf(profile))
                check(reopened.passwordFor(profile) == password)

                step = "register and reconcile"
                check(wifi.access().ready)
                check(wifi.setPinnedSuggestion(profile.ssid, profile.security, password, "02:00:00:00:10:01") == null)
                check(wifi.registration(reopened.load()) == Registration.REGISTERED)

                step = "forceRepin zero-race re-register"
                check(wifi.forceRepin(profile.ssid, profile.security, password, "02:00:00:00:10:02") == null)
                val afterRepin = wifi.registeredForSsid(profile.ssid)
                check(afterRepin.size == 1 && afterRepin.first().bssid.toString().equals("02:00:00:00:10:02", ignoreCase = true))

                step = "background LockService and WatchdogJobService lifecycle"
                check(LockEngine.syncService(targetContext, reopened.load()))
                val deadline = SystemClock.elapsedRealtime() + 5_000L
                while (!LockEngine.runtime.value.serviceRunning && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(100L)
                }
                check(LockEngine.runtime.value.serviceRunning)
                val scheduler = targetContext.getSystemService(JobScheduler::class.java)
                check(scheduler?.getPendingJob(4201) != null)

                step = "pause lock and stop service"
                check(LockEngine.setLockEnabled(targetContext, false))
                val stopDeadline = SystemClock.elapsedRealtime() + 5_000L
                while (LockEngine.runtime.value.serviceRunning && SystemClock.elapsedRealtime() < stopDeadline) {
                    SystemClock.sleep(100L)
                }
                check(!LockEngine.runtime.value.serviceRunning)
                check(scheduler?.getPendingJob(4201) == null)

                step = "unlock and erase"
                check(wifi.removeAll() == null)
                check(wifi.registeredForSsid(profile.ssid).isEmpty())
                store.clear()
                check(!file.exists() && reopened.load().profiles.isEmpty())
            } finally {
                try {
                    LockService.stop(targetContext)
                    WatchdogJobService.cancel(targetContext)
                    wifi.removeAll()
                } finally {
                    store.clear()
                }
            }
        }.onFailure {
            output.putString("failedAt", step)
            output.putString("error", "${it.javaClass.simpleName}: ${it.message}")
        }.isSuccess
        output.putString("checks", if (passed) "PASS" else "FAIL")
        finish(if (passed) Activity.RESULT_OK else Activity.RESULT_CANCELED, output)
    }
}
