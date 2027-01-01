package studio.kinson.framepick.engine

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.MediaStore
import studio.kinson.framepick.data.Folder
import studio.kinson.framepick.data.Task
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun isWifi(context: Context): Boolean {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    val net = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
    return net?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
}

internal fun online(context: Context): Boolean {
    val connectivity = context.getSystemService(ConnectivityManager::class.java)
    return connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}

fun mimeFor(ext: String): String = when (ext.lowercase()) {
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    "mov" -> "video/quicktime"
    "avi" -> "video/avi"
    "ts" -> "video/mp2t"
    "3gp" -> "video/3gpp"
    "m4v" -> "video/x-m4v"
    else -> "video/mp4"
}

fun safeTitle(raw: String): String {
    val clean = raw.map {
        when {
            it.code < 32 || it.code in 0x202A..0x202E || it in "/\\:*?\"<>|" -> ' '
            else -> it
        }
    }.joinToString("").trim(' ','.').replace(Regex(" +")," ").take(54)
    return clean.dropLastWhile { Character.isHighSurrogate(it) }.ifBlank { "视频" }
}

internal data class Saved(val uri: Uri, val name: String, val size: Long, val photos: List<String> = emptyList())

/** Publish via IS_PENDING so a partial or invalid download never shows up in the gallery. */
internal fun publish(context: Context, task: Task, result: ResultFile): Saved {
    if (result.needsRepair) throw TransferError("watermark")
    if(result.photos.isNotEmpty()) return publishNote(context,task,result)
    val resolver = context.contentResolver
    val file = result.file
    val size = file.length()
    if (context.filesDir.usableSpace < size + 16L * 1024 * 1024) throw TransferError("storage")
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val name = "${safeTitle(task.label)}_$stamp.${file.extension}"
    val collection = if (task.folder == Folder.MOVIES)
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    else MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val data = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeFor(file.extension))
        put(MediaStore.MediaColumns.RELATIVE_PATH, task.folder.path + "/")
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = resolver.insert(collection, data) ?: throw TransferError("save")
    val journal = context.getSharedPreferences("publishing", Context.MODE_PRIVATE)
    journal.edit().putString("uri", uri.toString()).commit()
    try {
        resolver.openOutputStream(uri, "w")?.use { output ->
            file.inputStream().buffered().use { input ->
                if (input.copyTo(output, 256 * 1024) != size) throw IOException("short write")
                output.flush()
            }
        } ?: throw TransferError("save")
        data.clear()
        data.put(MediaStore.MediaColumns.IS_PENDING, 0)
        if (resolver.update(uri, data, null, null) != 1) throw TransferError("save")
        return Saved(uri, name, size)
    } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw TransferError(if (e.message?.contains("ENOSPC") == true) "storage" else "save")
    } finally {
        journal.edit().remove("uri").apply()
    }
}

/** Only remove our own unfinished pending row. Never remove a published user file. */
internal fun cleanInterrupted(context: Context) {
    val journal = context.getSharedPreferences("publishing", Context.MODE_PRIVATE)
    val entries = journal.getStringSet("pictures",emptySet()).orEmpty().toMutableSet()
    journal.getString("uri",null)?.let { entries.add(it) }
    entries.forEach { value ->
        val uri = Uri.parse(value)
        runCatching {
            val pending = context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)
                ?.use { it.moveToFirst() && it.getInt(0) == 1 } ?: false
            if (pending) context.contentResolver.delete(uri, null, null)
        }
    }
    journal.edit().remove("uri").remove("pictures").apply()
    File(context.cacheDir,"transfer").deleteRecursively()
}

/** Validate the full set before creating any row, then make it visible together. */
private fun publishNote(context: Context, task: Task, result: ResultFile): Saved {
    val images = result.photos
    val total = images.sumOf { it.length() }
    if(images.size !in 1..100 || total == 0L) throw TransferError("album_invalid")
    if(context.filesDir.usableSpace < total + 16L * 1024 * 1024) throw TransferError("storage")
    val resolver=context.contentResolver
    val stamp=SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val title=safeTitle(task.label).take(40).dropLastWhile { it.isHighSurrogate() }
    val collection=if(task.folder==Folder.MOVIES) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    val path=if(task.folder==Folder.MOVIES) "Pictures/拾帧/" else "Download/拾帧/"
    val rows=mutableListOf<Uri>()
    val journal=context.getSharedPreferences("publishing",Context.MODE_PRIVATE)
    var first=""
    try {
        images.forEachIndexed { index, file ->
            val name="${title}_${stamp}_${(index+1).toString().padStart(3,'0')}.${file.extension}"
            if(index==0) first=name
            val data=ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME,name)
                put(MediaStore.MediaColumns.MIME_TYPE,mimeFor(file.extension))
                put(MediaStore.MediaColumns.RELATIVE_PATH,path)
                put(MediaStore.MediaColumns.IS_PENDING,1)
            }
            val uri=resolver.insert(collection,data) ?: throw TransferError("save")
            rows.add(uri)
            journal.edit().putStringSet("pictures",rows.map { it.toString() }.toSet()).commit()
            resolver.openOutputStream(uri,"w")?.use { out ->
                file.inputStream().use { if(it.copyTo(out,262144)!=file.length()) throw IOException("short write") }
            } ?: throw TransferError("save")
        }
        val ops=ArrayList(rows.map { target ->
            android.content.ContentProviderOperation.newUpdate(target)
                .withValue(MediaStore.MediaColumns.IS_PENDING,0).withExpectedCount(1).build()
        })
        resolver.applyBatch(MediaStore.AUTHORITY,ops)
        return Saved(rows.first(), first,total,rows.map { it.toString() })
    } catch (e:Exception) {
        rows.forEach { runCatching { resolver.delete(it,null,null) } }
        throw TransferError(if(e.message?.contains("ENOSPC")==true) "storage" else "save")
    } finally {
        journal.edit().remove("pictures").apply()
    }
}
