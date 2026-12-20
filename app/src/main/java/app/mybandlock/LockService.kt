package app.mybandlock

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Background watcher that keeps Wi-Fi locked to the target band, performs smart roaming,
 * recovers immediately when OEM firmware roams to 2.4 GHz, and handles safe fallback/re-lock.
 */
class LockService : Service() {
    private val exec = Executors.newSingleThreadScheduledExecutor()
    private lateinit var wifi: WifiBandController
    private var callbackThread: HandlerThread? = null
    private var quickRecheckFuture: ScheduledFuture<*>? = null
    private var quickRecheckTargetAt = 0L
    private var lastScanAt = 0L
    private var lastRescueScanAt = 0L
    private var lastScreenOffEvalAt = 0L
    private var lastNotificationText = ""
    private var lastTickResult = TickResult()

    override fun onCreate() {
        super.onCreate()
        wifi = WifiBandController(this)
        val initialText = "Memantau kunci Wi-Fi…"
        val notification = LockNotifications.buildStatusNotification(this, initialText)
        val startedForeground = runCatching {
            // Pass FOREGROUND_SERVICE_TYPE_LOCATION on all API 30+ levels so Android 11–13
            // also grant the location FGS capability consistently alongside Android 14+.
            startForeground(
                LockNotifications.ID_STATUS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        }.isSuccess

        if (!startedForeground) {
            LockEngine.setServiceRunning(running = false, refused = true)
            LockNotifications.postAlert(
                this,
                "Pemantau latar belakang tertahan",
                "Android membatasi pemantau latar belakang. Buka MyBandLock lalu izinkan lokasi sepanjang waktu."
            )
            stopSelf()
            return
        }

        lastNotificationText = initialText
        LockEngine.setServiceRunning(running = true)

        val thread = HandlerThread("mybandlock-net").apply { start() }
        callbackThread = thread
        val callbackHandler = Handler(thread.looper)

        runCatching {
            wifi.observe(
                onAccessChange = { postEvaluate(null, connectionKnown = false) },
                onScan = { _ -> postEvaluate(null, connectionKnown = false) },
                onConnection = { conn ->
                    LockEngine.updateLiveConnection(conn)
                    postEvaluate(conn, connectionKnown = true)
                },
                handler = callbackHandler
            )
        }
        runCatching {
            wifi.registerSuggestionListeners(
                executor = exec,
                onAuthFailure = { ssid ->
                    LockEngine.onAuthFailure(this, ssid)
                    postEvaluate(null, connectionKnown = false)
                },
                onApprovalChanged = { approval ->
                    LockEngine.updateApproval(this, approval)
                    postEvaluate(null, connectionKnown = false)
                }
            )
        }

        // Poll current connection state every 3 s while screen is on (cheap read-only IPC, no radio scan)
        // and every 10 s while screen is off so OEMs that delay L2 roam broadcasts still recover fast.
        exec.scheduleWithFixedDelay(::periodicLoop, 0L, 3L, TimeUnit.SECONDS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        postEvaluate(null, connectionKnown = false)
        return START_STICKY
    }

    private fun postEvaluate(conn: Connection?, connectionKnown: Boolean) {
        if (!exec.isShutdown) {
            exec.execute { evaluate(conn, connectionKnown) }
        }
    }

    private fun periodicLoop() {
        val power = getSystemService(PowerManager::class.java)
        val screenOn = power?.isInteractive ?: true
        val now = System.currentTimeMillis()
        if (!screenOn && now - lastScreenOffEvalAt < 10_000L) {
            return
        }
        if (!screenOn) lastScreenOffEvalAt = now

        val liveConn = runCatching { wifi.readCurrentConnection(requireCompleted = true) }.getOrNull()
        evaluate(liveConn, connectionKnown = liveConn != null)
        val config = runCatching { ProfileStore(this).load() }.getOrDefault(StoredConfig())
        if (!config.lockEnabled || config.profiles.none { it.remembered }) {
            stopSelf()
            return
        }
        val rt = LockEngine.runtime.value
        val unsettled = LockEngine.hasUnsettledProfile(config, rt)
        val conn = rt.connection
        val weakTarget = conn != null && conn.rssi < -72
        val scanIntervalMs = when {
            unsettled && screenOn -> 35_000L
            unsettled -> 120_000L
            lastTickResult.multiTargetApVisible && screenOn -> 120_000L
            lastTickResult.multiTargetApVisible -> 300_000L
            weakTarget && screenOn -> 90_000L
            weakTarget -> 240_000L
            // Stably locked on a strong single AP: avoid needless periodic radio scans
            // that cause off-channel pauses and aborted scans.
            else -> Long.MAX_VALUE
        }
        if (scanIntervalMs < Long.MAX_VALUE && now - lastScanAt >= scanIntervalMs && wifi.requestScan()) {
            lastScanAt = now
        }
    }

    private fun evaluate(conn: Connection?, connectionKnown: Boolean) {
        runCatching {
            val config = ProfileStore(this).load()
            if (!config.lockEnabled || config.profiles.none { it.remembered }) {
                stopSelf()
                return@runCatching
            }
            val result = LockEngine.tick(this, conn, connectionKnown)
            lastTickResult = result
            val now = System.currentTimeMillis()
            // Dedicated rescueScan timer (separate from lastScanAt) prevents a prior background scan
            // from blocking reconnect recovery and leaving Wi-Fi waiting 20 s for Android's timer.
            if (result.rescueScan && now - lastRescueScanAt >= 4_000L) {
                if (wifi.requestScan()) {
                    lastRescueScanAt = now
                    lastScanAt = now
                }
            } else if (result.requestFreshScan && now - lastScanAt >= 20_000L) {
                if (wifi.requestScan()) lastScanAt = now
            }
            val delayMs = result.quickRecheckDelayMs
            if (delayMs != null && !exec.isShutdown) {
                val targetAt = now + delayMs
                val existingActive = quickRecheckFuture?.let { !it.isDone && !it.isCancelled } == true
                // Never let periodic RSSI updates push back an earlier scheduled recovery check!
                if (!existingActive || targetAt < quickRecheckTargetAt - 200L) {
                    quickRecheckFuture?.cancel(false)
                    quickRecheckTargetAt = targetAt
                    quickRecheckFuture = exec.schedule(
                        {
                            quickRecheckTargetAt = 0L
                            val fresh = runCatching { wifi.readCurrentConnection(requireCompleted = true) }.getOrNull()
                            evaluate(fresh, connectionKnown = fresh != null)
                        },
                        delayMs,
                        TimeUnit.MILLISECONDS
                    )
                }
            }
            val text = LockEngine.summaryText(config, LockEngine.runtime.value)
            if (text != lastNotificationText) {
                lastNotificationText = text
                LockNotifications.updateStatus(this, text)
            }
        }
    }

    override fun onDestroy() {
        quickRecheckFuture?.cancel(false)
        exec.shutdownNow()
        if (::wifi.isInitialized) {
            wifi.stop()
            wifi.unregisterSuggestionListeners()
        }
        callbackThread?.quitSafely()
        callbackThread = null
        LockEngine.setServiceRunning(running = false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        fun start(ctx: Context): Boolean = runCatching {
            ctx.applicationContext.startForegroundService(Intent(ctx.applicationContext, LockService::class.java))
        }.isSuccess

        fun nudge(ctx: Context) {
            runCatching {
                ctx.applicationContext.startService(Intent(ctx.applicationContext, LockService::class.java))
            }
        }

        fun stop(ctx: Context) {
            runCatching {
                ctx.applicationContext.stopService(Intent(ctx.applicationContext, LockService::class.java))
            }
        }
    }
}
