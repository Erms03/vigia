package app.vigia.engine.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import app.vigia.engine.R
import app.vigia.engine.connectivity.NetState
import app.vigia.engine.core.events.EventTypes
import app.vigia.engine.core.settings.Mode
import app.vigia.engine.core.settings.VigiaSettings

class AlarmNotifier(context: Context) {
    private val ctx = context.applicationContext
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    fun createChannels() {
        nm.createNotificationChannel(
            NotificationChannel(CH_STATUS, "Vigilancia activa", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Notificación fija mientras la app vigila la conexión"
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALARM, "Alarma de conexión", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Suena cuando se pierde internet"
                setSound(null, null)          // La sirena la reproduce SirenPlayer
                enableVibration(false)        // La vibración también
                setBypassDnd(true)
                lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_INFO, "Avisos", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Conexión restablecida y otros avisos"
            },
        )
    }

    fun status(net: NetState, settings: VigiaSettings) =
        NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(if (settings.armed) "Vigía activo" else "Vigía desarmado")
            .setContentText(
                "${netLabel(net)} · " + if (settings.mode == Mode.STATION) "Modo estación" else "Modo personal",
            )
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openMain())
            .build()

    fun showAlarm(kind: String, test: Boolean) {
        val text = when {
            test -> "Esto es una prueba. Pulsa \"Lo vi\" para detenerla."
            kind == EventTypes.NETWORK_LOST -> "Se perdió el Wi-Fi de la casa (router apagado o sin luz)."
            else -> "Hay Wi-Fi pero no hay internet (antena o proveedor)."
        }
        val fullScreen = PendingIntent.getActivity(
            ctx, 1,
            Intent(ctx, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val ack = PendingIntent.getBroadcast(
            ctx, 2,
            Intent(ctx, AlarmActionReceiver::class.java).setAction(AlarmActionReceiver.ACTION_ACK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(if (test) "Prueba de alarma" else "¡SE PERDIÓ LA CONEXIÓN!")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(0, "Lo vi", ack)
            .build()
        nm.notify(ID_ALARM, n)
    }

    fun cancelAlarm() = nm.cancel(ID_ALARM)

    fun showRestored(downForMs: Long) {
        val n = NotificationCompat.Builder(ctx, CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Conexión restablecida")
            .setContentText("Internet estuvo caído ${formatDuration(downForMs)}.")
            .setAutoCancel(true)
            .setContentIntent(openMain())
            .build()
        nm.notify(ID_INFO, n)
    }

    /** Abre la app (la pantalla de React Native), sea cual sea su actividad principal. */
    private fun openMain(): PendingIntent {
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            ?: Intent().setPackage(ctx.packageName)
        launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        return PendingIntent.getActivity(
            ctx, 0, launch,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    companion object {
        const val CH_STATUS = "estado"
        const val CH_ALARM = "alarma"
        const val CH_INFO = "avisos"
        const val ID_STATUS = 1
        const val ID_ALARM = 2
        const val ID_INFO = 3

        fun netLabel(net: NetState) = when (net) {
            NetState.CHECKING -> "Revisando…"
            NetState.ONLINE -> "Internet OK"
            NetState.NO_INTERNET -> "Wi-Fi sin internet"
            NetState.NO_NETWORK -> "Sin red"
        }

        fun formatDuration(ms: Long): String {
            val min = ms / 60_000
            return when {
                min < 1 -> "${ms / 1000} s"
                min < 60 -> "$min min"
                else -> "${min / 60} h ${min % 60} min"
            }
        }
    }
}
