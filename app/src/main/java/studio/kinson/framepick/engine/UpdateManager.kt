package studio.kinson.framepick.engine

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import studio.kinson.framepick.BuildConfig
import studio.kinson.framepick.engine.GitHubUpdates.Release
import java.io.File

/** One transfer per activity, shared across sheet dismissals and configuration changes. */
internal class UpdateManager(app: Application) : AndroidViewModel(app) {
    enum class Phase { IDLE, CHECKING, AVAILABLE, DOWNLOADING, VERIFYING, READY, FAILED }
    data class State(
        val phase: Phase = Phase.IDLE,
        val release: Release? = null,
        val message: String = "",
        val received: Long = 0,
        val total: Long = 0
    ) {
        val percent get() = if (total > 0) (received * 100 / total).coerceIn(0, 100).toInt() else 0
    }

    private val directory = File(app.filesDir, "updates")
    private val metadata = File(directory, "pending.json")
    val apk = File(directory, "ready/FramePick.apk")
    private val mutable = MutableStateFlow(State())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    private suspend fun cached(): Release? {
        if (!metadata.isFile || !apk.isFile) return null
        return try {
            val data = JSONObject(metadata.readText())
            val release = GitHubUpdates.release(data.getString("tag"), BuildConfig.VERSION_NAME)
                ?.takeIf { it.newer } ?: return null
            val pending = release.copy(bytes = data.getLong("size"),
                digest = data.optString("digest").ifBlank { null })
            UpdatePackage.verify(getApplication(), pending, apk)
            pending
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { null }
    }

    fun check(force: Boolean = false) {
        if (job?.isActive == true || (!force && state.value.phase == Phase.READY && apk.isFile)) return
        mutable.value = State(Phase.CHECKING)
        job = viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val local = cached()
                if (local == null) {
                    metadata.delete()
                    apk.delete()
                }
                local
            }
            if (saved != null && !force) {
                mutable.value = State(Phase.READY, saved)
                return@launch
            }
            val response = GitHubUpdates.check()
            if (saved != null && (response !is Release ||
                GitHubUpdates.release(response.tag, saved.version)?.newer != true)) {
                mutable.value = State(Phase.READY, saved)
                return@launch
            }
            mutable.value = if (response is Release) State(Phase.AVAILABLE, response)
                else State(Phase.FAILED, message = when (response) {
                    GitHubUpdates.Failure.NO_RELEASE -> tr(R.string.no_release)
                    GitHubUpdates.Failure.RATE_LIMIT -> tr(R.string.update_rate)
                    GitHubUpdates.Failure.INVALID -> tr(R.string.update_invalid)
                    else -> tr(R.string.update_network)
                })
        }
    }

    fun cancel() {
        if (state.value.phase != Phase.DOWNLOADING) return
        job?.cancel()
        job = null
        mutable.value = State(Phase.AVAILABLE, state.value.release)
    }

    fun download() {
        val release = state.value.release ?: return
        if (!release.newer || release.apk == null || job?.isActive == true) return
        mutable.value = State(Phase.DOWNLOADING, release, total = release.bytes)
        job = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    apk.parentFile!!.mkdirs()
                    val partial = File.createTempFile("framepick-", ".apk", directory)
                    try {
                        UpdatePackage.fetch(getApplication(), release, partial) { received, total ->
                            withContext(Dispatchers.Main.immediate) {
                                mutable.value = State(Phase.DOWNLOADING, release,
                                    received = received, total = total)
                            }
                        }
                        withContext(Dispatchers.Main.immediate) {
                            mutable.value = State(Phase.VERIFYING, release)
                        }
                        UpdatePackage.verify(getApplication(), release, partial)
                        ensureActive()
                        if (!partial.renameTo(apk)) throw UpdateError(tr(R.string.apk_save_error))
                        metadata.writeText(JSONObject().put("tag", release.tag).put("size", apk.length())
                            .put("digest", release.digest.orEmpty()).toString())
                    } finally {
                        partial.delete()
                    }
                }
                mutable.value = State(Phase.READY, release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val detail = (e as? UpdateError)?.detail ?: if (e.message?.contains("ENOSPC") == true)
                    tr(R.string.apk_space) else tr(R.string.apk_network)
                mutable.value = State(Phase.FAILED, release, message = detail)
            }
        }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // An interrupted previous process may have left a partial APK.
            directory.listFiles()?.filter { it.name.startsWith("framepick-") && it.name.endsWith(".apk") }
                ?.forEach { it.delete() }
            if (metadata.isFile) {
                val tag = runCatching { JSONObject(metadata.readText()).getString("tag") }.getOrNull()
                if (tag == null || GitHubUpdates.release(tag, BuildConfig.VERSION_NAME)?.newer != true) {
                    apk.delete()
                    metadata.delete()
                }
            }
        }
    }
}
