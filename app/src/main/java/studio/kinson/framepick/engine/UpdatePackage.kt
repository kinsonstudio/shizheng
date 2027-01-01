package studio.kinson.framepick.engine

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import studio.kinson.framepick.BuildConfig
import studio.kinson.framepick.data.Store
import java.io.File
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal class UpdateError(val detail: String) : IOException(detail)

/** Only a verified APK is moved to the FileProvider directory. Never expose a partial transfer. */
internal object UpdatePackage {
    private const val limit = 512L * 1024 * 1024
    private const val reserve = 16L * 1024 * 1024

    private fun connection(source: String): HttpsURLConnection {
        var url = URL(source)
        repeat(5) {
            val host = url.host.lowercase()
            if (url.protocol != "https" || url.port !in setOf(-1, 443) || url.userInfo != null ||
                (host != "github.com" && !host.endsWith(".githubusercontent.com")))
                throw UpdateError(tr(R.string.apk_url))
            val http = url.openConnection() as HttpsURLConnection
            try {
                http.instanceFollowRedirects = false
                http.connectTimeout = 12000
                http.readTimeout = 20000
                http.useCaches = false
                http.setRequestProperty("Accept-Encoding", "identity")
                http.setRequestProperty("User-Agent", "FramePick-Android/${BuildConfig.VERSION_NAME}")
                when (http.responseCode) {
                    200 -> return http
                    301, 302, 303, 307, 308 -> url = URL(url, http.getHeaderField("Location")
                        ?: throw IOException("Missing redirect"))
                    404 -> throw UpdateError(tr(R.string.apk_missing))
                    else -> throw IOException("HTTP ${http.responseCode}")
                }
            } catch (e: Exception) {
                http.disconnect()
                throw e
            }
            http.disconnect()
        }
        throw IOException("Too many redirects")
    }

    private fun checkWifi(context: Context) {
        if (Store.options.value.wifiOnly && !isWifi(context))
            throw UpdateError(tr(R.string.apk_wifi))
    }

    suspend fun fetch(context: Context, release: GitHubUpdates.Release, target: File,
                      progress: suspend (Long, Long) -> Unit) {
        checkWifi(context)
        val http = connection(requireNotNull(release.apk))
        try {
            val length = http.contentLengthLong
            val expected = if (release.bytes > 0) release.bytes else length
            if (expected > limit || (length > 0 && length != expected))
                throw UpdateError(tr(R.string.apk_length))
            if (target.parentFile!!.usableSpace < expected.coerceAtLeast(0L) + reserve)
                throw UpdateError(tr(R.string.apk_space))
            var count = 0L
            var last = 0L
            http.inputStream.use { input ->
                target.outputStream().buffered().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n == -1) break
                        count += n
                        if (count > limit || (expected > 0 && count > expected))
                            throw UpdateError(tr(R.string.apk_oversize))
                        output.write(buffer, 0, n)
                        val now = SystemClock.elapsedRealtime()
                        if (now - last > 250) {
                            last = now
                            checkWifi(context)
                            progress(count, expected)
                        }
                    }
                }
            }
            if (count == 0L || (expected > 0 && count != expected))
                throw UpdateError(tr(R.string.apk_partial))
            progress(count, count)
        } finally {
            http.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    suspend fun verify(context: Context, release: GitHubUpdates.Release, file: File) {
        if (!file.isFile || file.length() !in 1L..limit ||
            (release.bytes > 0 && release.bytes != file.length()))
            throw UpdateError(tr(R.string.apk_incomplete))
        release.digest?.let { expected ->
            val sha = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { src ->
                val buffer = ByteArray(128 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = src.read(buffer)
                    if (n < 0) break
                    sha.update(buffer, 0, n)
                }
            }
            if (sha.digest().joinToString("") { "%02x".format(it) } != expected)
                throw UpdateError(tr(R.string.apk_digest))
        }
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(context.packageName, flags)
        val archive = pm.getPackageArchiveInfo(file.path, flags)
            ?: throw UpdateError(tr(R.string.apk_unreadable))
        if (archive.packageName != context.packageName || archive.versionName != release.version ||
            archive.longVersionCode <= installed.longVersionCode)
            throw UpdateError(tr(R.string.apk_version))
        val signers = installed.signingInfo?.apkContentsSigners?.toSet()
        if (signers.isNullOrEmpty() || signers != archive.signingInfo?.apkContentsSigners?.toSet())
            throw UpdateError(tr(R.string.apk_signature))
    }
}
