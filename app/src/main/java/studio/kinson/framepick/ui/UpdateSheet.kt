package studio.kinson.framepick.ui

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.kinson.framepick.BuildConfig
import studio.kinson.framepick.data.bytes
import studio.kinson.framepick.engine.GitHubUpdates
import studio.kinson.framepick.engine.UpdateManager
import studio.kinson.framepick.engine.UpdateManager.Phase

@Composable
internal fun UpdateSheet(
    manager: UpdateManager, state: UpdateManager.State,
    install: () -> Unit, open: (String) -> Unit
) {
    LaunchedEffect(manager) {
        if (state.phase != Phase.DOWNLOADING && state.phase != Phase.VERIFYING) manager.check()
    }
    val release = state.release
    val phase = state.phase
    val checking = phase == Phase.CHECKING || phase == Phase.IDLE
    SheetBody(tr(R.string.check_updates)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(54)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(tr(R.string.app_name), color = ink, fontSize = 19.sp, fontWeight = bold)
                Text(tr(R.string.current_version, BuildConfig.VERSION_NAME), color = dim, fontSize = 14.sp)
            }
            if (checking || phase == Phase.VERIFYING) {
                CircularProgressIndicator(Modifier.size(26.dp), color = accent, strokeWidth = 2.dp)
            } else if (release != null && phase != Phase.FAILED) {
                Box(Modifier.size(36.dp).background(tinted, CircleShape), contentAlignment = Alignment.Center) {
                    Glyph(if (release.newer && phase != Phase.READY) G.Down else G.Check, accent, 21)
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 19.dp), color = dim.copy(.18f))
        val status = when (phase) {
            Phase.FAILED -> if (release == null) tr(R.string.check_failed) else tr(R.string.not_downloaded)
            Phase.READY -> tr(R.string.ready_version, release?.version)
            Phase.VERIFYING -> tr(R.string.apk_verifying)
            Phase.DOWNLOADING -> tr(R.string.downloading_version, release?.version)
            Phase.AVAILABLE -> when {
                release?.newer == true -> tr(R.string.new_version, release.version)
                release?.version == BuildConfig.VERSION_NAME -> tr(R.string.up_to_date)
                else -> tr(R.string.ahead)
            }
            else -> tr(R.string.query_github)
        }
        Text(status, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = ink, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
        when (phase) {
            Phase.DOWNLOADING -> {
                Spacer(Modifier.height(18.dp))
                val bar = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape)
                if (state.total > 0)
                    LinearProgressIndicator(progress = { state.received.toFloat() / state.total },
                        modifier = bar, color = accent, trackColor = tinted)
                else LinearProgressIndicator(modifier = bar, color = accent, trackColor = tinted)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    val amount = if (state.total > 0) "${bytes(state.received)} / ${bytes(state.total)}" else bytes(state.received)
                    Text(amount, color = dim, fontSize = 14.sp)
                    if (state.total > 0) Text("${state.percent}%", color = accent, fontSize = 14.sp, fontWeight = bold)
                }
                Explanation(tr(R.string.progress_hint))
                TextButton(onClick = manager::cancel, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(tr(R.string.cancel_download), color = danger)
                }
            }
            Phase.READY -> {
                Explanation(tr(R.string.install_hint))
                MainButton(tr(R.string.install), G.Down, install)
            }
            Phase.VERIFYING -> Explanation(tr(R.string.verify_hint))
            Phase.FAILED -> {
                Explanation(state.message)
                if (release?.apk != null) MainButton(tr(R.string.retry_download), G.Retry, manager::download)
                else MainButton(tr(R.string.check_again), G.Retry) { manager.check(true) }
            }
            Phase.AVAILABLE -> if (release != null) {
                Explanation(GitHubUpdates.notesFor(release.notes, studio.kinson.framepick.AppLanguage.locale.toLanguageTag()).ifBlank { tr(R.string.latest_version, release.version) })
                if (release.newer) {
                    if (release.apk == null) {
                        Explanation(tr(R.string.no_apk))
                    } else {
                        val amount = if (release.bytes > 0) " · ${bytes(release.bytes)}" else ""
                        MainButton(tr(R.string.download_update, amount), G.Down, manager::download)
                    }
                }
            }
            else -> Explanation(tr(R.string.loading_release))
        }
        if (phase == Phase.AVAILABLE || phase == Phase.FAILED || phase == Phase.READY) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { open(release?.page ?: GitHubUpdates.releases) }) {
                    Text(tr(R.string.view_release), color = accent)
                }
                if (phase == Phase.READY || (phase == Phase.FAILED && release != null))
                    TextButton(onClick = { manager.check(true) }) { Text(tr(R.string.check_again), color = accent) }
            }
        }
    }
}
