package studio.kinson.framepick.data

import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import studio.kinson.framepick.BuildConfig
import studio.kinson.framepick.R
import studio.kinson.framepick.tr

/** Only fixed codes cross this boundary. No worker text, titles, links, paths or request data. */
internal data class LogEntry(
    val time: Long, val task: String, val site: String, val stage: Stage,
    val before: Stage?, val error: String, val skipped: Int
) {
    val failure get() = stage == Stage.FAILED
    val platform get() = if (site == "local") tr(R.string.device_video) else Platforms.byKey[site]?.title ?: tr(R.string.web)
    val description get() = when {
        stage == Stage.ALTERNATE && skipped == 0 -> tr(R.string.log_switch)
        stage == Stage.RESOLVE && site == "youtube" -> "yt-dlp · " + stage.title
        skipped > 0 -> tr(R.string.log_fallback, skipped)
        failure -> listOfNotNull(before?.title, reason(error, site)).joinToString(" · ")
        else -> stage.title
    }
    val label get() = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date(time))
    fun encode() = JSONObject().put("time",time).put("task",task).put("site",site)
        .put("stage",stage.name).put("before",before?.name).put("error",error).put("skipped",skipped)

    companion object {
        private val errors = setOf("album_invalid","scan_empty","scan_failed","region","repair_failed","watermark",
            "excluded","network","wifi","offline","private_net","verify","restricted","expired","denied","geo",
            "rate","photo","live","playlist","storage","merge","tls","runtime","save","interrupted","timeout",
            "missing","no_video","yt_bot","yt_login","yt_private","yt_age","yt_unavailable","yt_format","yt_runtime",
            "unsupported","import_invalid","yt_secondary")
        fun safeError(code: String) = code.takeIf { it in errors } ?: "unsupported"
        fun tag(id: String) = id.take(8).lowercase(Locale.ROOT).takeIf { it.matches(Regex("[0-9a-f]{8}")) }.orEmpty()
        private fun key(value: String) = value.takeIf { it == "local" || it in Platforms.byKey } ?: "web"
        fun from(task: Task, previous: Stage? = null, skipped: Int = 0) = LogEntry(
            System.currentTimeMillis(), tag(task.id), if (task.localEdit || task.localImport) "local" else key(task.key),
            task.stage, previous, if (task.stage == Stage.FAILED || task.stage == Stage.ALTERNATE) safeError(task.error) else "", skipped.coerceIn(0,5))
        fun read(o: JSONObject): LogEntry {
            val stage = Stage.valueOf(o.getString("stage"))
            return LogEntry(o.getLong("time"), tag(o.optString("task")), key(o.optString("site")), stage,
                Stage.entries.firstOrNull { it.name == o.optString("before") },
                if (stage == Stage.FAILED || stage == Stage.ALTERNATE) safeError(o.optString("error")) else "", o.optInt("skipped").coerceIn(0,5))
        }
    }
}

internal object Diagnostics {
    private const val KEY = "download.diagnostics.v1"
    const val LIMIT = 120
    private lateinit var prefs: SharedPreferences
    private var persistent = false
    private val data = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries = data.asStateFlow()

    @Synchronized fun init(storage: SharedPreferences, keep: Boolean) {
        prefs = storage
        persistent = keep
        if (!keep) { clear(); return }
        val rows = runCatching { JSONArray(prefs.getString(KEY, "[]")) }.getOrElse { JSONArray() }
        data.value = (0 until minOf(rows.length(), LIMIT)).mapNotNull {
            runCatching { LogEntry.read(rows.getJSONObject(it)) }.getOrNull()
        }
    }
    @Synchronized fun history(keep: Boolean) {
        if (persistent != keep) {
            clear()
            persistent = keep
        }
    }
    @Synchronized fun record(task: Task, previous: Stage? = null, skipped: Int = 0) {
        if (task.stage == previous && skipped == 0) return
        data.value = (listOf(LogEntry.from(task, previous, skipped)) + data.value).take(LIMIT)
        if (persistent) {
            val rows = JSONArray()
            data.value.forEach { rows.put(it.encode()) }
            prefs.edit().putString(KEY, rows.toString()).apply()
        }
    }
    @Synchronized fun clear() {
        data.value = emptyList()
        prefs.edit().remove(KEY).apply()
    }
    fun export(entries: List<LogEntry>) = buildString {
        appendLine("FramePick " + BuildConfig.VERSION_NAME)
        entries.forEach {
            append(it.label).append("  #").append(it.task).append("  ").append(it.site)
            append("  ").append(it.stage.name)
            if (it.error.isNotEmpty()) append("  ").append(it.error)
            append("  ").appendLine(it.description)
        }
    }.trimEnd()
}
