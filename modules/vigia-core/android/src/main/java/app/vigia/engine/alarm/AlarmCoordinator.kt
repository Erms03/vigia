package app.vigia.engine.alarm

import app.vigia.engine.connectivity.NetState
import app.vigia.engine.core.events.EventBus
import app.vigia.engine.core.events.EventTypes
import app.vigia.engine.core.events.SystemEvent
import app.vigia.engine.core.settings.HistoryStore
import app.vigia.engine.core.settings.IncidentRecord
import app.vigia.engine.core.settings.Mode
import app.vigia.engine.core.settings.Sensitivity
import app.vigia.engine.core.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class Incident(
    val startedAt: Long,
    val kind: String,
    val acknowledged: Boolean = false,
)

data class AlarmState(
    val incident: Incident? = null,
    val ringing: Boolean = false,
    val testing: Boolean = false,
    /** Posponer es por teléfono y sobrevive entre caídas hasta que vence. */
    val snoozedUntil: Long = 0,
)

/**
 * Reglas de la alarma. Escucha eventos y decide cuándo suena, cuándo se calla y qué se guarda.
 * Todo corre en el hilo principal (el scope que recibe), así no hay carreras.
 */
class AlarmCoordinator(
    private val bus: EventBus,
    private val settings: SettingsStore,
    private val history: HistoryStore,
    private val siren: SirenPlayer,
    private val notifier: AlarmNotifier,
    private val netState: StateFlow<NetState>,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(AlarmState())
    val state: StateFlow<AlarmState> = _state.asStateFlow()

    /** Lo conecta PeerLink para avisar a los demás teléfonos cuando aquí se pulsa "Lo vi". */
    var onLocalAck: ((sentAt: Long) -> Unit)? = null

    private var snoozeJob: Job? = null
    private var testJob: Job? = null

    init {
        scope.launch { bus.events.collect(::handle) }
    }

    private fun handle(e: SystemEvent) {
        when (e.type) {
            EventTypes.INTERNET_LOST, EventTypes.NETWORK_LOST -> onLost(e.type, e.at)
            EventTypes.INTERNET_RESTORED -> onRestored(e.at)
            EventTypes.PEER_ACK -> onPeerAck(e)
        }
    }

    // ---- Reglas -------------------------------------------------------------

    private fun onLost(kind: String, at: Long) {
        val s = settings.current
        if (!s.armed) return
        val counts = kind == EventTypes.INTERNET_LOST || s.mode == Mode.STATION || s.alarmOnNetworkLoss
        if (!counts) return
        if (_state.value.incident != null) return // Ya hay una caída en curso.

        _state.value = _state.value.copy(incident = Incident(startedAt = at, kind = kind))
        ringIfAllowed()
    }

    private fun onRestored(at: Long) {
        val current = _state.value
        current.incident?.let { inc ->
            history.add(IncidentRecord(inc.startedAt, at, inc.kind, inc.acknowledged))
            notifier.showRestored(at - inc.startedAt)
        }
        snoozeJob?.cancel()
        stopRinging()
        _state.value = AlarmState(snoozedUntil = current.snoozedUntil)

        if (settings.current.rearmOnReconnect) {
            settings.update { it.copy(armed = true, rearmOnReconnect = false) }
        }
    }

    private fun onPeerAck(e: SystemEvent) {
        val sentAt = e.payload["sentAt"]?.toLongOrNull() ?: return
        val inc = _state.value.incident ?: return
        // Cada teléfono detecta la caída unos segundos antes o después: margen de 2 min.
        if (sentAt >= inc.startedAt - 120_000) acknowledge(local = false)
    }

    private fun ringIfAllowed() {
        val st = _state.value
        val inc = st.incident ?: return
        if (inc.acknowledged) return

        val now = System.currentTimeMillis()
        if (now < st.snoozedUntil) {
            scheduleRing(st.snoozedUntil - now)
            return
        }
        siren.start()
        notifier.showAlarm(inc.kind, test = false)
        _state.value = st.copy(ringing = true)
    }

    private fun scheduleRing(afterMs: Long) {
        snoozeJob?.cancel()
        snoozeJob = scope.launch {
            delay(afterMs)
            ringIfAllowed()
        }
    }

    private fun stopRinging() {
        siren.stop()
        notifier.cancelAlarm()
        _state.value = _state.value.copy(ringing = false, testing = false)
    }

    // ---- Acciones del usuario ----------------------------------------------

    /** "Lo vi": calla la alarma en este teléfono y en los demás de la casa. */
    fun acknowledge(local: Boolean = true) {
        val st = _state.value
        if (st.testing) {
            testJob?.cancel()
            stopRinging()
            return
        }
        val inc = st.incident ?: return
        if (inc.acknowledged) return
        snoozeJob?.cancel()
        stopRinging()
        _state.value = _state.value.copy(incident = inc.copy(acknowledged = true))
        if (local) onLocalAck?.invoke(System.currentTimeMillis())
    }

    /** Posponer solo en este teléfono. En modo estación no se permite. */
    fun snooze(durationMs: Long) {
        if (settings.current.mode == Mode.STATION) return
        val until = System.currentTimeMillis() + durationMs
        stopRinging()
        _state.value = _state.value.copy(snoozedUntil = until)
        if (_state.value.incident != null) scheduleRing(durationMs)
    }

    fun cancelSnooze() {
        _state.value = _state.value.copy(snoozedUntil = 0)
        snoozeJob?.cancel()
        ringIfAllowed()
    }

    fun setArmed(armed: Boolean) {
        settings.update { it.copy(armed = armed, rearmOnReconnect = false) }
        if (armed) reevaluate() else disarmNow()
    }

    /** "Salgo de casa": desarma y se vuelve a armar solo al recuperar internet. */
    fun leaveHome() {
        settings.update { it.copy(armed = false, rearmOnReconnect = true) }
        disarmNow()
    }

    fun setMode(mode: Mode) {
        settings.update { it.copy(mode = mode) }
        if (mode == Mode.STATION) _state.value = _state.value.copy(snoozedUntil = 0)
        reevaluate()
    }

    fun setAlarmOnNetworkLoss(enabled: Boolean) {
        settings.update { it.copy(alarmOnNetworkLoss = enabled) }
        reevaluate()
    }

    fun setSensitivity(sensitivity: Sensitivity) {
        settings.update { it.copy(sensitivity = sensitivity) }
    }

    fun test() {
        if (_state.value.ringing) return
        siren.start()
        notifier.showAlarm(EventTypes.INTERNET_LOST, test = true)
        _state.value = _state.value.copy(ringing = true, testing = true)
        testJob = scope.launch {
            delay(15_000)
            if (_state.value.testing) stopRinging()
        }
    }

    private fun disarmNow() {
        snoozeJob?.cancel()
        stopRinging()
        _state.value = _state.value.copy(incident = null)
    }

    /** Si cambian los ajustes con la red ya caída, aplicar las reglas de nuevo. */
    private fun reevaluate() {
        when (netState.value) {
            NetState.NO_INTERNET -> onLost(EventTypes.INTERNET_LOST, System.currentTimeMillis())
            NetState.NO_NETWORK -> onLost(EventTypes.NETWORK_LOST, System.currentTimeMillis())
            else -> Unit
        }
    }

}
