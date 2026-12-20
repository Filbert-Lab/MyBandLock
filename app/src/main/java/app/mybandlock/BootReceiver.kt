package app.mybandlock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the background watcher after device reboot or app update when lock is enabled. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val config = runCatching { ProfileStore(context).load() }.getOrDefault(StoredConfig())
        if (config.lockEnabled && config.profiles.any { it.remembered }) {
            LockEngine.syncService(context, config)
        }
    }
}
