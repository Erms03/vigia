package app.vigia.engine

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.ActivityCompat
import app.vigia.engine.connectivity.ProbeTiming
import app.vigia.engine.core.settings.Mode
import app.vigia.engine.core.settings.Sensitivity
import app.vigia.engine.service.MonitorService
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch

/**
 * Puente entre el motor nativo (Kotlin) y la interfaz (React Native).
 * La lógica vive en Kotlin; JS solo muestra el estado y envía acciones.
 */
class VigiaCoreModule : Module() {
    /**
     * El estado se arma y se envía a JS desde un hilo secundario: incluye consultas al sistema
     * (permisos) que pueden tardar si Android está ocupado, y nunca deben bloquear el hilo principal.
     */
    private val eventScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile private var cachedPermissions: Map<String, Boolean>? = null
    @Volatile private var permissionsAt = 0L

    private val context: Context
        get() = appContext.reactContext?.applicationContext ?: throw Exceptions.ReactContextLost()

    override fun definition() = ModuleDefinition {
        Name("VigiaCore")

        Events("onStateChange")

        OnCreate {
            Vigia.ensureInit(context)
            eventScope.launch {
                combine(
                    Vigia.monitor.state,
                    Vigia.settings.state,
                    Vigia.coordinator.state,
                    Vigia.history.items,
                    Vigia.monitor.lastProbe,
                ) { _, _, _, _, _ -> Unit }
                    .conflate()
                    .collect { sendEvent("onStateChange", snapshot(refreshPermissions = false)) }
            }
        }

        OnDestroy {
            eventScope.cancel()
        }

        /** La llama JS al abrir la app y al volver a ella: ahí sí se releen los permisos. */
        Function("getState") { snapshot(refreshPermissions = true) }

        /** Arranca el servicio que vigila las 24 horas. */
        Function("start") { MonitorService.start(context) }

        Function("setArmed") { armed: Boolean -> onMain { setArmed(armed) } }
        Function("leaveHome") { onMain { leaveHome() } }
        Function("setMode") { mode: String -> onMain { setMode(Mode.valueOf(mode)) } }
        Function("setAlarmOnNetworkLoss") { enabled: Boolean -> onMain { setAlarmOnNetworkLoss(enabled) } }
        Function("setSensitivity") { value: String ->
            onMain { setSensitivity(Sensitivity.valueOf(value)) }
            Vigia.monitor.poke()
        }
        Function("acknowledge") { onMain { acknowledge() } }
        Function("snooze") { minutes: Double -> onMain { snooze((minutes * 60_000).toLong()) } }
        Function("cancelSnooze") { onMain { cancelSnooze() } }
        Function("testAlarm") { onMain { test() } }

        Function("requestNotificationPermission") {
            val activity = appContext.currentActivity
            if (Build.VERSION.SDK_INT >= 33 && activity != null) {
                ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4711)
            }
        }

        Function("openFullScreenSettings") {
            if (Build.VERSION.SDK_INT >= 34) {
                openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, withPackage = true)
            }
        }

        Function("requestIgnoreBatteryOptimizations") {
            runCatching { openSettings(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, withPackage = true) }
                .onFailure { openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, withPackage = false) }
        }
    }

    /** Las reglas de la alarma corren siempre en el hilo principal. */
    private fun onMain(action: app.vigia.engine.alarm.AlarmCoordinator.() -> Unit) {
        Vigia.ensureInit(context)
        Vigia.scope.launch { Vigia.coordinator.action() }
    }

    private fun openSettings(action: String, withPackage: Boolean) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (withPackage) intent.data = Uri.parse("package:${context.packageName}")
        context.startActivity(intent)
    }

    /** Permisos con caché: se releen si se pide o si pasaron más de [PERMISSIONS_TTL_MS]. */
    private fun permissions(ctx: Context, refresh: Boolean): Map<String, Boolean> {
        val cached = cachedPermissions
        val now = System.currentTimeMillis()
        if (!refresh && cached != null && now - permissionsAt < PERMISSIONS_TTL_MS) return cached
        val fresh = mapOf(
            "notifications" to (
                Build.VERSION.SDK_INT < 33 ||
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                ),
            "fullScreen" to (
                Build.VERSION.SDK_INT < 34 ||
                    ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
                ),
            "battery" to ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName),
        )
        cachedPermissions = fresh
        permissionsAt = now
        return fresh
    }

    private fun snapshot(refreshPermissions: Boolean): Map<String, Any?> {
        val ctx = context
        Vigia.ensureInit(ctx)
        val s = Vigia.settings.current
        val a = Vigia.coordinator.state.value
        return mapOf(
            "net" to Vigia.monitor.state.value.name,
            "settings" to mapOf(
                "armed" to s.armed,
                "mode" to s.mode.name,
                "alarmOnNetworkLoss" to s.alarmOnNetworkLoss,
                "rearmOnReconnect" to s.rearmOnReconnect,
                "sensitivity" to s.sensitivity.name,
            ),
            "probe" to Vigia.monitor.lastProbe.value.let { p ->
                val t = ProbeTiming.of(s.sensitivity)
                mapOf(
                    "at" to p.at.toDouble(),
                    "ok" to p.ok,
                    "latencyMs" to p.latencyMs?.toDouble(),
                    "intervalMs" to t.okIntervalMs.toDouble(),
                    // Peor caso desde el corte hasta que suena la alarma.
                    "worstCaseMs" to (
                        t.okIntervalMs + t.failuresToAlarm * t.timeoutMs + (t.failuresToAlarm - 1) * t.failIntervalMs
                        ).toDouble(),
                )
            },
            "alarm" to mapOf(
                "ringing" to a.ringing,
                "testing" to a.testing,
                "snoozedUntil" to a.snoozedUntil.toDouble(),
                "incident" to a.incident?.let {
                    mapOf(
                        "startedAt" to it.startedAt.toDouble(),
                        "kind" to it.kind,
                        "acknowledged" to it.acknowledged,
                    )
                },
            ),
            "history" to Vigia.history.items.value.map {
                mapOf(
                    "startedAt" to it.startedAt.toDouble(),
                    "endedAt" to it.endedAt.toDouble(),
                    "kind" to it.kind,
                    "acknowledged" to it.acknowledged,
                )
            },
            "permissions" to permissions(ctx, refreshPermissions),
        )
    }

    private companion object {
        const val PERMISSIONS_TTL_MS = 10_000L
    }
}
