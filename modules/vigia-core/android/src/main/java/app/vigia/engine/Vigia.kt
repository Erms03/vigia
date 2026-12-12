package app.vigia.engine

import android.content.Context
import app.vigia.engine.alarm.AlarmCoordinator
import app.vigia.engine.alarm.AlarmNotifier
import app.vigia.engine.alarm.SirenPlayer
import app.vigia.engine.connectivity.ConnectivityMonitor
import app.vigia.engine.core.events.EventBus
import app.vigia.engine.core.settings.HistoryStore
import app.vigia.engine.core.settings.SettingsStore
import app.vigia.engine.peers.PeerLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Punto único donde se arman los módulos. Para agregar un módulo nuevo:
 * créalo aquí con el [bus] y haz que publique o escuche [app.vigia.core.events.SystemEvent].
 */
object Vigia {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var bus: EventBus; private set
    lateinit var settings: SettingsStore; private set
    lateinit var history: HistoryStore; private set
    lateinit var notifier: AlarmNotifier; private set
    lateinit var monitor: ConnectivityMonitor; private set
    lateinit var peers: PeerLink; private set
    lateinit var coordinator: AlarmCoordinator; private set

    /** Idempotente: la llaman el módulo JS, el servicio y los receptores, quien llegue primero. */
    @Synchronized
    fun ensureInit(context: Context) {
        val app = context.applicationContext
        if (::bus.isInitialized) return
        bus = EventBus()
        settings = SettingsStore(app)
        history = HistoryStore(app)
        notifier = AlarmNotifier(app).also { it.createChannels() }
        monitor = ConnectivityMonitor(app, bus, scope) { settings.current.sensitivity }
        peers = PeerLink(app, bus, settings.deviceId, scope)
        coordinator = AlarmCoordinator(
            bus = bus,
            settings = settings,
            history = history,
            siren = SirenPlayer(app),
            notifier = notifier,
            netState = monitor.state,
            scope = scope,
        )
        coordinator.onLocalAck = peers::sendAck
    }
}
