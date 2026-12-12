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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL

enum class NetState {
    /** Recién arrancó, aún no hay suficientes chequeos. */
    CHECKING,
    ONLINE,

    /** Hay Wi-Fi pero no hay salida a internet. */
    NO_INTERNET,

    /** No hay ninguna red. */
    NO_NETWORK,
}

/**
 * Detecta caídas de internet combinando:
 *  1. Eventos del sistema (NetworkCallback): reacción inmediata cuando cambia la red.
 *  2. Chequeo propio cada [OK_INTERVAL_MS] (o [FAIL_INTERVAL_MS] cuando algo falla),
 *     porque Android puede tardar minutos en notar que el Wi-Fi se quedó sin internet.
 *
 * Solo declara la caída tras [FAIL_THRESHOLD] fallos seguidos, para ignorar microcortes.
 */
class ConnectivityMonitor(
    context: Context,
    private val bus: EventBus,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(ConnectivityManager::class.java)
    private val power = appContext.getSystemService(PowerManager::class.java)

    private val _state = MutableStateFlow(NetState.CHECKING)
    val state: StateFlow<NetState> = _state.asStateFlow()

    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var job: Job? = null

    @Volatile private var lastValidated: Boolean? = null
    @Volatile private var blockedBySystem = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { wake.trySend(Unit) }
        override fun onLost(network: Network) { wake.trySend(Unit) }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            // Solo nos interesa cuando Android cambia de opinión sobre si hay internet.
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

    private suspend fun loop() {
        var failures = 0
        while (currentCoroutineContext().isActive) {
            val startedAt = System.currentTimeMillis()
            val raw = probe()

            when (raw) {
                null -> Unit // Resultado no confiable (red bloqueada por el sistema): no cuenta.
                NetState.ONLINE -> {
                    failures = 0
                    transition(NetState.ONLINE)
                }
                else -> {
                    failures++
                    if (failures >= FAIL_THRESHOLD) transition(raw)
                }
            }

            val interval = if (raw == NetState.ONLINE || raw == null) OK_INTERVAL_MS else FAIL_INTERVAL_MS
            withTimeoutOrNull(interval) { wake.receive() }
            // Evita ráfagas de chequeos cuando el sistema manda muchos eventos seguidos.
            val elapsed = System.currentTimeMillis() - startedAt
            if (elapsed < MIN_GAP_MS) delay(MIN_GAP_MS - elapsed)
        }
    }

    /** Devuelve el estado observado ahora mismo, o null si el resultado no es confiable. */
    private suspend fun probe(): NetState? {
        val network = cm.activeNetwork ?: return NetState.NO_NETWORK
        cm.getNetworkCapabilities(network) ?: return NetState.NO_NETWORK

        val dozingWithoutExemption = power.isDeviceIdleMode &&
            !power.isIgnoringBatteryOptimizations(appContext.packageName)
        if (blockedBySystem || dozingWithoutExemption) return null

        return if (reachable(network)) NetState.ONLINE else NetState.NO_INTERNET
    }

    /** Basta con que responda uno de los destinos. Se prueban en paralelo. */
    private suspend fun reachable(network: Network): Boolean = coroutineScope {
        listOf(
            async { tcp(network, "1.1.1.1", 53) },
            async { tcp(network, "8.8.8.8", 53) },
            async { http204(network, "https://www.google.com/generate_204") },
            async { http204(network, "https://cp.cloudflare.com/generate_204") },
        ).awaitAll().any { it }
    }

    private fun tcp(network: Network, host: String, port: Int): Boolean = runCatching {
        network.socketFactory.createSocket().use { socket ->
            socket.connect(InetSocketAddress(host, port), TIMEOUT_MS)
            true
        }
    }.getOrDefault(false)

    private fun http204(network: Network, url: String): Boolean = runCatching {
        val conn = network.openConnection(URL(url)) as HttpURLConnection
        try {
            conn.connectTimeout = TIMEOUT_MS
            conn.readTimeout = TIMEOUT_MS
            conn.instanceFollowRedirects = false
            conn.useCaches = false
            conn.responseCode == 204
        } finally {
            conn.disconnect()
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
        const val FAIL_THRESHOLD = 3
        const val OK_INTERVAL_MS = 15_000L
        const val FAIL_INTERVAL_MS = 5_000L
        private const val MIN_GAP_MS = 2_000L
        private const val TIMEOUT_MS = 3_000
    }
}
