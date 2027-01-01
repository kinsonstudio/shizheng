package studio.kinson.framepick.ui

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
                GlyphButton(G.Close,"关闭",ink,soft,close)
                Text("视频去水印",fontSize=19.sp,color=ink,fontWeight=bold,modifier=Modifier.padding(start=12.dp).weight(1f))
                TextButton({if(boxes.isNotEmpty()) boxes.removeAt(boxes.lastIndex);message=""}, enabled=boxes.isNotEmpty()){
                    Text("撤销")
                }
            }
            Spacer(Modifier.height(8.dp))
            Filters(listOf("自动识别","框选填补","裁边保留"),mode){mode=it;boxes.clear();temp=null;message=""}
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
                                        mode==0 -> message="如需手动画框，请先选择框选填补"
                                        mode==2 && (area.width<.2f || area.height<.2f) -> message="保留的画面太小，请重新选择"
                                        mode==2 -> {boxes.clear();boxes.add(area)}
                                        boxes.size>=4 -> message="最多框选四处，请先撤销一处"
                                        area.width<.012f || area.height<.012f -> message="范围太小，请重新框选"
                                        area.width*area.height>.38f -> message="范围太大，请只圈住水印"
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
                        Image(bmp,"原视频预览，在水印附近拖动框选",Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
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
                } else if (failed) Text("无法预览，请确认原视频仍在手机里。",color=Color.White,modifier=Modifier.padding(20.dp))
                if(loading) CircularProgressIndicator(Modifier.size(32.dp),color=Color.White,strokeWidth=3.dp)
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(durationLabel((pos * length).toLong()),color=dim,fontSize=12.sp)
                FrameSlider(pos, Modifier.weight(1f).padding(horizontal=18.dp)) { pos = it }
                Text(durationLabel(length),color=dim,fontSize=12.sp)
            }
            Text(message.ifBlank { when(mode) {
                0 -> "检测抖音、快手和 TikTok 水印"
                2 -> "框出要保留的画面，暗色部分将裁掉"
                else -> "框住水印及周围少量背景  ·  已选 ${boxes.size}/4"
            }},
                color=if(message.isBlank()) ink else danger,fontSize=15.sp,fontWeight=bold)
            Text(when(mode){
                0 -> "在手机上抽帧识别多个位置，填补检出的角标。原片会保留。"
                2 -> "裁边会改变视频尺寸，适合去掉边缘水印。原片会保留。"
                else -> "选区对整段视频生效。最多选四处，复杂背景可能留痕。"
            },color=dim,
                fontSize=12.sp,lineHeight=18.sp,modifier=Modifier.padding(top=5.dp,bottom=12.dp))
            MainButton(listOf("自动去水印并另存","填补选区并另存","裁边并另存")[mode],G.Repair){
                if(mode==0) apply("[]","auto")
                else if(boxes.isEmpty()) message=if(mode==2) "请先框出要保留的画面" else "请先在画面上拖动框选水印"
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
