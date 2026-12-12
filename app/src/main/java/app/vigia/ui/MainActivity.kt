package app.vigia.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vigia.Vigia
import app.vigia.alarm.AlarmNotifier
import app.vigia.connectivity.NetState
import app.vigia.core.events.EventTypes
import app.vigia.core.settings.Mode
import app.vigia.service.MonitorService
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    /** Sube cada vez que la pantalla vuelve al frente, para refrescar el estado de los permisos. */
    private val resumeTick = mutableIntStateOf(0)

    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick.intValue++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission()) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        MonitorService.start(this)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    @Suppress("UNUSED_VARIABLE") val tick = resumeTick.intValue // recompone al volver
                    MainScreen(
                        permissions = listOf(
                            PermissionRow(
                                "Notificaciones",
                                "Necesario para mostrar la alarma.",
                                hasNotificationPermission(),
                            ) {
                                if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                            PermissionRow(
                                "Alarma a pantalla completa",
                                "Para que aparezca sobre la pantalla de bloqueo.",
                                canFullScreen(),
                            ) { openFullScreenSettings() },
                            PermissionRow(
                                "Sin restricción de batería",
                                "Evita que Android detenga la vigilancia.",
                                isIgnoringBattery(),
                            ) { requestIgnoreBattery() },
                        ),
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
    }

    private fun hasNotificationPermission() =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun canFullScreen() =
        Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    private fun isIgnoringBattery() =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    private fun openFullScreenSettings() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivity(
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")),
            )
        }
    }

    @SuppressLint("BatteryLife") // Es justo lo que necesita una app de alarma.
    private fun requestIgnoreBattery() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
            )
        }.onFailure {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}

data class PermissionRow(
    val title: String,
    val detail: String,
    val granted: Boolean,
    val fix: () -> Unit,
)

@Composable
private fun MainScreen(permissions: List<PermissionRow>) {
    val net by Vigia.monitor.state.collectAsState()
    val settings by Vigia.settings.state.collectAsState()
    val alarm by Vigia.coordinator.state.collectAsState()
    val history by Vigia.history.items.collectAsState()
    val c = Vigia.coordinator

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Vigía", fontSize = 32.sp, fontWeight = FontWeight.Black)

        // ---- Estado
        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val color = when (net) {
                    NetState.ONLINE -> Color(0xFF43A047)
                    NetState.CHECKING -> Color(0xFF9E9E9E)
                    else -> Color(0xFFE53935)
                }
                Box(Modifier.size(28.dp).background(color, CircleShape))
                Spacer(Modifier.size(16.dp))
                Column {
                    Text(AlarmNotifier.netLabel(net), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !settings.armed && settings.rearmOnReconnect -> "Desarmado: se arma solo al volver a casa"
                            !settings.armed -> "Desarmado: no sonará"
                            alarm.snoozedUntil > System.currentTimeMillis() ->
                                "Pospuesto hasta las " + time(alarm.snoozedUntil)
                            else -> "Armado: sonará si se cae la conexión"
                        },
                    )
                }
            }
        }

        // ---- Alarma en curso
        if (alarm.ringing) {
            Button(
                onClick = { c.acknowledge() },
                modifier = Modifier.fillMaxWidth().height(64.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935)),
            ) { Text("LO VI: DETENER ALARMA", fontWeight = FontWeight.Bold) }
        }
        if (alarm.snoozedUntil > System.currentTimeMillis()) {
            OutlinedButton(onClick = { c.cancelSnooze() }, modifier = Modifier.fillMaxWidth()) {
                Text("Quitar posponer")
            }
        }

        // ---- Vigilancia
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchRow("Vigilancia armada", settings.armed) { c.setArmed(it) }
                if (settings.mode == Mode.PERSONAL && settings.armed) {
                    OutlinedButton(onClick = { c.leaveHome() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Salgo de casa (se rearma al volver)")
                    }
                }
            }
        }

        // ---- Modo
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Modo de este teléfono", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.mode == Mode.PERSONAL,
                        onClick = { c.setMode(Mode.PERSONAL) },
                        label = { Text("Personal") },
                    )
                    FilterChip(
                        selected = settings.mode == Mode.STATION,
                        onClick = { c.setMode(Mode.STATION) },
                        label = { Text("Estación") },
                    )
                }
                Text(
                    if (settings.mode == Mode.STATION) {
                        "Suena ante cualquier caída, también si desaparece el Wi-Fi (router apagado). " +
                            "Úsalo en un teléfono que se quede siempre en casa y enchufado."
                    } else {
                        "Suena cuando hay Wi-Fi pero no hay internet. Así no suena cuando sales de casa."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (settings.mode == Mode.PERSONAL) {
                    SwitchRow("Sonar también si se pierde el Wi-Fi", settings.alarmOnNetworkLoss) {
                        c.setAlarmOnNetworkLoss(it)
                    }
                }
            }
        }

        OutlinedButton(onClick = { c.test() }, modifier = Modifier.fillMaxWidth()) {
            Text("Probar alarma (15 s)")
        }

        // ---- Permisos
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Permisos y ajustes", fontWeight = FontWeight.Bold)
                permissions.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (p.granted) "✅" else "⚠️", fontSize = 20.sp)
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.title)
                            Text(p.detail, style = MaterialTheme.typography.bodySmall)
                        }
                        if (!p.granted) TextButton(onClick = p.fix) { Text("Activar") }
                    }
                }
                Text(
                    "También en Ajustes → Wi-Fi → tu red: activa \"Mantener conexión aunque no haya internet\" " +
                        "si tu teléfono lo ofrece. En Xiaomi, Samsung, Huawei u Oppo, permite el inicio automático " +
                        "y quita las restricciones de batería de Vigía.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ---- Historial
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Últimas caídas", fontWeight = FontWeight.Bold)
                if (history.isEmpty()) Text("Sin caídas registradas.", style = MaterialTheme.typography.bodySmall)
                history.take(10).forEach {
                    val kind = if (it.kind == EventTypes.NETWORK_LOST) "Sin red" else "Sin internet"
                    Text(
                        "${dateTime(it.startedAt)} · $kind · ${AlarmNotifier.formatDuration(it.endedAt - it.startedAt)}" +
                            if (it.acknowledged) " · vista" else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun time(ms: Long) = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
private fun dateTime(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
