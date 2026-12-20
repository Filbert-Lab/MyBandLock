package app.mybandlock

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/**
 * Privacy-first notifications using pure framework APIs.
 * Never prints raw SSIDs, BSSIDs, or passwords on the lock screen.
 */
internal object LockNotifications {
    private const val CHANNEL_STATUS = "mybandlock_status"
    private const val CHANNEL_ALERTS = "mybandlock_alerts"

    const val ID_STATUS = 1001
    private const val ID_ALERT = 1002

    private fun manager(ctx: Context): NotificationManager =
        checkNotNull(ctx.getSystemService(NotificationManager::class.java))

    private fun canPost(ctx: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun ensureChannels(ctx: Context) {
        val nm = manager(ctx)
        if (nm.getNotificationChannel(CHANNEL_STATUS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_STATUS,
                    "Status Kunci Wi-Fi",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Menampilkan status pemantau band Wi-Fi aktif di latar belakang."
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_ALERTS) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    "Peringatan Kunci Wi-Fi",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Memberi tahu jika sandi salah, saran ditolak, atau profil tersimpan menghalangi."
                }
            )
        }
    }

    private fun openAppIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            ctx,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun buildStatusNotification(ctx: Context, statusText: String): Notification {
        ensureChannels(ctx)
        return Notification.Builder(ctx, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle("MyBandLock")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent(ctx))
            .build()
    }

    fun updateStatus(ctx: Context, statusText: String) {
        if (!canPost(ctx)) return
        runCatching { manager(ctx).notify(ID_STATUS, buildStatusNotification(ctx, statusText)) }
    }

    fun postAlert(ctx: Context, title: String, text: String) {
        if (!canPost(ctx)) return
        ensureChannels(ctx)
        val notification = Notification.Builder(ctx, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(openAppIntent(ctx))
            .build()
        runCatching { manager(ctx).notify(ID_ALERT, notification) }
    }

    fun cancelAlert(ctx: Context) {
        runCatching { manager(ctx).cancel(ID_ALERT) }
    }
}
