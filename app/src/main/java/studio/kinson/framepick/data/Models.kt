package studio.kinson.framepick.data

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

enum class Quality(val title: String, val pixels: Int, val desc: String) {
    AUTO("最佳画质", 0, "自动选择可用的最高清晰度"),
    FULL("1080P", 1080, "优先选择全高清，兼顾画质和大小"),
    HD("720P", 720, "优先选择高清，节省流量"),
    SD("480P", 480, "优先选择较小的文件")
}
enum class Folder(val title: String, val path: String) {
    MOVIES("系统相册", "Movies/拾帧"),
    DOWNLOADS("下载文件夹", "Download/拾帧")
}
enum class ThemeMode(val title: String) {
    AUTO("跟随系统"), LIGHT("浅色模式"), DARK("深色模式")
}
data class Options(
    val quality: Quality = Quality.AUTO,
    val folder: Folder = Folder.MOVIES,
    val mode: ThemeMode = ThemeMode.AUTO,
    val wifiOnly: Boolean = false,
    val keepHistory: Boolean = true,
    val solidControls: Boolean = false
)
enum class Stage(val title: String) {
    WAIT("排队中"), PREPARE("准备下载组件"), RESOLVE("正在查找无水印源"), TRANSFER("下载中"), REPAIR("正在处理画面"),
    MERGE("正在合并音视频"), VALIDATE("正在校验文件"), SCAN("正在识别画面水印"), PUBLISH("正在保存"),
    SAVED("已保存"), REVIEW("待框选水印"), FAILED("下载失败"), CANCELED("已取消");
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
    val origin get() = if (localEdit) "本地去水印" else if (key in setOf("web", "direct")) host.removePrefix("www.") else platform.title
    val label get() = title.ifBlank { if (key == "direct" || key == "web") origin else "$origin 视频" }
    val active get() = stage.running
    val canRetry get() = (stage in setOf(Stage.CANCELED, Stage.FAILED, Stage.REVIEW)) && source.isNotEmpty()
    val failure get() = reason(error, key)
    val timeLabel get() = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(created))
    val statusLine get() = when (stage) {
        Stage.SAVED -> if(isAlbum) "${photos.size} 张图片  ·  ${bytes(size)}" else listOfNotNull(if (height > 0 && width > 0) "${width} × ${height}" else null,
            bytes(size), if (!audio) "无音轨" else null).joinToString("  ·  ")
        Stage.TRANSFER -> if(isAlbum) "正在保存第 ${current.coerceAtLeast(1)} / $count 张图片" else listOfNotNull(if (total > 0) "${bytes(size)} / ${bytes(total)}" else bytes(size),
            if (rate > 0) "${bytes(rate)}/s" else null).joinToString("  ·  ")
        Stage.FAILED -> failure
        Stage.REVIEW -> "没有自动定位到水印。视频已暂存，请框选或裁边后保存。"
        Stage.CANCELED -> "可重新下载"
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
    n < 0 -> "未知大小"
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
    "album_invalid" -> "图集有图片无法读取，未保存不完整的图集。请重新复制公开的图文链接。"
    "scan_empty" -> "未识别到抖音等平台角标。请在本地去水印中手动框选，或选用裁边。"
    "scan_failed" -> "未能完成画面识别，请使用本地框选处理。"
    "region" -> "选区太小或太大，请重新框选水印附近的小块区域。"
    "repair_failed" -> "画面处理失败，请检查原文件和剩余空间。"
    "watermark" -> "只找到了带水印的版本，已停止保存。请尝试发布者提供的原片链接。"
    "excluded" -> "本版暂不支持小红书，请使用其他平台的公开视频链接。"
    "network" -> "连接超时或网络不可用，请检查网络后重试。"
    "wifi" -> "已开启仅 Wi-Fi 下载。请连接 Wi-Fi，或在设置中关闭此选项后重试。"
    "offline" -> "当前没有网络连接，请联网后重试。"
    "private_net" -> "仅支持公开网络的视频地址。请检查链接或网络代理设置。"
    "verify" -> "平台要求登录或验证。请使用无需登录即可播放的公开分享链接。"
    "restricted" -> "内容受保护或平台限制下载，请使用平台提供的保存功能。"
    "expired" -> "链接已失效或作品不可见，请重新复制分享链接。"
    "denied" -> "平台拒绝了访问。请确认视频允许下载，或重新复制有效的公开链接。"
    "geo" -> "视频在当前地区不可用。"
    "rate" -> "平台访问次数受限，请稍后重试。"
    "photo" -> "这是图文作品，请粘贴视频作品的链接。"
    "live" -> "暂不支持直播，请使用已发布的视频或回放链接。"
    "playlist" -> "请进入单个视频的详情页，复制这一条视频的链接。"
    "storage" -> "手机空间不足。请为临时文件与成品留出足够的空间后重试。"
    "merge" -> "未能合并音视频，请换一种清晰度再试。"
    "tls" -> "无法验证站点证书，请检查手机时间与网络。"
    "runtime" -> "本机下载组件无法启动，请确认安装包完整且存储空间充足。"
    "save" -> "没有写入成功，请检查可用空间或在设置中切换保存位置。"
    "interrupted" -> "上次下载被系统中断，请重新下载。"
    "timeout" -> "长时间没有收到数据，请检查网络或重新复制链接。"
    "missing" -> "文件可能已被移动或删除，请重新下载。"
    "no_video" -> when (platform) {
        "youtube" -> "未取得公开可用的视频流。请检查网络，并确认视频无需登录或验证。"
        else -> "未找到有效的视频画面，请使用公开的单条视频链接。"
    }
    else -> if (Platforms.byKey[platform]?.route == Route.PAGE)
        "公开页面没有提供可保存的视频。可尝试平台自带的下载或视频直链。"
    else "未能识别视频。请确认链接可公开播放，或在平台内重新复制分享链接。"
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
        val json = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrElse { JSONArray() }
        _tasks.value = (0 until json.length()).mapNotNull { runCatching { Task.decode(json.getJSONObject(it)) }.getOrNull() }
            .map { if (it.active) it.copy(stage = Stage.FAILED, error = "interrupted") else it }
        val keep = _tasks.value.filter { it.stage == Stage.REVIEW || it.inputUri == REVIEW_INPUT }
            .map { it.id + ".mp4" }.toSet()
        pending.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
        persist()
    }

    @Synchronized fun configure(change: (Options) -> Options) {
        val value = change(_options.value)
        _options.value = value
        prefs.edit().putString("quality", value.quality.name).putString("folder", value.folder.name)
            .putString("theme", value.mode.name).putBoolean("wifi", value.wifiOnly)
            .putBoolean("history", value.keepHistory).putBoolean("solid",value.solidControls).apply()
        persist()
    }

    @Synchronized fun add(task: Task): Boolean {
        if (_tasks.value.any { it.source == task.source && it.active }) return false
        _tasks.value = listOf(task) + _tasks.value.filter { it.active || it.id != task.id }
        persist()
        return true
    }

    @Synchronized fun update(id: String, change: (Task) -> Task): Task? {
        val list = _tasks.value
        val old = list.find { it.id == id } ?: return null
        if (!old.active) return old
        val new = change(old)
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
