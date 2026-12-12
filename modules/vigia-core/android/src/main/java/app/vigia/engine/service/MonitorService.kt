package app.vigia.engine.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import app.vigia.engine.Vigia
import app.vigia.engine.alarm.AlarmNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano: mantiene la vigilancia viva las 24 horas, con la app cerrada
 * y la pantalla apagada. Muestra una notificación fija mientras corre.
 */
class MonitorService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var statusJob: Job? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Vigia.ensureInit(this)
        val notification = Vigia.notifier.status(Vigia.monitor.state.value, Vigia.settings.current)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(AlarmNotifier.ID_STATUS, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(AlarmNotifier.ID_STATUS, notification)
        }

        if (!started) {
            started = true
            // Mantiene la CPU despierta para que los chequeos no se detengan con la pantalla apagada.
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vigia:monitor")
                .apply { setReferenceCounted(false); acquire() }

            Vigia.monitor.start()
            Vigia.peers.start()

            val nm = getSystemService(NotificationManager::class.java)
            // Fuera del hilo principal: notify() es una llamada al sistema.
            statusJob = Vigia.scope.launch(Dispatchers.Default) {
                combine(Vigia.monitor.state, Vigia.settings.state) { net, s -> net to s }
                    .collect { (net, s) -> nm.notify(AlarmNotifier.ID_STATUS, Vigia.notifier.status(net, s)) }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        statusJob?.cancel()
        Vigia.monitor.stop()
        Vigia.peers.stop()
        runCatching { wakeLock?.release() }
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
        }
    }
}
