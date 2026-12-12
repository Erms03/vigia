package app.vigia.engine.peers

import android.content.Context
import android.net.wifi.WifiManager
import app.vigia.engine.core.events.EventBus
import app.vigia.engine.core.events.EventTypes
import app.vigia.engine.core.events.Severity
import app.vigia.engine.core.events.SystemEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress

/**
 * Comunicación directa entre los teléfonos de la casa por el Wi-Fi local (UDP broadcast).
 * No necesita internet ni servidor. Si el router está apagado simplemente no llega
 * y cada teléfono se silencia por su cuenta.
 *
 * Formato del mensaje: VIGIA1|ack|<deviceId>|<sentAtMillis>
 */
class PeerLink(
    context: Context,
    private val bus: EventBus,
    private val deviceId: String,
    private val scope: CoroutineScope,
) {
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    private var multicastLock: WifiManager.MulticastLock? = null
    @Volatile private var socket: DatagramSocket? = null
    private var job: Job? = null

    fun start() {
        if (job != null) return
        multicastLock = wifi.createMulticastLock("vigia-peers").apply {
            setReferenceCounted(false)
            acquire()
        }
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    DatagramSocket(null).use { s ->
                        s.reuseAddress = true
                        s.broadcast = true
                        s.bind(InetSocketAddress(PORT))
                        socket = s
                        val buf = ByteArray(256)
                        while (isActive) {
                            val packet = DatagramPacket(buf, buf.size)
                            s.receive(packet)
                            handle(String(packet.data, 0, packet.length, Charsets.UTF_8))
                        }
                    }
                } catch (e: Exception) {
                    if (!isActive) break
                    delay(3_000) // Red caída o socket cerrado: reintentar.
                } finally {
                    socket = null
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        socket?.close()
        runCatching { multicastLock?.release() }
        multicastLock = null
    }

    fun sendAck(sentAt: Long) {
        val data = "$PREFIX|ack|$deviceId|$sentAt".toByteArray(Charsets.UTF_8)
        scope.launch(Dispatchers.IO) {
            repeat(3) { // UDP puede perder paquetes: se envía varias veces.
                runCatching {
                    DatagramSocket().use { s ->
                        s.broadcast = true
                        s.send(DatagramPacket(data, data.size, InetAddress.getByName("255.255.255.255"), PORT))
                    }
                }
                delay(300)
            }
        }
    }

    private fun handle(message: String) {
        val p = message.split("|")
        if (p.size != 4 || p[0] != PREFIX || p[2] == deviceId) return
        when (p[1]) {
            "ack" -> bus.publish(
                SystemEvent(EventTypes.PEER_ACK, Severity.INFO, "peer:${p[2]}", mapOf("sentAt" to p[3])),
            )
        }
    }

    private companion object {
        const val PORT = 47474
        const val PREFIX = "VIGIA1"
    }
}
