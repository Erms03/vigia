package app.vigia.alarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vigia.Vigia
import app.vigia.core.events.EventTypes
import app.vigia.core.settings.Mode
import java.text.DateFormat
import java.util.Date

/** Pantalla completa que aparece sobre la pantalla de bloqueo, como una llamada entrante. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            val alarm by Vigia.coordinator.state.collectAsState()
            val settings by Vigia.settings.state.collectAsState()
            LaunchedEffect(alarm.ringing) { if (!alarm.ringing) finish() }

            AlarmScreen(
                kind = alarm.incident?.kind,
                startedAt = alarm.incident?.startedAt,
                testing = alarm.testing,
                canSnooze = settings.mode == Mode.PERSONAL && !alarm.testing,
                onAck = { Vigia.coordinator.acknowledge() },
                onSnooze = { Vigia.coordinator.snooze(it) },
            )
        }
    }
}

@Composable
private fun AlarmScreen(
    kind: String?,
    startedAt: Long?,
    testing: Boolean,
    canSnooze: Boolean,
    onAck: () -> Unit,
    onSnooze: (Long) -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFB71C1C))
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("⚠", fontSize = 96.sp, color = Color.White)
        Text(
            if (testing) "PRUEBA DE ALARMA" else "SE PERDIÓ LA CONEXIÓN",
            color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            when {
                testing -> "Así sonará cuando se caiga internet."
                kind == EventTypes.NETWORK_LOST -> "Se perdió el Wi-Fi de la casa.\nRouter apagado o sin luz."
                else -> "Hay Wi-Fi pero no hay internet.\nRevisa la antena."
            },
            color = Color.White, fontSize = 18.sp, textAlign = TextAlign.Center,
        )
        startedAt?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                "Desde las " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)),
                color = Color.White.copy(alpha = 0.8f),
            )
        }
        Spacer(Modifier.height(40.dp))
        Button(
            onClick = onAck,
            modifier = Modifier.fillMaxWidth().height(72.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFFB71C1C)),
        ) {
            Text("LO VI", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        if (canSnooze) {
            Spacer(Modifier.height(16.dp))
            Text("Posponer en este teléfono", color = Color.White)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("15 min" to 15L, "1 h" to 60L, "8 h" to 480L).forEach { (label, min) ->
                    OutlinedButton(onClick = { onSnooze(min * 60_000) }) {
                        Text(label, color = Color.White)
                    }
                }
            }
        }
    }
}
