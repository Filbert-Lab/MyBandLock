package app.mybandlock

import android.app.Activity
import android.app.Instrumentation
import android.os.Build
import android.os.Bundle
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
            check(store.load() == null && wifi.registration(null) == Registration.NONE)
            val password = UUID.randomUUID().toString()
            val profile = Profile(
                "Test-${UUID.randomUUID().toString().take(12)}",
                setOf("02:00:00:00:10:01", "02:00:00:00:10:02"),
                Security.WPA2, System.currentTimeMillis(), true
            )
            try {
                step = "opt out"
                store.save(profile.copy(remembered = false), password)
                val file = File(targetContext.noBackupFilesDir, "profile")
                check("secret" !in file.readText())
                check(runCatching { store.passwordFor(profile) }.isFailure)
                store.clear()
                step = "Keystore and restart"
                store.save(profile, password)
                check(profile.ssid !in file.readText() && password !in file.readText())
                val reopened = ProfileStore(targetContext)
                check(reopened.load() == profile && reopened.passwordFor(profile) == password)
                check(runCatching { reopened.passwordFor(profile.copy(ssid = "Other")) }.isFailure)
                step = "register"
                check(wifi.access().ready)
                check(wifi.suggest(profile, password) == null)
                step = "reconcile"
                check(wifi.registration(profile) == Registration.REGISTERED)
                step = "unlock"
                check(wifi.removeAll() == null)
                check(wifi.registration(profile) == Registration.MISSING)
                check(wifi.removeAll() == null)
                step = "erase"
                store.clear()
                check(!file.exists() && reopened.load() == null)
            } finally {
                try { wifi.removeAll() } finally { store.clear() }
            }
        }.onFailure {
            output.putString("failedAt", step)
            output.putString("error", it.javaClass.simpleName)
        }.isSuccess
        output.putString("checks", if (passed) "PASS" else "FAIL")
        finish(if (passed) Activity.RESULT_OK else Activity.RESULT_CANCELED, output)
    }
}
