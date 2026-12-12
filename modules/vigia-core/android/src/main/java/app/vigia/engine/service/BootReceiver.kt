package app.vigia.engine.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.vigia.engine.Vigia

/** Arranca la vigilancia al encender el teléfono o al actualizar la app. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Vigia.ensureInit(context)
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                runCatching { MonitorService.start(context) }
        }
    }
}
