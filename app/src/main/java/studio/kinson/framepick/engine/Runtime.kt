package studio.kinson.framepick.engine

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import android.content.Context
import android.os.SystemClock
import android.system.Os
import android.util.Log
import kotlinx.coroutines.*
import org.json.JSONObject
import studio.kinson.framepick.BuildConfig
import studio.kinson.framepick.data.Stage
import studio.kinson.framepick.data.Store
import studio.kinson.framepick.data.Task
import java.io.File
import java.util.zip.ZipFile
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class TransferError(val code: String) : Exception(code)

data class ResultFile(
    val file: File,
    val width: Int,
    val height: Int,
    val duration: Long,
    val audio: Boolean,
    val photos: List<File> = emptyList(),
    val caption: String = "",
    val outcome: String = "",
    val needsRepair: Boolean = false
)

/** Install read-only, APK-bundled components into the app's private data directory. */
internal object NativeRuntime {
    private val modules = listOf("bridge.py", "pages.py", "clean.py", "repair.py", "album.py", "ytdlp.whl", "ejs.whl")

    @Suppress("DEPRECATION")
    @Synchronized
    fun prepare(context: Context): File {
        val dir = File(context.noBackupFilesDir, "video-runtime")
        val lib = File(context.applicationInfo.nativeLibraryDir)
        val build = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime.toString()
        val stamp = File(dir, "ready")
        if (stamp.isFile && stamp.readText() == build && modules.all { File(dir, it).exists() }) return dir
        val fresh = File(dir.parentFile, "video-preparing")
        fresh.deleteRecursively()
        if (context.filesDir.usableSpace < 190L * 1024 * 1024) throw TransferError("storage")
        fresh.mkdirs()
        try {
            listOf("python", "ffmpeg").forEach { key ->
                unpack(File(lib, "lib$key.zip.so"), File(fresh, key))
            }
            for (name in modules) {
                context.assets.open("engine/$name").use { input ->
                    val target = File(fresh, name)
                    target.outputStream().use { input.copyTo(it) }
                    target.setReadOnly()
                }
            }
            File(fresh, "ready").writeText(build)
            dir.deleteRecursively()
            check(fresh.renameTo(dir))
        } catch (e: Exception) {
            fresh.deleteRecursively()
            if (BuildConfig.DEBUG) Log.e("FrameRuntime", "Native asset unpack failed", e)
            throw TransferError(if (e.message?.contains("ENOSPC") == true) "storage" else "runtime")
        }
        return dir
    }

    private fun unpack(archive: File, dest: File) {
        val root = dest.canonicalPath + File.separator
        ZipFile(archive).use { zip ->
            val links = zip.getInputStream(zip.getEntry("framepick.links")).bufferedReader().use { it.readLines().toSet() }
            val pending = mutableListOf<Pair<File, String>>()
            for (entry in zip.entries()) {
                if (entry.name == "framepick.links" || entry.isDirectory) continue
                val target = File(dest, entry.name)
                check(target.canonicalPath.startsWith(root))
                target.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    if (entry.name in links) {
                        val name = input.bufferedReader().readText()
                        check(name.isNotBlank() && !name.startsWith('/') && ".." !in name)
                        pending.add(target to name)
                    } else target.outputStream().buffered().use { input.copyTo(it) }
                }
            }
            pending.forEach { (target, name) -> Os.symlink(name, target.path) }
        }
    }

    fun launch(context: Context, dir: File, job: File): Process {
        val lib = File(context.applicationInfo.nativeLibraryDir)
        val home = File(dir, "python/usr")
        return ProcessBuilder(
            File(lib, "libpython.so").path, "-B", "-S", "-u", "-s", File(dir, "bridge.py").path
        ).directory(job).redirectErrorStream(true).apply {
            environment().apply {
                remove("PYTHONPATH")
                remove("PYTHONSTARTUP")
                put("PYTHONHOME", home.path)
                put("PYTHONUTF8", "1")
                put("PYTHONNOUSERSITE", "1")
                put("PYTHONSAFEPATH", "1")
                put("HOME", job.path)
                put("TMPDIR", job.path)
                put("LD_LIBRARY_PATH", "${home.path}/lib:${dir.path}/ffmpeg/usr/lib")
                put("SSL_CERT_FILE", File(home, "etc/tls/cert.pem").path)
                put("FP_FFMPEG", File(lib, "libffmpeg.so").path)
                put("FP_FFPROBE", File(lib, "libffprobe.so").path)
                put("FP_QJS", File(lib, "libqjs.so").path)
            }
        }.start()
    }
}

/** The worker only sees one validated link. No clipboard, credentials or platform logs leave the app. */
internal object Engine {
    suspend fun run(context: Context, task: Task, directory: File, inspect: Boolean = false,
                    onUpdate: (Task) -> Unit = {}): ResultFile? = withContext(Dispatchers.IO) {
        val runtime = NativeRuntime.prepare(context)
        val localAuto=task.localEdit && task.method=="auto"
        suspend fun findMarks(file: File): String {
            fun report(progress:Int){
                Store.update(task.id) { it.copy(stage=Stage.SCAN,percent=progress,rate=0) }?.let(onUpdate)
            }
            report(1)
            return MarkReader.scan(file) { n ->
                if(Store.get(task.id)?.active!=true) throw TransferError("interrupted")
                report(n)
            }
        }
        ensureActive()
        if (!inspect && Store.get(task.id)?.active != true) throw TransferError("interrupted")
        directory.mkdirs()
        if (task.localEdit) {
            val uri = android.net.Uri.parse(task.inputUri)
            val source = File(directory, "local.media")
            val stream = try {
                when {
                    task.inputUri == Store.REVIEW_INPUT -> Store.pendingFile(task.id).inputStream()
                    uri.scheme == "content" && !uri.authority.isNullOrBlank() -> context.contentResolver.openInputStream(uri)
                    else -> null
                }
            }
                catch (_: Exception) { throw TransferError("missing") }
            stream?.use { input ->
                source.outputStream().buffered().use { out ->
                    val buffer = ByteArray(262144)
                    while (true) {
                        ensureActive()
                        if (Store.get(task.id)?.active != true) throw TransferError("interrupted")
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer,0,n)
                    }
                }
            } ?: throw TransferError("missing")
        }
        if(localAuto) {
            val boxes=findMarks(File(directory,"local.media"))
            if(boxes=="[]") throw TransferError("scan_empty")
            return@withContext execute(context,task,directory,runtime,false,boxes,onUpdate)?.copy(outcome=tr(R.string.cleaned))
        }
        val result=execute(context,task,directory,runtime,inspect,task.regions,onUpdate) ?: return@withContext null
        if(task.localEdit) return@withContext result.copy(outcome=if(task.method=="trim") tr(R.string.cropped) else tr(R.string.filled))
        if(result.photos.isNotEmpty()) return@withContext processPhotos(result,task,onUpdate)
        if(task.key !in setOf("douyin","tiktok","kuaishou","kwai")) return@withContext result
        val boxes=try { findMarks(result.file) } catch (e: TransferError) {
            if (e.code == "scan_failed" && task.key == "douyin") return@withContext result.copy(needsRepair=true)
            throw e
        }
        if (boxes=="[]" && result.needsRepair) return@withContext result
        if(boxes=="[]") return@withContext result.copy(outcome=tr(R.string.clean_sample))
        if(!result.file.renameTo(File(directory,"local.media"))) throw TransferError("storage")
        val repaired=execute(context,task,directory,runtime,false,boxes,onUpdate) ?: throw TransferError("repair_failed")
        if(result.audio && !repaired.audio) throw TransferError("repair_failed")
        if (task.key == "douyin" && findMarks(repaired.file) != "[]")
            return@withContext repaired.copy(needsRepair=true)
        repaired.copy(outcome=tr(R.string.cleaned))
    }

    private suspend fun execute(context: Context, task: Task, directory:File, runtime: File,
                                inspect:Boolean, regions:String, onUpdate:(Task)->Unit):ResultFile?=coroutineScope {
        val process = try { NativeRuntime.launch(context, runtime, directory) } catch (_: Exception) {
            throw TransferError("runtime")
        }
        val result = AtomicReference<ResultFile?>(null)
        val failure = AtomicReference<String?>(null)
        var inspected = false
        val lastEvent = AtomicLong(SystemClock.elapsedRealtime())
        fun change(transform: (Task) -> Task) {
            Store.update(task.id, transform)?.let(onUpdate)
        }
        try {
            process.outputStream.bufferedWriter().use { writer ->
                val job = JSONObject().put("url", task.source).put("site", task.key)
                    .put("quality", task.quality.pixels).put("inspect", inspect)
                    .put("localRepair", task.key == "douyin" && !task.localEdit)
                if (regions.isNotBlank()) job.put("regions", org.json.JSONArray(regions)).put("method",task.method)
                writer.write(job.toString())
                writer.newLine()
            }
            val reader = async(Dispatchers.IO) {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        val obj = if (line.startsWith('{')) runCatching { JSONObject(line) }.getOrNull() else null
                        if (obj == null) {
                            if (BuildConfig.DEBUG && "http" !in line.lowercase()) {
                                Log.w("FrameRuntime", line.take(200))
                            }
                            return@forEach
                        }
                        lastEvent.set(SystemClock.elapsedRealtime())
                        when (obj.optString("kind")) {
                            "resolving" -> change { it.copy(stage=Stage.RESOLVE) }
                            "meta" -> change {
                                it.copy(title=obj.optString("title").take(120), total=obj.optLong("total"),
                                    height=obj.optInt("height"), count=obj.optInt("count"),stage=Stage.TRANSFER)
                            }
                            "progress" -> change {
                                it.copy(stage=Stage.TRANSFER,current=obj.optInt("current"), percent=obj.optInt("percent").coerceIn(0,95),
                                    size=obj.optLong("size"), total=obj.optLong("total"), rate=obj.optLong("rate"))
                            }
                            "repair" -> change { it.copy(stage=Stage.REPAIR, percent=obj.optInt("percent").coerceIn(1,95), rate=0) }
                            "merge" -> change { it.copy(stage=Stage.MERGE, percent=96, rate=0) }
                            "validate" -> change { it.copy(stage=Stage.VALIDATE, percent=97, rate=0) }
                            "done", "staged" -> {
                                val needsRepair = obj.optString("kind") == "staged"
                                if (needsRepair && (task.key != "douyin" || task.localEdit || obj.has("photos")))
                                    throw TransferError("watermark")
                                val photos=obj.optJSONArray("photos")
                                if(photos!=null) {
                                    if(photos.length() !in 1..100) throw TransferError("album_invalid")
                                    val media=List(photos.length()) { n ->
                                        val f=File(directory,photos.getString(n))
                                        val stem="photo_"+(n+1).toString().padStart(3,'0')
                                        if(f.canonicalFile.parentFile!=directory.canonicalFile || f.nameWithoutExtension!=stem ||
                                            f.extension !in setOf("jpg","webp","png","gif") || !f.isFile || f.length()<128)
                                            throw TransferError("album_invalid")
                                        f
                                    }
                                    if(media.sumOf { it.length() }!=obj.getLong("size")) throw TransferError("album_invalid")
                                    result.set(ResultFile(media.first(),0,0,0L,false,media,obj.optString("caption")))
                                    return@forEach
                                }
                                val file = File(directory, obj.optString("file"))
                                if (file.canonicalFile.parentFile != directory.canonicalFile || !file.name.matches(Regex("clip[.][a-z0-9]{2,5}")) ||
                                    file.length() < 256 || file.length() != obj.optLong("size")) {
                                    failure.set("no_video")
                                } else result.set(ResultFile(file, obj.getInt("width"), obj.getInt("height"),
                                    obj.optLong("duration"), obj.optBoolean("audio",true), needsRepair=needsRepair))
                            }
                            "inspected" -> inspected = true
                            "error" -> {
                                failure.set(obj.optString("reason", "unsupported"))
                                if (BuildConfig.DEBUG) Log.d("FrameRuntime", "Worker status ${failure.get()} ${obj.optString("category")}")
                            }
                        }
                    }
                }
            }
            try {
                var lastCheck = 0L
                while (!reader.isCompleted || process.isAlive) {
                    if (!inspect && Store.get(task.id)?.active != true) throw TransferError("interrupted")
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastEvent.get() > 135_000) throw TransferError("timeout")
                    if (now - lastCheck > 1200 && !inspect && !task.localEdit && Store.options.value.wifiOnly) {
                        lastCheck = now
                        if (!isWifi(context)) throw TransferError("wifi")
                    }
                    delay(140)
                }
                reader.await()
                failure.get()?.let { throw TransferError(it) }
                if (process.waitFor() != 0) throw TransferError("runtime")
                if (inspect && inspected) null else result.get() ?: throw TransferError("runtime")
            } finally {
                if (process.isAlive) process.destroyForcibly()
                reader.cancel()
                runCatching { process.inputStream.close() }
            }
        } finally {
            if (process.isAlive) process.destroyForcibly()
        }
    }
}
