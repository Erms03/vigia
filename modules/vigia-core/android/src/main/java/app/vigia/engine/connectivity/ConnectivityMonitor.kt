package app.vigia.engine.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.PowerManager
import app.vigia.engine.core.events.EventBus
import app.vigia.engine.core.events.EventTypes
import app.vigia.engine.core.events.Severity
import app.vigia.engine.core.events.SystemEvent
import app.vigia.engine.core.settings.Sensitivity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

enum class NetState {
    /** Recién arrancó, aún no hay suficientes chequeos. */
    CHECKING,
    ONLINE,

    /** Hay Wi-Fi pero no hay salida a internet. */
    NO_INTERNET,

    /** No hay ninguna red. */
    NO_NETWORK,
}

/** Resultado del último chequeo, para el "latido" que muestra la interfaz. */
data class ProbeInfo(val at: Long = 0, val ok: Boolean = false, val latencyMs: Long? = null)

/**
 * Tiempos de cada sensibilidad. Peor caso desde el corte hasta la alarma:
 * okIntervalMs + failuresToAlarm × timeoutMs + (failuresToAlarm - 1) × failIntervalMs.
 */
enum class ProbeTiming(
    val okIntervalMs: Long,
    val failIntervalMs: Long,
    val timeoutMs: Int,
    val failuresToAlarm: Int,
) {
    FAST(okIntervalMs = 2_000, failIntervalMs = 1_000, timeoutMs = 1_500, failuresToAlarm = 2), // ~6 s
    NORMAL(okIntervalMs = 4_000, failIntervalMs = 1_500, timeoutMs = 2_000, failuresToAlarm = 3), // ~13 s
    TOLERANT(okIntervalMs = 8_000, failIntervalMs = 3_000, timeoutMs = 3_000, failuresToAlarm = 5), // ~35 s
    ;

    companion object {
        fun of(s: Sensitivity) = when (s) {
            Sensitivity.FAST -> FAST
            Sensitivity.NORMAL -> NORMAL
            Sensitivity.TOLERANT -> TOLERANT
        }
    }
}

/**
 * Detecta caídas de internet combinando:
 *  1. Eventos del sistema (NetworkCallback): reacción inmediata cuando cambia la red.
 *  2. Chequeo propio en bucle, porque Android no avisa cuando el Wi-Fi sigue conectado
 *     pero se cortó la salida (por ejemplo, al desconectar la antena del router).
 *
 * Cada chequeo intenta varias IPs públicas a la vez (sin DNS, que puede colgarse
 * muchos segundos sin internet) y termina en cuanto una responde.
 */
class ConnectivityMonitor(
    context: Context,
    private val bus: EventBus,
    private val scope: CoroutineScope,
    private val sensitivity: () -> Sensitivity,
) {
    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(ConnectivityManager::class.java)
    private val power = appContext.getSystemService(PowerManager::class.java)

    private val _state = MutableStateFlow(NetState.CHECKING)
    val state: StateFlow<NetState> = _state.asStateFlow()

    private val _lastProbe = MutableStateFlow(ProbeInfo())
    val lastProbe: StateFlow<ProbeInfo> = _lastProbe.asStateFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    @Volatile private var lastValidated: Boolean? = null
    @Volatile private var blockedBySystem = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { wake.trySend(Unit) }
        override fun onLost(network: Network) { wake.trySend(Unit) }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (validated != lastValidated) {
                lastValidated = validated
                wake.trySend(Unit)
            }
        }

        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            // Android bloqueó la red a esta app (ahorro de batería): no es una caída real.
            blockedBySystem = blocked
            wake.trySend(Unit)
        }
    }

    fun start() {
        if (job != null) return
        _state.value = NetState.CHECKING
        cm.registerDefaultNetworkCallback(callback)
        job = scope.launch(Dispatchers.IO) { loop() }
    }

    fun stop() {
        job?.cancel()
        job = null
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    /** Fuerza un chequeo ahora (por ejemplo, al cambiar la sensibilidad). */
    fun poke() {
        wake.trySend(Unit)
    }

    private suspend fun loop() {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val timing = ProbeTiming.of(sensitivity())
            val startedAt = System.currentTimeMillis()
            val raw = probe(timing)

            when (raw) {
                null -> Unit // Resultado no confiable (red bloqueada por el sistema): no cuenta.
                NetState.ONLINE -> {
                    failures = 0
                    transition(NetState.ONLINE)
                }
                else -> {
                    failures++
                    if (failures >= timing.failuresToAlarm) transition(raw)
                }
            }

            val interval = if (raw == NetState.ONLINE || raw == null) timing.okIntervalMs else timing.failIntervalMs
            withTimeoutOrNull(interval) { wake.receive() }
            // Evita ráfagas de chequeos cuando el sistema manda muchos eventos seguidos.
            val elapsed = System.currentTimeMillis() - startedAt
            if (elapsed < MIN_GAP_MS) delay(MIN_GAP_MS - elapsed)
        }
    }

    /** Devuelve el estado observado ahora mismo, o null si el resultado no es confiable. */
    private suspend fun probe(timing: ProbeTiming): NetState? {
        val network = cm.activeNetwork
        if (network == null || cm.getNetworkCapabilities(network) == null) {
            _lastProbe.value = ProbeInfo(System.currentTimeMillis(), ok = false)
            return NetState.NO_NETWORK
        }

        val dozingWithoutExemption = power.isDeviceIdleMode &&
            !power.isIgnoringBatteryOptimizations(appContext.packageName)
        if (blockedBySystem || dozingWithoutExemption) return null

        val latency = firstReachable(network, timing.timeoutMs)
        _lastProbe.value = ProbeInfo(System.currentTimeMillis(), ok = latency != null, latencyMs = latency)
        return if (latency != null) NetState.ONLINE else NetState.NO_INTERNET
    }

    /**
     * Intenta todos los destinos en paralelo y devuelve la latencia del primero que responde,
     * o null si ninguno respondió dentro de [timeoutMs].
     *
     * Los intentos corren fuera de esta corrutina a propósito: un `Socket.connect` bloqueado
     * no se puede cancelar, así que no esperamos a los lentos; terminan solos al vencer su timeout.
     */
    private suspend fun firstReachable(network: Network, timeoutMs: Int): Long? {
        val started = System.currentTimeMillis()
        val winner = CompletableDeferred<Long?>()
        val pending = AtomicInteger(TARGETS.size)

        val attempts = TARGETS.map { (host, port) ->
            scope.launch(Dispatchers.IO) {
                if (tcp(network, host, port, timeoutMs)) {
                    winner.complete(System.currentTimeMillis() - started)
                } else if (pending.decrementAndGet() == 0) {
                    winner.complete(null)
                }
            }
        }
        val result = withTimeoutOrNull(timeoutMs + 300L) { winner.await() }
        if (result == null) withTimeoutOrNull(50) { attempts.joinAll() }
        return result
    }

    private fun tcp(network: Network, host: String, port: Int, timeoutMs: Int): Boolean = runCatching {
        network.socketFactory.createSocket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            true
        }
    }.getOrDefault(false)

    private fun transition(new: NetState) {
        val old = _state.value
        if (old == new) return
        _state.value = new

        val event = when (new) {
            NetState.ONLINE ->
                if (old == NetState.CHECKING) null
                else SystemEvent(EventTypes.INTERNET_RESTORED, Severity.INFO, SOURCE)
            NetState.NO_INTERNET ->
                SystemEvent(EventTypes.INTERNET_LOST, Severity.CRITICAL, SOURCE)
            NetState.NO_NETWORK ->
                SystemEvent(EventTypes.NETWORK_LOST, Severity.CRITICAL, SOURCE)
            NetState.CHECKING -> null
        }
        event?.let(bus::publish)
    }

    companion object {
        private const val SOURCE = "connectivity"
        private const val MIN_GAP_MS = 500L

        /** Solo IPs (sin DNS). Puerto 53 (DNS) y 443 (HTTPS) por si algún proveedor bloquea uno. */
        private val TARGETS = listOf(
            "1.1.1.1" to 53,
            "8.8.8.8" to 53,
            "9.9.9.9" to 53,
            "208.67.222.222" to 53,
            "1.1.1.1" to 443,
            "8.8.8.8" to 443,
        )
    }
}
