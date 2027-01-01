package studio.kinson.framepick.engine

import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import studio.kinson.framepick.BuildConfig

/** Public releases only. No account, device identifiers, or media links are needed. */
internal object GitHubUpdates {
    private const val repo = "kinsonstudio/shizheng"
    const val project = "https://github.com/$repo"
    const val releases = "$project/releases"
    private const val api = "https://api.github.com/repos/$repo/releases/latest"
    private const val maxResponse = 512 * 1024
    private val tagPattern = Regex("""[vV]?(\d{1,9})\.(\d{1,9})\.(\d{1,9})""")
    private val apkName = Regex("""[A-Za-z0-9][A-Za-z0-9._-]{0,160}\.apk""", RegexOption.IGNORE_CASE)

    sealed interface Result
    data class Release(val tag: String, val newer: Boolean, val notes: String = "",
                       val apk: String? = null, val bytes: Long = 0, val digest: String? = null) : Result {
        val page get() = "$releases/tag/$tag"
        val version get() = tag.drop(1).takeIf { tag.startsWith('v', true) } ?: tag
    }
    enum class Failure : Result { NO_RELEASE, RATE_LIMIT, UNAVAILABLE, INVALID }

    private fun versionParts(tag: String) =
        tagPattern.matchEntire(tag)?.destructured?.toList()?.map(String::toInt)

    internal fun release(tag: String, installed: String): Release? {
        val remote = versionParts(tag) ?: return null
        val current = versionParts(installed) ?: return null
        val diff = remote.indices.firstOrNull { remote[it] != current[it] }
        return Release(tag, diff != null && remote[diff] > current[diff])
    }

    internal fun parse(json: JSONObject, installed: String): Result {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) return Failure.NO_RELEASE
        val release = release(json.optString("tag_name"), installed) ?: return Failure.INVALID
        val assets = json.optJSONArray("assets")
        val candidates = (0 until (assets?.length() ?: 0)).mapNotNull { i ->
            val asset = assets?.optJSONObject(i) ?: return@mapNotNull null
            val name = asset.optString("name")
            val download = "$releases/download/${release.tag}/$name"
            val size = asset.optLong("size")
            if (!apkName.matches(name) || asset.optString("state") != "uploaded" || size <= 0 ||
                asset.optString("browser_download_url") != download) return@mapNotNull null
            val priority = when (name.lowercase()) {
                "shizheng-${release.tag.lowercase()}-arm64-v8a.apk" -> 0
                "shizheng-${release.tag.lowercase()}-universal.apk" -> 1
                else -> return@mapNotNull null
            }
            Triple(priority, download, asset)
        }
        val asset = candidates.minByOrNull { it.first }
        val notes = json.optString("body", "").take(12000)
        val digest = asset?.third?.optString("digest", "")?.takeUnless { it.isEmpty() || it == "null" }
        if (digest != null && !digest.matches(Regex("sha256:[0-9a-fA-F]{64}"))) return Failure.INVALID
        return release.copy(notes = notes, apk = asset?.second, bytes = asset?.third?.optLong("size") ?: 0,
            digest = digest?.substringAfter(':')?.lowercase())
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

    private fun connect(url: String): HttpsURLConnection =
        (URL(url).openConnection() as HttpsURLConnection).apply {
            instanceFollowRedirects = false
            useCaches = false
            connectTimeout = 6500
            readTimeout = 8000
            setRequestProperty("User-Agent", "FramePick-Android/${BuildConfig.VERSION_NAME}")
            if (url == api) setRequestProperty("Accept", "application/vnd.github+json")
        }

    private fun getLatest(): Result {
        val connection = connect(api)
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
                    parse(JSONObject(bytes), BuildConfig.VERSION_NAME)
                }
                404 -> Failure.NO_RELEASE
                403, 429 -> Failure.RATE_LIMIT
                else -> Failure.UNAVAILABLE
            }
        } finally {
            connection.disconnect()
        }
    }

    // GitHub's /latest redirect can still identify the tag when the API is rate limited.
    private fun fromRedirect(): Release? {
        val connection = connect("$releases/latest")
        try {
            connection.requestMethod = "HEAD"
            if (connection.responseCode !in setOf(301, 302, 303, 307, 308)) return null
            val location = connection.getHeaderField("Location") ?: return null
            val prefix = "$releases/tag/"
            if (!location.startsWith(prefix)) return null
            val tag = location.removePrefix(prefix)
            return release(tag, BuildConfig.VERSION_NAME)?.copy(
                apk = "$releases/download/$tag/shizheng-$tag-arm64-v8a.apk")
        } finally {
            connection.disconnect()
        }
    }

    suspend fun check(): Result = withContext(Dispatchers.IO) {
        val primary = try {
            getLatest()
        } catch (_: IOException) {
            Failure.UNAVAILABLE
        } catch (_: org.json.JSONException) {
            Failure.INVALID
        }
        if (primary is Release || primary == Failure.INVALID) return@withContext primary
        ensureActive()
        try { fromRedirect() ?: primary } catch (_: IOException) { primary }
    }
}
