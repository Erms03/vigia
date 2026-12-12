package app.vigia

import android.app.Application
import app.vigia.alarm.AlarmCoordinator
import app.vigia.alarm.AlarmNotifier
import app.vigia.alarm.SirenPlayer
import app.vigia.connectivity.ConnectivityMonitor
import app.vigia.core.events.EventBus
import app.vigia.core.settings.HistoryStore
import app.vigia.core.settings.SettingsStore
import app.vigia.peers.PeerLink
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

    fun init(app: Application) {
        if (::bus.isInitialized) return
        bus = EventBus()
        settings = SettingsStore(app)
        history = HistoryStore(app)
        notifier = AlarmNotifier(app).also { it.createChannels() }
        monitor = ConnectivityMonitor(app, bus, scope)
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
