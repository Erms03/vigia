package app.vigia.engine.core.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class IncidentRecord(
    val startedAt: Long,
    val endedAt: Long,
    val kind: String,
    val acknowledged: Boolean,
)

/** Últimas caídas registradas, guardadas en el teléfono. */
class HistoryStore(context: Context) {
    private val prefs = context.getSharedPreferences("vigia_history", Context.MODE_PRIVATE)
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<IncidentRecord>> = _items.asStateFlow()

    fun add(record: IncidentRecord) {
        val list = (listOf(record) + _items.value).take(MAX)
        _items.value = list
        prefs.edit().putString(KEY, list.joinToString("\n") {
            "${it.startedAt}|${it.endedAt}|${it.kind}|${it.acknowledged}"
        }).apply()
    }

    private fun load(): List<IncidentRecord> =
        prefs.getString(KEY, "").orEmpty().lines().mapNotNull { line ->
            val p = line.split("|")
            if (p.size != 4) null
            else runCatching {
                IncidentRecord(p[0].toLong(), p[1].toLong(), p[2], p[3].toBoolean())
            }.getOrNull()
        }

    private companion object {
        const val KEY = "items"
        const val MAX = 30
    }
}
