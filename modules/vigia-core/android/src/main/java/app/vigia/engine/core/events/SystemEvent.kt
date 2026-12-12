package app.vigia.engine.core.events

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class Severity { INFO, WARNING, CRITICAL }

/**
 * Contrato común de todo el sistema. Cualquier módulo (hoy: conexión y teléfonos vecinos;
 * mañana: sensores, detección de robo, etc.) publica eventos con esta forma y los demás
 * reaccionan sin conocerse entre sí.
 */
data class SystemEvent(
    val type: String,
    val severity: Severity,
    val source: String,
    val payload: Map<String, String> = emptyMap(),
    val at: Long = System.currentTimeMillis(),
)

object EventTypes {
    /** Hay red Wi-Fi pero no hay internet (antena robada o falla del proveedor). */
    const val INTERNET_LOST = "internet.lost"

    /** Se perdió la red por completo (router apagado, sin luz o fuera de alcance). */
    const val NETWORK_LOST = "network.lost"

    /** Volvió internet. */
    const val INTERNET_RESTORED = "internet.restored"

    /** Alguien de la casa pulsó "Lo vi" en otro teléfono. */
    const val PEER_ACK = "peer.ack"
}

/** Bus de eventos interno. Seguro para publicar desde cualquier hilo. */
class EventBus {
    private val _events = MutableSharedFlow<SystemEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<SystemEvent> = _events.asSharedFlow()

    fun publish(event: SystemEvent) {
        _events.tryEmit(event)
    }
}
