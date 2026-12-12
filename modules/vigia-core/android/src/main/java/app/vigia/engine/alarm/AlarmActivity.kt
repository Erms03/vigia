package app.vigia.engine.alarm

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import app.vigia.engine.Vigia
import app.vigia.engine.core.events.EventTypes
import app.vigia.engine.core.settings.Mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Pantalla completa que aparece sobre la pantalla de bloqueo, como una llamada entrante.
 * Es nativa (no React Native) para que abra al instante aunque la app esté cerrada.
 */
class AlarmActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var title: TextView
    private lateinit var detail: TextView
    private lateinit var since: TextView
    private lateinit var snoozeLabel: TextView
    private lateinit var snoozeRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Vigia.ensureInit(this)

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

        setContentView(buildLayout())

        scope.launch {
            combine(Vigia.coordinator.state, Vigia.settings.state) { a, s -> a to s }.collect { (alarm, settings) ->
                if (!alarm.ringing) {
                    finish()
                    return@collect
                }
                val inc = alarm.incident
                title.text = if (alarm.testing) "PRUEBA DE ALARMA" else "SE PERDIÓ LA CONEXIÓN"
                detail.text = when {
                    alarm.testing -> "Así sonará cuando se caiga internet."
                    inc?.kind == EventTypes.NETWORK_LOST -> "Se perdió el Wi-Fi de la casa.\nRouter apagado o sin luz."
                    else -> "Hay Wi-Fi pero no hay internet.\nRevisa la antena."
                }
                since.text = inc?.let {
                    "Desde las " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.startedAt))
                } ?: ""
                val canSnooze = settings.mode == Mode.PERSONAL && !alarm.testing
                snoozeLabel.visibility = if (canSnooze) View.VISIBLE else View.GONE
                snoozeRow.visibility = if (canSnooze) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun buildLayout(): LinearLayout {
        val red = Color.parseColor("#B71C1C")
        val dp = resources.displayMetrics.density

        fun text(size: Float, bold: Boolean = false, alpha: Float = 1f) = TextView(this).apply {
            setTextColor(Color.WHITE)
            this.alpha = alpha
            textSize = size
            gravity = Gravity.CENTER
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

        fun rounded(fill: Int, stroke: Int? = null) = GradientDrawable().apply {
            cornerRadius = 48 * dp
            setColor(fill)
            stroke?.let { setStroke((2 * dp).toInt(), it) }
        }

        title = text(28f, bold = true)
        detail = text(18f)
        since = text(14f, alpha = 0.8f)
        snoozeLabel = text(14f).apply { text = "Posponer en este teléfono" }

        val ack = Button(this).apply {
            text = "LO VI"
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(red)
            background = rounded(Color.WHITE)
            setOnClickListener { Vigia.coordinator.acknowledge() }
        }

        snoozeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            listOf("15 min" to 15L, "1 h" to 60L, "8 h" to 480L).forEach { (label, minutes) ->
                addView(
                    Button(this@AlarmActivity).apply {
                        text = label
                        setTextColor(Color.WHITE)
                        background = rounded(Color.TRANSPARENT, Color.WHITE)
                        setOnClickListener { Vigia.coordinator.snooze(minutes * 60_000) }
                    },
                    LinearLayout.LayoutParams(0, (48 * dp).toInt(), 1f).apply {
                        marginStart = (4 * dp).toInt(); marginEnd = (4 * dp).toInt()
                    },
                )
            }
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(red)
            val pad = (24 * dp).toInt()
            setPadding(pad, pad, pad, pad)

            fun gap(h: Int) = addView(TextView(this@AlarmActivity), LinearLayout.LayoutParams(MATCH_PARENT, (h * dp).toInt()))

            addView(text(96f).apply { text = "⚠" })
            addView(title)
            gap(12)
            addView(detail)
            gap(8)
            addView(since)
            gap(40)
            addView(ack, LinearLayout.LayoutParams(MATCH_PARENT, (72 * dp).toInt()))
            gap(16)
            addView(snoozeLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            gap(8)
            addView(snoozeRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }
}
