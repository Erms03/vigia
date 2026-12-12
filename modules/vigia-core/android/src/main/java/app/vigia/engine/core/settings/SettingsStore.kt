package app.vigia.engine.core.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

enum class Mode {
    /** Teléfono de una persona: solo suena por "Wi-Fi sin internet" (salvo que se active lo contrario). */
    PERSONAL,

    /** Teléfono fijo en la casa: suena ante cualquier pérdida, incluso si desaparece el Wi-Fi. */
    STATION,
}

/**
 * Qué tan rápido se declara la caída. Más rápido = más riesgo de falsa alarma por microcortes.
 * Los tiempos reales viven en [app.vigia.engine.connectivity.ProbeTiming].
 */
enum class Sensitivity { FAST, NORMAL, TOLERANT }

data class VigiaSettings(
    val armed: Boolean = true,
    val mode: Mode = Mode.PERSONAL,
    /** En modo personal: sonar también si se pierde el Wi-Fi (router apagado). */
    val alarmOnNetworkLoss: Boolean = false,
    /** Activado por "Salgo de casa": se vuelve a armar solo al recuperar internet. */
    val rearmOnReconnect: Boolean = false,
    val sensitivity: Sensitivity = Sensitivity.FAST,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("vigia_settings", Context.MODE_PRIVATE)

    val deviceId: String = prefs.getString(KEY_DEVICE_ID, null)
        ?: UUID.randomUUID().toString().take(8).also {
            prefs.edit().putString(KEY_DEVICE_ID, it).apply()
        }

    private val _state = MutableStateFlow(load())
    val state: StateFlow<VigiaSettings> = _state.asStateFlow()
    val current: VigiaSettings get() = _state.value

    fun update(transform: (VigiaSettings) -> VigiaSettings) {
        _state.update(transform)
        save(_state.value)
    }

    private fun load() = VigiaSettings(
        armed = prefs.getBoolean("armed", true),
        mode = runCatching { Mode.valueOf(prefs.getString("mode", null)!!) }.getOrDefault(Mode.PERSONAL),
        alarmOnNetworkLoss = prefs.getBoolean("alarm_on_network_loss", false),
        rearmOnReconnect = prefs.getBoolean("rearm_on_reconnect", false),
        sensitivity = runCatching { Sensitivity.valueOf(prefs.getString("sensitivity", null)!!) }
            .getOrDefault(Sensitivity.FAST),
    )

    private fun save(s: VigiaSettings) {
        prefs.edit()
            .putBoolean("armed", s.armed)
            .putString("mode", s.mode.name)
            .putBoolean("alarm_on_network_loss", s.alarmOnNetworkLoss)
            .putBoolean("rearm_on_reconnect", s.rearmOnReconnect)
            .putString("sensitivity", s.sensitivity.name)
            .apply()
    }

    private companion object {
        const val KEY_DEVICE_ID = "device_id"
    }
}
