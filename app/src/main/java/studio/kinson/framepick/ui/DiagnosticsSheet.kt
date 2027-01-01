package studio.kinson.framepick.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import studio.kinson.framepick.BuildConfig
import studio.kinson.framepick.R
import studio.kinson.framepick.data.*
import studio.kinson.framepick.tr

internal const val YOUTUBE_SIGN_IN = "https://www.youtube.com/signin"
internal const val STUDIO = "https://studio.youtube.com/"
internal const val STUDIO_HELP = "https://support.google.com/youtube/answer/56100"

@Composable
internal fun YouTubeSheet(task: Task?, open: (String) -> Unit, selectFile: () -> Unit,
                          retry: (Task) -> Unit, logs: () -> Unit) {
    val video = task?.source?.let(Links::youtubeVideo)
    SheetBody(tr(R.string.yt_tools)) {
        if (task != null) Explanation(task.failure)
        Row(Modifier.fillMaxWidth().background(tinted, RoundedCornerShape(16.dp)).padding(15.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Glyph(G.Shield, accent, 24)
            Text(tr(R.string.yt_session_note), color=ink, fontSize=14.sp, lineHeight=21.sp,
                modifier=Modifier.padding(start=12.dp))
        }
        Spacer(Modifier.height(14.dp))
        if (task == null) {
            Option(G.Clipboard,tr(R.string.logs_title),onClick=logs)
        }
        Option(G.External,tr(R.string.yt_signin)) { open(YOUTUBE_SIGN_IN) }
        if (video != null) Option(G.Play, tr(R.string.yt_original)) { open(video) }
        Section(tr(R.string.yt_my_uploads))
        Explanation(tr(R.string.yt_export_help))
        Option(G.Video, tr(R.string.yt_studio)) { open(STUDIO) }
        Option(G.Help, tr(R.string.yt_guide)) { open(STUDIO_HELP) }
        Option(G.Folder, tr(R.string.yt_import), onClick=selectFile)
        if (task != null) {
            HorizontalDivider(color=dim.copy(alpha=.15f))
            Option(G.Retry, tr(R.string.yt_public_retry)) { retry(task) }
            Option(G.Clipboard, tr(R.string.logs_task), onClick=logs)
        }
    }
}

@Composable
internal fun DiagnosticsSheet(taskId: String?, persistent: Boolean, copy: (String) -> Unit) {
    val events by Diagnostics.entries.collectAsStateWithLifecycle()
    var filter by remember { mutableIntStateOf(0) }
    var confirm by remember { mutableStateOf(false) }
    val rows = remember(events, filter, taskId) {
        events.filter {
            (taskId == null || it.task == LogEntry.tag(taskId)) &&
                when (filter) { 1 -> it.failure; 2 -> it.site == "youtube"; else -> true }
        }
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight(.89f).padding(horizontal=20.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(tr(if (taskId == null) R.string.logs_title else R.string.logs_task),
                fontWeight=bold, fontSize=23.sp, color=ink, modifier=Modifier.weight(1f))
            if (taskId == null && events.isNotEmpty())
                GlyphButton(G.Trash,tr(R.string.logs_clear),danger) { confirm = true }
        }
        Text("FramePick  " + BuildConfig.VERSION_NAME + "   ·   " +
            tr(if (persistent) R.string.logs_policy else R.string.logs_temporary),
            color=dim,fontSize=13.sp,lineHeight=19.sp,modifier=Modifier.padding(top=7.dp,bottom=14.dp))
        Filters(if (taskId == null) listOf(tr(R.string.all),tr(R.string.failed),tr(R.string.platform_youtube))
            else listOf(tr(R.string.all),tr(R.string.failed)), filter) { filter=it }
        if (rows.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) {
                Text(tr(R.string.logs_empty),color=dim)
            }
        } else {
            key(filter) {
                LazyColumn(modifier=Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(vertical=10.dp)) {
                    items(rows) { item ->
                        Column(Modifier.fillMaxWidth().padding(vertical=12.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Glyph(if(item.failure) G.Info else if(item.stage == Stage.SAVED) G.Check else G.History,
                                    if(item.failure) danger else if(item.stage == Stage.SAVED) green else accent,18)
                                Text(item.platform,color=ink,fontSize=15.sp,fontWeight=bold,
                                    modifier=Modifier.weight(1f).padding(start=9.dp))
                                Text(item.label,color=dim,fontSize=12.sp,fontFamily=FontFamily.Monospace)
                            }
                            Text(item.description,color=if (item.failure) danger else ink,fontSize=14.sp,lineHeight=21.sp,
                                modifier=Modifier.padding(top=6.dp,start=27.dp))
                            Text("#"+item.task+(if(item.error.isNotEmpty()) " · "+item.error else ""),fontFamily=FontFamily.Monospace,
                                color=dim,fontSize=12.sp,modifier=Modifier.padding(start=27.dp,top=4.dp))
                        }
                        HorizontalDivider(color=dim.copy(alpha=.13f))
                    }
                }
            }
            MainButton(tr(R.string.logs_copy),G.Clipboard){ copy(Diagnostics.export(rows)) }
        }
        Spacer(Modifier.height(18.dp))
    }
    if (confirm) AlertDialog(
        onDismissRequest={ confirm=false },
        title={Text(tr(R.string.logs_clear))},
        text={Text(tr(R.string.logs_confirm))},
        confirmButton={TextButton(onClick={ Diagnostics.clear();confirm=false }) {
            Text(tr(R.string.logs_clear),color=danger)
        }},
        dismissButton={TextButton(onClick={confirm=false}) {Text(tr(R.string.cancel))}}
    )
}
