package studio.kinson.framepick.engine

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.*
import org.json.JSONObject
import studio.kinson.framepick.data.*
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** One extra metadata lookup, before transfer. Do not retry restricted or failing connections. */
internal object YouTubeFallback {
    private val eligible = setOf("yt_format", "yt_runtime", "no_video", "unsupported")
    fun target(task: Task, error: String): String? {
        if (task.key != "youtube" || task.localEdit || task.localImport ||
            task.stage != Stage.RESOLVE || error !in eligible) return null
        return Links.youtubeVideo(task.source)
    }

    suspend fun <T> resolve(
        current: () -> Task?, primary: suspend () -> T, secondary: suspend (String, String) -> T
    ): T {
        return try {
            primary()
        } catch (e: TransferError) {
            val url = current()?.let { target(it, e.code) } ?: throw e
            currentCoroutineContext().ensureActive()
            secondary(url, e.code)
        }
    }

    /** Compare the read-only installed CLI with the original asset from the signed APK. */
    private fun digest(stream: java.io.InputStream) = stream.use {
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        while (true) {
            val n = it.read(buffer)
            if (n < 0) break
            hash.update(buffer, 0, n)
        }
        hash.digest()
    }

    fun parse(text: String, url: String): JSONObject {
        if (text.length !in 1..1048576) throw TransferError("yt_secondary")
        val result = runCatching { JSONObject(text) }.getOrNull() ?: throw TransferError("yt_secondary")
        if (result.has("error")) throw TransferError(LogEntry.safeError(result.optString("error")))
        if (result.optString("id") != url.substringAfter("?v=") ||
            (result.optJSONArray("formats")?.length() ?: 0) !in 1..96) throw TransferError("yt_format")
        return result
    }

    suspend fun lookup(context: Context, task: Task, runtime: File, url: String, inspect: Boolean): JSONObject =
        coroutineScope {
            fun checkState() {
                ensureActive()
                if (!inspect && Store.get(task.id)?.active != true) throw TransferError("interrupted")
                if (!inspect && Store.options.value.wifiOnly && !isWifi(context)) throw TransferError("wifi")
            }
            checkState()
            val library = File(runtime,"newpipe.jar")
            val process = try {
                if (!library.isFile || library.canWrite() || library.canonicalFile.parentFile != runtime.canonicalFile ||
                    !MessageDigest.isEqual(digest(library.inputStream()), digest(context.assets.open("engine/newpipe.jar"))))
                    throw TransferError("yt_secondary")
                ProcessBuilder("/system/bin/app_process", "/system/bin", "xyz.kinsonstudio.resolver.PublicResolver")
                    .apply {
                        environment()["CLASSPATH"] = library.absolutePath
                        redirectError(ProcessBuilder.Redirect.to(File("/dev/null")))
                    }.start()
            } catch (_: IOException) {
                throw TransferError("yt_secondary")
            } catch (_: SecurityException) {
                throw TransferError("yt_secondary")
            }
            val start = SystemClock.elapsedRealtime()
            try {
                val answer = async(Dispatchers.IO) {
                    runCatching {
                        process.outputStream.bufferedWriter().use { it.write(url); it.newLine() }
                        process.inputStream.bufferedReader().use { input ->
                            val text = StringBuilder()
                            val chars = CharArray(8192)
                            while (true) {
                                val n = input.read(chars)
                                if (n < 0) break
                                if (text.length + n > 1048576) throw IOException()
                                text.append(chars,0,n)
                            }
                            text.toString().trim()
                        }
                    }.getOrNull()
                }
                while (process.isAlive || !answer.isCompleted) {
                    checkState()
                    if (SystemClock.elapsedRealtime() - start > 39000) throw TransferError("timeout")
                    delay(180)
                }
                checkState()
                if (process.waitFor() != 0) throw TransferError("yt_secondary")
                parse(answer.await() ?: throw TransferError("yt_secondary"),url)
            } finally {
                if (process.isAlive) process.destroyForcibly()
                runCatching { process.inputStream.close() }
            }
        }
}
