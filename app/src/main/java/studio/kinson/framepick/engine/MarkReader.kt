package studio.kinson.framepick.engine

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import studio.kinson.framepick.data.Stage
import studio.kinson.framepick.data.Store
import studio.kinson.framepick.data.Task
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.*

/** The bundled model runs on device. Neither OCR text nor frames are persisted. */
internal object MarkReader {
    private val reader by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    private data class Label(val text: String,val rect: RectF)
    private val tokens=Regex("""(?:抖音(?:号|號|ID)?|快手(?:号|號|ID)?|TIKTOK|DOUYIN|KUAISHOU|KWAI)""",RegexOption.IGNORE_CASE)
    private val code=Regex("""(?:[：:@#]?[a-zA-Z0-9_.-]{3,32})""")
    private val invisible=Regex("""[\s\u200B-\u200F\uFEFF]""")
    private fun recognize(bitmap:Bitmap): List<RectF> {
        val observed = try {
            Tasks.await(reader.process(InputImage.fromBitmap(bitmap,0)),35,TimeUnit.SECONDS)
        } catch(e:Exception) { throw TransferError("scan_failed") }
        val w=bitmap.width.toFloat()
        val h=bitmap.height.toFloat()
        val lines=observed.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val r=line.boundingBox ?: return@mapNotNull null
            Label(line.text.replace(invisible,""),RectF(r.left/w,r.top/h,r.right/w,r.bottom/h))
        }
        val marks=mutableListOf<RectF>()
        for ((text,box) in lines) {
            val token=tokens.find(text) ?: continue
            // Limit OCR to typical platform marks. Leave body text and normal subtitles intact.
            val tail=text.substring(token.range.last+1).trim(' ','·','：',':','@','號','号')
            if(token.range.first>3 || tail.length>36 || box.width()>.69f || box.height()>.14f) continue
            val edge=box.left<.14f || box.right>.86f
            val rim=box.top<.20f || box.bottom>.80f
            if(!edge && !rim) continue
            val labeled=token.value.contains("号") || token.value.contains("號") || tail.any(Char::isDigit)
            if(!labeled && tail.isNotBlank() && !code.matches(tail)) continue
            val mark=RectF(box)
            val lineHeight=box.height().coerceAtLeast(.009f)
            val adj=lines.filter { line ->
                val b=line.rect
                b!=box && (code.matches(line.text) || tokens.matches(line.text)) &&
                    abs(b.centerY()-box.centerY())<lineHeight*2.25f &&
                    b.left<box.right+.08f && b.right>box.left-.08f && b.width()<.59f
            }
            if(!labeled && !edge && adj.isEmpty()) continue
            adj.forEach { mark.union(it.rect) }
            val marginX=(lineHeight*h/w).coerceIn(.015f,.092f)
            // A music-note icon often sits immediately left of the OCR box or one line above the ID.
            mark.left=(mark.left-marginX*1.75f).coerceAtLeast(0f)
            mark.right=(mark.right+marginX*.85f).coerceAtMost(1f)
            mark.top=(mark.top-lineHeight*(if(labeled) 1.95f else .62f)).coerceAtLeast(0f)
            mark.bottom=(mark.bottom+lineHeight*(if(!labeled && adj.isEmpty()) 1.85f else .64f)).coerceAtMost(1f)
            if(mark.width()*mark.height()<.205f && mark.height()>.012f) merge(marks,mark)
        }
        return marks
    }
    private fun merge(boxes: MutableList<RectF>, mark: RectF) {
        val near=boxes.firstOrNull { old ->
            val inter=RectF(old)
            inter.intersect(mark) && inter.width()*inter.height()>.20f*min(old.width()*old.height(),mark.width()*mark.height())
        }
        if(near!=null){
            val u=RectF(near).also { it.union(mark) }
            if(u.height()*u.width()<=.22f) near.set(u)
        } else if(boxes.size<4) boxes.add(RectF(mark))
    }
    fun encode(marks:List<RectF>):String = JSONArray().apply {
        marks.forEach { r -> put(JSONArray().put(r.left.toDouble()).put(r.top.toDouble()).put(r.right.toDouble()).put(r.bottom.toDouble())) }
    }.toString()

    suspend fun scan(file:File, progress:(Int)->Unit):String {
        val meta=MediaMetadataRetriever()
        try {
            meta.setDataSource(file.path)
            val ms=meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            val count=(ms/2200L+3).coerceIn(3,14).toInt()
            val regions=mutableListOf<RectF>()
            var read=0
            for(i in 0 until count) {
                currentCoroutineContext().ensureActive()
                val time=(ms*1000.0*(.06+.88*i/(count-1))).toLong()
                val frame=meta.getScaledFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST,1280,1536)
                    ?: meta.getFrameAtTime(time,MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                try {
                    recognize(frame).forEach { merge(regions,it) }
                    read++
                } finally { frame.recycle() }
                progress((i+1)*95/count)
            }
            if(read==0) throw TransferError("scan_failed")
            return encode(regions)
        } catch (e:TransferError) { throw e }
        catch(e:kotlinx.coroutines.CancellationException) { throw e }
        catch(e:Exception) { throw TransferError("scan_failed") }
        finally { meta.release() }
    }

    fun image(file:File):Pair<File,Boolean> {
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeFile(file.path,bounds)
        if(bounds.outWidth<8 || bounds.outHeight<8 || bounds.outWidth.toLong()*bounds.outHeight>100_000_000)
            throw TransferError("album_invalid")
        val options=BitmapFactory.Options().apply {
            while(max(bounds.outWidth,bounds.outHeight)/inSampleSize.coerceAtLeast(1)>2100)
                inSampleSize=inSampleSize.coerceAtLeast(1)*2
        }
        val preview=BitmapFactory.decodeFile(file.path,options) ?: throw TransferError("album_invalid")
        val boxes=try { recognize(preview) } finally { preview.recycle() }
        if(boxes.isEmpty()) return file to false
        if(bounds.outWidth.toLong()*bounds.outHeight>16_000_000) throw TransferError("storage")
        val bitmap=BitmapFactory.decodeFile(file.path,BitmapFactory.Options().apply {
            inPreferredConfig=Bitmap.Config.ARGB_8888
            inMutable=true
        }) ?: throw TransferError("album_invalid")
        val target=File(file.parentFile,file.nameWithoutExtension+"_clean.jpg")
        try {
            boxes.forEach { repairImage(bitmap,it) }
            target.outputStream().use { if(!bitmap.compress(Bitmap.CompressFormat.JPEG,97,it)) throw TransferError("save") }
            return target to true
        } finally { bitmap.recycle() }
    }

    // Bilinear interpolation weighted toward the nearest visible edges.
    private fun repairImage(b:Bitmap,box:RectF) {
        val x0=max(0,floor(b.width*box.left).toInt()-2)
        val y0=max(0,floor(b.height*box.top).toInt()-2)
        val x1=min(b.width,ceil(b.width*box.right).toInt()+2)
        val y1=min(b.height,ceil(b.height*box.bottom).toInt()+2)
        val w=x1-x0
        val h=y1-y0
        if(w<=0 || h<=0) return
        val top=IntArray(w)
        val bottom=IntArray(w)
        if(y0>0) b.getPixels(top,0,w,x0,y0-1,w,1)
        if(y1<b.height) b.getPixels(bottom,0,w,x0,y1,w,1)
        val row=IntArray(w)
        for(y in y0 until y1) {
            val l=if(x0>0) b.getPixel(x0-1,y) else 0
            val r=if(x1<b.width) b.getPixel(x1,y) else 0
            val wt=if(y0>0) 1f/(y-y0+1) else 0f
            val wb=if(y1<b.height) 1f/(y1-y) else 0f
            for(i in 0 until w){
                val wl=if(x0>0) 1f/(i+1) else 0f
                val wr=if(x1<b.width) 1f/(w-i) else 0f
                val sum=wt+wb+wl+wr
                fun channel(shift:Int):Int = ((((top[i] ushr shift) and 255)*wt+
                    ((bottom[i] ushr shift) and 255)*wb+((l ushr shift) and 255)*wl+
                    ((r ushr shift) and 255)*wr)/sum).roundToInt().coerceIn(0,255)
                row[i]=Color.rgb(channel(16),channel(8),channel(0))
            }
            b.setPixels(row,0,w,x0,y,w,1)
        }
    }
}

internal suspend fun processPhotos(result:ResultFile, task:Task, onUpdate:(Task)->Unit):ResultFile {
    var changed=0
    val media=result.photos.mapIndexed { index, file ->
        currentCoroutineContext().ensureActive()
        if(Store.get(task.id)?.active!=true) throw TransferError("interrupted")
        Store.update(task.id) { it.copy(stage=Stage.SCAN,percent=1+94*index/result.photos.size) }?.let(onUpdate)
        val (image,processed)=MarkReader.image(file)
        if(processed) changed++
        image
    }
    return result.copy(file=media.first(),photos=media,outcome=if(changed>0) tr(R.string.cleaned_photos, changed) else tr(R.string.clean_photos))
}
