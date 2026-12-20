package app.mybandlock

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick Settings tile to toggle MyBandLock active band locking from the shade. */
class LockTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        render()
    }

    override fun onClick() {
        super.onClick()
        val config = runCatching { ProfileStore(this).load() }.getOrDefault(StoredConfig())
        if (config.profiles.isEmpty()) {
            openMainActivity()
            return
        }
        val targetEnabled = !config.lockEnabled
        val ok = LockEngine.setLockEnabled(this, targetEnabled)
        if (!ok && targetEnabled) {
            openMainActivity()
        }
        render()
    }

    private fun render() {
        val tile = qsTile ?: return
        val config = runCatching { ProfileStore(this).load() }.getOrDefault(StoredConfig())
        val rt = LockEngine.runtime.value
        when {
            config.profiles.isEmpty() -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Belum diatur"
            }
            config.lockEnabled -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = LockEngine.summaryText(config, rt)
            }
            else -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = "Dijeda"
            }
        }
        tile.updateTile()
    }

    private fun openMainActivity() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(
                this,
                1,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pending)
        } else {
            openLegacy(intent)
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}
