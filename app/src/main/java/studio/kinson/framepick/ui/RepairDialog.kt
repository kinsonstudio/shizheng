package studio.kinson.framepick.ui

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import studio.kinson.framepick.data.Task
import studio.kinson.framepick.data.Store
import studio.kinson.framepick.data.durationLabel
import kotlin.math.max
import kotlin.math.min

private fun boxFrom(p: Offset, q: Offset): Rect {
    return Rect(min(p.x,q.x),min(p.y,q.y),max(p.x,q.x),max(p.y,q.y))
}

@Composable fun RepairDialog(task:Task,close:()->Unit,apply:(String,String)->Unit) {
    val ctx = LocalContext.current
    var frame by remember(task.uri) { mutableStateOf<ImageBitmap?>(null) }
    var length by remember(task.uri) { mutableLongStateOf(task.duration) }
    var requested by remember { mutableFloatStateOf(.1f) }
    var pos by remember { mutableFloatStateOf(.1f) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var mode by remember { mutableIntStateOf(if (task.inputUri == Store.REVIEW_INPUT) 1 else 0) }
    val boxes = remember { mutableStateListOf<Rect>() }
    var temp by remember { mutableStateOf<Rect?>(null) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(pos) { kotlinx.coroutines.delay(140); requested = pos }
    LaunchedEffect(task.uri,requested) {
        loading = true
        var millis = length
        val result=withContext(Dispatchers.IO) {
            runCatching {
                val meta=MediaMetadataRetriever()
                try {
                    if (task.inputUri == Store.REVIEW_INPUT) meta.setDataSource(Store.pendingFile(task.id).path)
                    else meta.setDataSource(ctx, Uri.parse(task.uri))
                    if(millis<=0) millis=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
                    val at=(millis.coerceAtLeast(1L) * requested * 1000L).toLong()
                    (meta.getScaledFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST, 960, 1280)
                        ?: meta.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,960,1280))?.asImageBitmap()
                } finally { meta.release() }
            }.getOrNull()
        }
        length=millis
        if(result!=null) frame=result
        failed=frame==null
        loading=false
    }
    Dialog(onDismissRequest=close, properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        Column(Modifier.fillMaxSize().background(paper).systemBarsPadding().padding(horizontal=16.dp,vertical=8.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                GlyphButton(G.Close,tr(R.string.close),ink,soft,close)
                Text(tr(R.string.remove_mark),fontSize=19.sp,color=ink,fontWeight=bold,modifier=Modifier.padding(start=12.dp).weight(1f))
                TextButton({if(boxes.isNotEmpty()) boxes.removeAt(boxes.lastIndex);message=""}, enabled=boxes.isNotEmpty()){
                    Text(tr(R.string.undo))
                }
            }
            Spacer(Modifier.height(8.dp))
            Filters(listOf(tr(R.string.auto_detect),tr(R.string.fill_area),tr(R.string.crop_area)),mode){mode=it;boxes.clear();temp=null;message=""}
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).background(Color(0xFF101321)),
                contentAlignment=Alignment.Center) {
                val bmp=frame
                if(bmp!=null) {
                    val ratio=bmp.width.toFloat()/bmp.height
                    val w = minOf(maxWidth,maxHeight*ratio)
                    val h = w/ratio
                    Box(Modifier.size(w,h).pointerInput(task.uri,mode) {
                        var p = Offset.Zero
                        var q = Offset.Zero
                        fun normalized(x:Offset):Offset = Offset((x.x / size.width).coerceIn(0f,1f),
                            (x.y / size.height).coerceIn(0f,1f))
                        detectDragGestures(
                            onDragStart={start -> p=start;q=p;message="" },
                            onDragCancel={ temp=null },
                            onDragEnd={
                                val area=temp
                                if(area!=null) {
                                    when {
                                        mode==0 -> message=tr(R.string.select_fill)
                                        mode==2 && (area.width<.2f || area.height<.2f) -> message=tr(R.string.crop_small)
                                        mode==2 -> {boxes.clear();boxes.add(area)}
                                        boxes.size>=4 -> message=tr(R.string.max_boxes)
                                        area.width<.012f || area.height<.012f -> message=tr(R.string.box_small)
                                        area.width*area.height>.38f -> message=tr(R.string.box_large)
                                        else -> boxes.add(area)
                                    }
                                }
                                temp=null
                            }
                        ){change,delta ->
                            change.consume()
                            q+=delta
                            if(mode!=0) temp=boxFrom(normalized(p),normalized(q))
                        }
                    }) {
                        Image(bmp,tr(R.string.preview),Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
                        Canvas(Modifier.fillMaxSize()){
                            (boxes.toList()+listOfNotNull(temp)).forEach { b->
                                val at=Offset(b.left*size.width,b.top*size.height)
                                val extent=androidx.compose.ui.geometry.Size(b.width*size.width,b.height*size.height)
                                val shade=Color(0xFF77E4F8)
                                if(mode==2) {
                                    val mask=Color.Black.copy(.57f)
                                    drawRect(mask,Offset.Zero,androidx.compose.ui.geometry.Size(size.width,at.y))
                                    drawRect(mask,Offset(0f,at.y+extent.height),androidx.compose.ui.geometry.Size(size.width,(size.height-at.y-extent.height).coerceAtLeast(0f)))
                                    drawRect(mask,Offset(0f,at.y),androidx.compose.ui.geometry.Size(at.x,extent.height))
                                    drawRect(mask,Offset(at.x+extent.width,at.y),androidx.compose.ui.geometry.Size((size.width-at.x-extent.width).coerceAtLeast(0f),extent.height))
                                } else drawRect(shade.copy(.27f),at,extent)
                                drawRect(shade,at,extent,style=Stroke(2.dp.toPx()))
                                drawCircle(Color.White,3.dp.toPx(),at)
                                drawCircle(Color.White,3.dp.toPx(),at+Offset(extent.width,extent.height))
                            }
                        }
                    }
                } else if (failed) Text(tr(R.string.preview_failed),color=Color.White,modifier=Modifier.padding(20.dp))
                if(loading) CircularProgressIndicator(Modifier.size(32.dp),color=Color.White,strokeWidth=3.dp)
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(durationLabel((pos * length).toLong()),color=dim,fontSize=12.sp)
                FrameSlider(pos, Modifier.weight(1f).padding(horizontal=18.dp)) { pos = it }
                Text(durationLabel(length),color=dim,fontSize=12.sp)
            }
            Text(message.ifBlank { when(mode) {
                0 -> tr(R.string.detect_hint)
                2 -> tr(R.string.crop_hint)
                else -> tr(R.string.fill_hint, boxes.size)
            }},
                color=if(message.isBlank()) ink else danger,fontSize=15.sp,fontWeight=bold)
            Text(when(mode){
                0 -> tr(R.string.detect_detail)
                2 -> tr(R.string.crop_detail)
                else -> tr(R.string.fill_detail)
            },color=dim,
                fontSize=12.sp,lineHeight=18.sp,modifier=Modifier.padding(top=5.dp,bottom=12.dp))
            MainButton(listOf(tr(R.string.detect_save),tr(R.string.fill_save),tr(R.string.crop_save))[mode],G.Repair){
                if(mode==0) apply("[]","auto")
                else if(boxes.isEmpty()) message=if(mode==2) tr(R.string.choose_crop) else tr(R.string.choose_fill)
                else {
                    val data=JSONArray()
                    boxes.forEach { r ->
                        data.put(JSONArray().put(r.left.toDouble()).put(r.top.toDouble()).put(r.right.toDouble()).put(r.bottom.toDouble()))
                    }
                    apply(data.toString(),if(mode==2) "trim" else "fill")
                }
            }
        }
    }
}
