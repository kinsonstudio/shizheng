package studio.kinson.framepick.ui

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.kinson.framepick.data.Task

@Composable fun PhotoReader(t:Task, close:()->Unit, copyText:()->Unit, send:(Int?)->Unit) {
    val pager=rememberPagerState {t.photos.size}
    val resolver=LocalContext.current.contentResolver
    Dialog(onDismissRequest=close,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)){
        Column(Modifier.fillMaxSize().background(paper).systemBarsPadding().padding(vertical=6.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal=13.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                GlyphButton(G.Close,tr(R.string.back_downloads),ink,soft,close)
                Text("${pager.currentPage+1} / ${t.photos.size}",color=ink,fontSize=17.sp,fontWeight=bold)
                GlyphButton(G.Share,tr(R.string.share_current),accent,tinted){send(pager.currentPage)}
            }
            HorizontalPager(state=pager,modifier=Modifier.fillMaxWidth().weight(1f).padding(vertical=10.dp).background(Color(0xFF0B0D12))) { i->
                val uri=Uri.parse(t.photos[i])
                var failed by remember(uri) {mutableStateOf(false)}
                val bmp by produceState<ImageBitmap?>(null,uri) {
                    value=withContext(Dispatchers.IO){runCatching {
                        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
                        val opt=BitmapFactory.Options().apply {
                            inSampleSize=1
                            while(maxOf(bounds.outWidth,bounds.outHeight)/inSampleSize>2304) inSampleSize*=2
                        }
                        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opt)?.asImageBitmap() }
                    }.getOrNull()}
                    failed=value==null
                }
                Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
                    val b=bmp
                    if(b!=null) Image(b,tr(R.string.photo_index, i+1),Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                    else if(failed) Text(tr(R.string.photo_deleted),color=Color.White)
                    else CircularProgressIndicator(color=Color.White)
                }
            }
            if(t.photos.size in 2..12) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center){
                repeat(t.photos.size){i->Box(Modifier.padding(3.dp).size(6.dp).background(if(i==pager.currentPage) accent else dim.copy(.26f),CircleShape))}
            }
            Column(Modifier.fillMaxWidth().padding(horizontal=20.dp)){
                Row(verticalAlignment=Alignment.CenterVertically){
                    Text(tr(R.string.caption),fontSize=17.sp,color=ink,fontWeight=bold,modifier=Modifier.weight(1f))
                    if(t.caption.isNotBlank())TextButton(onClick=copyText){Text(tr(R.string.copy_caption),color=accent)}
                }
                SelectionContainer(Modifier.heightIn(max=134.dp).verticalScroll(rememberScrollState())) {
                    Text(t.caption.ifBlank { tr(R.string.no_caption) },fontSize=15.sp,lineHeight=23.sp,color=ink)
                }
                Spacer(Modifier.height(14.dp))
                MainButton(tr(R.string.share_count, t.photos.size),G.Share){ send(null) }
            }
        }
    }
}
