package studio.kinson.framepick.data

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class Quality(private val titleId: Int, val pixels: Int, private val descId: Int) {
    AUTO(R.string.best, 0, R.string.quality_auto),
    FULL(R.string.q_full, 1080, R.string.quality_full),
    HD(R.string.q_hd, 720, R.string.quality_hd),
    SD(R.string.q_sd, 480, R.string.quality_sd);
    val title get() = tr(titleId)
    val desc get() = tr(descId)
}
enum class Folder(private val titleId: Int, val path: String) {
    MOVIES(R.string.gallery, "Movies/拾帧"),
    DOWNLOADS(R.string.downloads_folder, "Download/拾帧");
    val title get() = tr(titleId)
}
enum class ThemeMode(private val titleId: Int) {
    AUTO(R.string.system_default), LIGHT(R.string.light), DARK(R.string.dark);
    val title get() = tr(titleId)
}
data class Options(
    val quality: Quality = Quality.AUTO,
    val folder: Folder = Folder.MOVIES,
    val mode: ThemeMode = ThemeMode.AUTO,
    val wifiOnly: Boolean = false,
    val keepHistory: Boolean = true,
    val solidControls: Boolean = false
)
enum class Stage(private val titleId: Int) {
    WAIT(R.string.queued), PREPARE(R.string.preparing), RESOLVE(R.string.resolving), ALTERNATE(R.string.yt_alternate), TRANSFER(R.string.transferring), REPAIR(R.string.processing),
    MERGE(R.string.merging), VALIDATE(R.string.verifying), SCAN(R.string.scanning), PUBLISH(R.string.saving),
    SAVED(R.string.saved), REVIEW(R.string.needs_selection), FAILED(R.string.failed), CANCELED(R.string.canceled);
    val title get() = tr(titleId)
    val running: Boolean get() = ordinal < SAVED.ordinal
}

data class Task(
    val id: String,
    val source: String,
    val key: String,
    val host: String,
    val quality: Quality,
    val folder: Folder,
    val created: Long = System.currentTimeMillis(),
    val title: String = "",
    val stage: Stage = Stage.WAIT,
    val percent: Int = 0,
    val size: Long = 0,
    val total: Long = 0,
    val rate: Long = 0,
    val height: Int = 0,
    val width: Int = 0,
    val duration: Long = 0,
    val uri: String = "",
    val name: String = "",
    val audio: Boolean = true,
    val cleanPolicy: Boolean = true,
    val inputUri: String = "",
    val regions: String = "",
    val count: Int = 0,
    val current: Int = 0,
    val photos: List<String> = emptyList(),
    val caption: String = "",
    val method: String = "fill",
    val outcome: String = "",
    val error: String = ""
) {
    val isAlbum get() = count > 0 || photos.isNotEmpty()
    val outputPath get() = if (isAlbum && folder == Folder.MOVIES) "Pictures/拾帧" else folder.path
    val platform get() = Platforms.byKey[key] ?: Platforms.web
    val localEdit get() = inputUri.isNotBlank() && regions.isNotBlank()
    val localImport get() = method == "import" && key == "youtube" && source.startsWith("content:")
    val youtubeHelp get() = stage == Stage.FAILED && key == "youtube" && !localImport && !localEdit
    val origin get() = if (localEdit) tr(R.string.local_repair) else if (key in setOf("web", "direct")) host.removePrefix("www.") else platform.title
    val label get() = title.ifBlank { if (key == "direct" || key == "web") origin else tr(R.string.video_from, origin) }
    val active get() = stage.running
    val canRetry get() = (stage in setOf(Stage.CANCELED, Stage.FAILED, Stage.REVIEW)) && source.isNotEmpty()
    val failure get() = reason(error, key)
    val timeLabel get() = SimpleDateFormat(tr(R.string.date_pattern), studio.kinson.framepick.AppLanguage.locale).format(Date(created))
    val statusLine get() = when (stage) {
        Stage.SAVED -> if(isAlbum) tr(R.string.photo_summary, photos.size, bytes(size)) else listOfNotNull(if (height > 0 && width > 0) "${width} × ${height}" else null,
            bytes(size), if (!audio) tr(R.string.no_audio) else null).joinToString("  ·  ")
        Stage.TRANSFER -> if(isAlbum) tr(R.string.saving_photo, current.coerceAtLeast(1), count) else listOfNotNull(if (total > 0) "${bytes(size)} / ${bytes(total)}" else bytes(size),
            if (rate > 0) "${bytes(rate)}/s" else null).joinToString("  ·  ")
        Stage.FAILED -> failure
        Stage.REVIEW -> tr(R.string.review_tip)
        Stage.CANCELED -> tr(R.string.retry_tip)
        else -> stage.title
    }
    fun encode(): JSONObject = JSONObject().apply {
        put("id", id); put("source", source); put("key", key); put("host", host)
        put("quality", quality.name); put("folder", folder.name); put("created", created)
        put("title", title); put("stage", stage.name); put("size", size); put("height", height)
        put("duration", duration); put("uri", uri); put("name", name); put("width", width)
        put("outcome",outcome); put("method",method); put("caption",caption); put("count",count)
        put("photos",JSONArray(photos))
        put("audio", audio); put("cleanPolicy", cleanPolicy); put("inputUri",inputUri); put("regions",regions); put("error", error)
    }
    companion object {
        fun fresh(link: VideoLink, options: Options) = Task(UUID.randomUUID().toString(),
            link.url, link.platform.key, link.host, options.quality, options.folder)
        fun decode(o: JSONObject): Task {
            val stage = Stage.valueOf(o.getString("stage"))
            return Task(
                id=o.getString("id"), source=o.getString("source"), key=o.getString("key"), host=o.getString("host"),
                quality=Quality.valueOf(o.getString("quality")), folder=Folder.valueOf(o.getString("folder")),
                created=o.getLong("created"), title=o.optString("title"), stage=stage, size=o.optLong("size"),
                percent=if (stage == Stage.SAVED) 100 else 0, height=o.optInt("height"), width=o.optInt("width"),
                duration=o.optLong("duration"), uri=o.optString("uri"), name=o.optString("name"),
                photos=o.optJSONArray("photos")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty(),
                caption=o.optString("caption"), outcome=o.optString("outcome"), method=o.optString("method","fill"), count=o.optInt("count"),
                audio=o.optBoolean("audio",true), cleanPolicy=o.optBoolean("cleanPolicy",false), inputUri=o.optString("inputUri"), regions=o.optString("regions"), error=o.optString("error")
            )
        }
    }
}

fun bytes(n: Long): String = when {
    n < 0 -> tr(R.string.unknown_size)
    n < 1024 -> "$n B"
    n < 1024L * 1024 -> "${(n + 512) / 1024} KB"
    n < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", n / 1048576.0)
    else -> String.format(Locale.US, "%.2f GB", n / 1073741824.0)
}
fun durationLabel(millis: Long): String {
    val sec = (millis / 1000).coerceAtLeast(0)
    return if (sec >= 3600) String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60)
    else String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
}
fun reason(reason: String, platform: String = "") = when (reason) {
    "album_invalid" -> tr(R.string.err_album)
    "scan_empty" -> tr(R.string.err_scan_empty)
    "scan_failed" -> tr(R.string.err_scan)
    "region" -> tr(R.string.err_region)
    "repair_failed" -> tr(R.string.err_repair)
    "watermark" -> tr(R.string.err_watermark)
    "excluded" -> tr(R.string.err_excluded)
    "network" -> tr(R.string.err_network)
    "wifi" -> tr(R.string.err_wifi)
    "offline" -> tr(R.string.err_offline)
    "private_net" -> tr(R.string.err_private)
    "verify" -> tr(if (platform == "youtube") R.string.yt_legacy else R.string.err_verify)
    "yt_login" -> tr(R.string.yt_login_required)
    "yt_bot" -> tr(R.string.yt_bot)
    "yt_age" -> tr(R.string.yt_age)
    "yt_private" -> tr(R.string.yt_private)
    "yt_unavailable" -> tr(R.string.yt_unavailable)
    "yt_format" -> tr(R.string.yt_format)
    "yt_runtime" -> tr(R.string.yt_runtime)
    "yt_secondary" -> tr(R.string.yt_secondary)
    "import_invalid" -> tr(R.string.import_invalid)
    "restricted" -> tr(R.string.err_restricted)
    "expired" -> tr(R.string.err_expired)
    "denied" -> tr(R.string.err_denied)
    "geo" -> tr(R.string.err_geo)
    "rate" -> tr(R.string.err_rate)
    "photo" -> tr(R.string.err_photo)
    "live" -> tr(R.string.err_live)
    "playlist" -> tr(R.string.err_playlist)
    "storage" -> tr(R.string.err_storage)
    "merge" -> tr(R.string.err_merge)
    "tls" -> tr(R.string.err_tls)
    "runtime" -> tr(R.string.err_runtime)
    "save" -> tr(R.string.err_save)
    "interrupted" -> tr(R.string.err_interrupted)
    "timeout" -> tr(R.string.err_timeout)
    "missing" -> tr(R.string.err_missing)
    "no_video" -> when (platform) {
        "youtube" -> tr(R.string.err_stream)
        else -> tr(R.string.err_video)
    }
    else -> if (Platforms.byKey[platform]?.route == Route.PAGE)
        tr(R.string.err_page)
    else tr(R.string.err_generic)
}

object Store {
    private lateinit var prefs: SharedPreferences
    private lateinit var pending: File
    const val REVIEW_INPUT = "framepick:pending"

    fun pendingFile(id: String): File {
        require(id.matches(Regex("[0-9a-fA-F-]{36}")))
        return File(pending, "$id.mp4")
    }
    private val _options = MutableStateFlow(Options())
    private val _tasks = MutableStateFlow<List<Task>>(emptyList())
    val options = _options.asStateFlow()
    val tasks = _tasks.asStateFlow()

    @Synchronized fun init(context: Context) {
        if (::prefs.isInitialized) return
        pending = File(context.cacheDir, "review").apply { mkdirs() }
        prefs = context.applicationContext.getSharedPreferences("local.v1", Context.MODE_PRIVATE)
        _options.value = Options(
            quality = Quality.entries.firstOrNull { it.name == prefs.getString("quality", "") } ?: Quality.AUTO,
            folder = Folder.entries.firstOrNull { it.name == prefs.getString("folder", "") } ?: Folder.MOVIES,
            mode = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", "") } ?: ThemeMode.AUTO,
            wifiOnly = prefs.getBoolean("wifi", false), keepHistory = prefs.getBoolean("history", true), solidControls = prefs.getBoolean("solid",false)
        )
        Diagnostics.init(prefs, _options.value.keepHistory)
        val json = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrElse { JSONArray() }
        _tasks.value = (0 until json.length()).mapNotNull { runCatching { Task.decode(json.getJSONObject(it)) }.getOrNull() }
            .map { if (it.active) it.copy(stage = Stage.FAILED, error = "interrupted").also { failed ->
                Diagnostics.record(failed, it.stage)
            } else it }
        val keep = _tasks.value.filter { it.stage == Stage.REVIEW || it.inputUri == REVIEW_INPUT }
            .map { it.id + ".mp4" }.toSet()
        pending.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
        persist()
    }

    @Synchronized fun configure(change: (Options) -> Options) {
        val value = change(_options.value)
        Diagnostics.history(value.keepHistory)
        _options.value = value
        prefs.edit().putString("quality", value.quality.name).putString("folder", value.folder.name)
            .putString("theme", value.mode.name).putBoolean("wifi", value.wifiOnly)
            .putBoolean("history", value.keepHistory).putBoolean("solid",value.solidControls).apply()
        persist()
    }

    @Synchronized fun add(task: Task): Boolean {
        if (_tasks.value.any { it.source == task.source && it.active }) return false
        Diagnostics.record(task)
        _tasks.value = listOf(task) + _tasks.value.filter { it.active || it.id != task.id }
        persist()
        return true
    }

    @Synchronized fun update(id: String, change: (Task) -> Task): Task? {
        val list = _tasks.value
        val old = list.find { it.id == id } ?: return null
        if (!old.active) return old
        val new = change(old)
        if (new.stage != old.stage) Diagnostics.record(new, old.stage)
        _tasks.value = list.map { if (it.id == id) new else it }
        if (old.stage != new.stage || old.title != new.title) persist()
        return new
    }

    @Synchronized fun cancel(id: String) {
        update(id) { if (it.stage != Stage.PUBLISH) it.copy(stage=Stage.CANCELED, rate=0) else it }
    }
    @Synchronized fun clear(id: String? = null) {
        _tasks.value.filter { !it.active && (id == null || it.id == id) &&
            (it.stage == Stage.REVIEW || it.inputUri == REVIEW_INPUT) }
            .forEach { pendingFile(it.id).delete() }
        _tasks.value = _tasks.value.filter { it.active || (id != null && it.id != id) }
        persist()
    }

    fun get(id: String) = _tasks.value.find { it.id == id }
    fun next() = _tasks.value.lastOrNull { it.stage == Stage.WAIT }
    private fun persist() {
        val data = JSONArray()
        if (_options.value.keepHistory) {
            var historyCount = 0
            _tasks.value.forEach { if (it.active || historyCount++ < 150) data.put(it.encode()) }
        }
        prefs.edit().putString("items", data.toString()).apply()
    }
}
