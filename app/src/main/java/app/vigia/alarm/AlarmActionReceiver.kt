package app.vigia.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.vigia.Vigia

/** Botón "Lo vi" de la notificación. */
class AlarmActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_ACK) Vigia.coordinator.acknowledge()
    }

    companion object {
        const val ACTION_ACK = "app.vigia.action.ACK"
    }
}
