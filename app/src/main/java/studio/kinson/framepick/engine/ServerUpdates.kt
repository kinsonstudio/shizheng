package studio.kinson.framepick.engine

import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import studio.kinson.framepick.BuildConfig

/** Both the network response and saved pending updates must pass the same checks. */
internal object ServerUpdates {
    const val page = "https://kinsonstudio.xyz/shizheng/"
    const val api = page + "update.json"
    const val maxApk = 512L * 1024 * 1024
    private const val maxResponse = 64 * 1024
    private val versionPattern = Regex("""(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})""")
    private val shaPattern = Regex("[0-9a-fA-F]{64}")

    sealed interface Result
    data class Release(val version: String, val versionCode: Long, val newer: Boolean,
                       val bytes: Long, val digest: String, val notes: String) : Result {
        val apk get() = page + "shizheng-v$version-arm64-v8a.apk"

        fun toJson(): JSONObject = JSONObject()
            .put("packageName", BuildConfig.APPLICATION_ID)
            .put("versionName", version).put("versionCode", versionCode)
            .put("apkUrl", apk).put("size", bytes)
            .put("sha256", digest).put("notes", notes)
    }
    enum class Failure : Result { NO_RELEASE, RATE_LIMIT, UNAVAILABLE, INVALID }

    private fun versionParts(name: String) =
        versionPattern.matchEntire(name)?.destructured?.toList()?.map(String::toInt)

    private fun JSONObject.integer(key: String): Long? = when (val value = opt(key)) {
        is Int -> value.toLong()
        is Long -> value
        else -> null
    }

    fun parse(json: JSONObject, installed: String = BuildConfig.VERSION_NAME,
              installedCode: Long = BuildConfig.VERSION_CODE.toLong()): Result {
        if (json.opt("packageName") != BuildConfig.APPLICATION_ID) return Failure.INVALID
        val name = json.opt("versionName") as? String ?: return Failure.INVALID
        val remote = versionParts(name) ?: return Failure.INVALID
        val local = versionParts(installed) ?: return Failure.INVALID
        val code = json.integer("versionCode") ?: return Failure.INVALID
        val size = json.integer("size") ?: return Failure.INVALID
        val sha = json.opt("sha256") as? String ?: return Failure.INVALID
        if (code !in 1L..Int.MAX_VALUE.toLong() || size !in 1L..maxApk || !shaPattern.matches(sha))
            return Failure.INVALID
        val diff = remote.indices.firstOrNull { remote[it] != local[it] }
        val order = if (diff == null) 0 else remote[diff].compareTo(local[diff])
        if (order != code.compareTo(installedCode)) return Failure.INVALID
        val release = Release(name, code, order > 0, size, sha.lowercase(),
            (json.opt("notes") as? String).orEmpty().take(12000))
        // Only the canonical, versioned file on our own HTTPS origin is accepted.
        return if (json.opt("apkUrl") == release.apk) release else Failure.INVALID
    }

    fun notesFor(body: String, language: String): String {
        val heading = when (language) {
            "en" -> "English"
            "zh-Hant" -> "繁體中文"
            else -> "简体中文"
        }
        val sections = body.replace("\r", "").split(Regex("""(?m)^##\s+"""))
        val section = sections.firstOrNull { it.substringBefore('\n').trim() == heading }
            ?.substringAfter('\n', "") ?: body
        return section.lineSequence()
            .map { it.trim().removePrefix("## ").removePrefix("# ") }
            .filter { it.isNotEmpty() && !it.startsWith("SHA-256") }
            .take(6).joinToString("\n").take(480)
    }

    private fun connect(): HttpsURLConnection =
        (URL(api).openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 6500
            readTimeout = 8000
            setRequestProperty("User-Agent", "FramePick-Android/${BuildConfig.VERSION_NAME}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
        }

    private fun getLatest(): Result {
        val connection = connect()
        try {
            return when (connection.responseCode) {
                200 -> {
                    if (connection.contentLengthLong > maxResponse) return Failure.INVALID
                    val bytes = connection.inputStream.buffered().use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (output.size() + n > maxResponse) return Failure.INVALID
                            output.write(buffer, 0, n)
                        }
                        output.toString("UTF-8")
                    }
                    parse(JSONObject(bytes))
                }
                404 -> Failure.NO_RELEASE
                429 -> Failure.RATE_LIMIT
                else -> Failure.UNAVAILABLE
            }
        } finally {
            connection.disconnect()
        }
    }

    suspend fun check(): Result = withContext(Dispatchers.IO) {
        try {
            getLatest()
        } catch (_: IOException) {
            Failure.UNAVAILABLE
        } catch (_: org.json.JSONException) {
            Failure.INVALID
        }
    }
}
