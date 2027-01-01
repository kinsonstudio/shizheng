package studio.kinson.framepick.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import studio.kinson.framepick.R
import studio.kinson.framepick.data.Platform

val Night = staticCompositionLocalOf { false }
val ink @Composable get() = if (Night.current) Color(0xFFF6F6F8) else Color(0xFF101013)
val dim @Composable get() = if (Night.current) Color(0xFFB3B5BD) else Color(0xFF5D636E)
val soft @Composable get() = if (Night.current) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
val paper @Composable get() = if (Night.current) Color(0xFF1C1C1E) else Color.White
val accent @Composable get() = if (Night.current) Color(0xFF70B7FF) else Color(0xFF005FC9)
val tinted @Composable get() = if (Night.current) Color(0xFF172F4A) else Color(0xFFE8F2FF)
val danger @Composable get() = if (Night.current) Color(0xFFFF8A85) else Color(0xFFBF2C35)
val green @Composable get() = if (Night.current) Color(0xFF5FDEA5) else Color(0xFF087552)
val gradient = Brush.linearGradient(listOf(Color(0xFF4275FF), Color(0xFF5255F7),Color(0xFF7046F2)))
val bold = FontWeight.Bold

enum class G(val d:String, val solid:Boolean=false) {
    Link("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07L11.75 5.2M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.72-1.72"),
    Down("M12 3v12M7 10l5 5 5-5M4 16v2q0 2 2 2h12q2 0 2-2v-2"),
    Help("M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0M9.5 9.25a2.6 2.6 0 1 1 4.2 2.1Q12 12.4 12 13.5M12 16.6v.12"),
    Clipboard("M8 5H6a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2h-2M10 3h4q2 0 2 2t-2 2h-4q-2 0-2-2t2-2M8 12h8M8 16h5"),
    Right("M9 6l6 6-6 6"), Expand("M6 9l6 6 6-6"), Close("M6 6l12 12M6 18L18 6"), Check("M5 12l4 4L19 6"),
    Video("M3 7q0-3 3-3h12q3 0 3 3v10q0 3-3 3H6q-3 0-3-3ZM10 9l5 3-5 3Z"),
    Home("M4 10h16M4 10L2.8 6Q2.5 4 4.5 3.8L18 2.4q2-.3 2.4 1.7L21 8 4 10v8q0 3 3 3h11q3 0 3-3v-7M7 4l3 5M13 3l3 5M10 13.4l4.7 2.3-4.7 2.4Z"),
    Folder("M3 7q0-2 2-2h5l2 2h7q2 0 2 2v9q0 2-2 2H5q-2 0-2-2ZM3 10h18"),
    Gear("M9.5 3.5l.6-1h3.8l.6 2.3 2.2 1.3 2.3-.6L21 9l-1.7 1.6v2.8L21 15l-2 3.5-2.3-.6-2.2 1.3-.6 2.3h-3.8l-.6-2.3-2.2-1.3-2.3.6L3 15l1.7-1.6v-2.8L3 9l2-3.5 2.3.6 2.2-1.3Z M15.5 12a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0"),
    Shield("M12 2l8 3v6q0 6.5-8 11-8-4.5-8-11V5ZM8.5 11.5l2.5 2.5 5-5"),
    Album("M3 6q0-3 3-3h12q3 0 3 3v12q0 3-3 3H6q-3 0-3-3ZM3 17l5-5 5 5m-2-2 5-5 5 5M8 8h.4"),
    Search("M18 10.5a7.5 7.5 0 1 1-15 0 7.5 7.5 0 1 1 15 0M16.2 16.2L21 21"),
    Trash("M3 6h18M9 6V3h6v3M6 6l1 14h10l1-14M10 10v6m4-6v6"),
    Moon("M20 15A9 9 0 0 1 9 4a9 9 0 1 0 11 11Z"),
    Play("M6 4Q6 2 8 3L21 11Q22.5 12 21 13L8 21Q6 22 6 20Z",true),
    Share("M9 11l7-4M9 13l7 4M9 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0M21 6a2.7 2.7 0 1 1-5.4 0A2.7 2.7 0 1 1 21 6M21 18a2.7 2.7 0 1 1-5.4 0A2.7 2.7 0 1 1 21 18"),
    More("M5 12h.3M12 12h.3M19 12h.3"),
    Retry("M3 4v6h6M4 9a8.5 8.5 0 1 1 .4 7"),
    Grid("M3 3h7v7H3ZM14 3h7v7h-7ZM3 14h7v7H3ZM14 14h7v7h-7Z"),
    Wifi("M2 8a16 16 0 0 1 20 0M5 12a11 11 0 0 1 14 0M8 16a6 6 0 0 1 8 0M12 20h.1"),
    Bell("M9 19q3 4 6 0M12 3q7 0 7 9l1.5 4H3.5L5 12q0-9 7-9Z"),
    History("M3 5v5h5M4 9a8.5 8.5 0 1 1 0 6M12 7v5l4 2"),
    Info("M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0M12 11v5M12 7.6v.1"),
    Hd("M3 8v8M8.5 8v8M3 12h5.5M13 8v8h3q5 0 5-4t-5-4Z"),
    Repair("M4 4h5M4 4v5M20 4h-5M20 4v5M4 20h5M4 20v-5M20 20h-5M20 20v-5M8 12l4-4 4 4-4 4Z"),
    External("M14 4h6v6M20 4l-9 9M10 5H6q-2 0-2 2v11q0 2 2 2h11q2 0 2-2v-4")
}
@Composable fun Glyph(g:G, color:Color=ink, size:Int=22, desc:String?=null) {
    val path = remember(g) { PathParser().parsePathString(g.d).toPath() }
    Canvas(Modifier.size(size.dp).semantics { if (desc!=null) contentDescription=desc }) {
        val ratio = this.size.width / 24f
        scale(ratio,ratio,pivot=Offset.Zero) {
            drawPath(path, color, style=if(g.solid) Fill else Stroke(if (g==G.More) 3.4f else 1.95f,cap=StrokeCap.Round, join=StrokeJoin.Round))
        }
    }
}
@Composable fun GlyphButton(g:G, label:String, shade:Color=ink, bg:Color=Color.Transparent, action:()->Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(bg).clickable(onClickLabel=label,onClick=action), contentAlignment=Alignment.Center) {
        Glyph(g,shade,22,label)
    }
}
@Composable fun MainButton(label:String, icon:G=G.Down, action:()->Unit) {
    LiquidAction(label,icon,action)
}
@Composable fun Panel(modifier:Modifier=Modifier, radius:Int=24, content:@Composable ColumnScope.()->Unit) {
    val shape=RoundedCornerShape(radius.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(paper),content=content)
}
@Composable fun Brand(p:Platform, size:Int=44) {
    val key=p.key
    val (res,c)=when(key) {
        "bilibili","biliintl" -> R.drawable.brand_bilibili to 0xFFFB7299
        "douyin","tiktok" -> R.drawable.brand_tiktok to 0xFF101016
        "kuaishou","kwai" -> R.drawable.brand_kuaishou to 0xFFFF580C
        "weibo" -> R.drawable.brand_sinaweibo to 0xFFF04442
        "youtube" -> R.drawable.brand_youtube to 0xFFFF151F
        "x" -> R.drawable.brand_x to 0xFF101115
        "facebook" -> R.drawable.brand_facebook to 0xFF2176FC
        "instagram" -> R.drawable.brand_instagram to 0xFFDC276B
        "vimeo" -> R.drawable.brand_vimeo to 0xFF13B4EE
        "reddit" -> R.drawable.brand_reddit to 0xFFFF4D00
        "twitch" -> R.drawable.brand_twitch to 0xFF8548ED
        "pinterest" -> R.drawable.brand_pinterest to 0xFFCF142D
        "threads" -> R.drawable.brand_threads to 0xFF151519
        "zhihu" -> R.drawable.brand_zhihu to 0xFF1579FA
        "wechat" -> R.drawable.brand_wechat to 0xFF14BF6D
        "haokan" -> R.drawable.brand_baidu to 0xFF3044FC
        "bluesky" -> R.drawable.brand_bluesky to 0xFF1385FD
        "telegram" -> R.drawable.brand_telegram to 0xFF229ED9
        "dailymotion" -> R.drawable.brand_dailymotion to 0xFF161616
        "niconico" -> R.drawable.brand_niconico to 0xFF222222
        "ted" -> R.drawable.brand_ted to 0xFFE62B1E
        "naver" -> R.drawable.brand_naver to 0xFF13B85F
        "snapchat" -> R.drawable.brand_snapchat to 0xFFFFE500
        "rumble" -> R.drawable.brand_rumble to 0xFF66A023
        "vk" -> R.drawable.brand_vk to 0xFF0078FF
        "tumblr" -> R.drawable.brand_tumblr to 0xFF34465D
        "flickr" -> R.drawable.brand_flickr to 0xFFFF0084
        "odysee" -> R.drawable.brand_odysee to 0xFFEC4158
        "loom" -> R.drawable.brand_loom to 0xFF625DF5
        else -> 0 to when(key){
            "iqiyi","huya"->0xFF17B366
            "douyu","mgtv","weishi","meipai"->0xFFF58128
            "ixigua","toutiao","sohu","acfun","netease","sina"->0xFFF0484A
            "tencent","youku","linkedin"->0xFF2486F4
            else->0xFF6269D9
        }
    }
    val brush=when(key){
        "instagram"->Brush.linearGradient(listOf(Color(0xFFFFBE45),Color(0xFFFF404B),Color(0xFFD82188),Color(0xFF6244D9)),Offset(0f,125f), Offset(90f,0f))
        else->Brush.verticalGradient(listOf(Color(c),Color(c)))
    }
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size*.29).dp)).background(brush),contentAlignment=Alignment.Center){
        if (res!=0) {
            val icon= painterResource(res)
            val mod=Modifier.size((size * when(key){"youtube"->.72;"facebook"->.79;"x"->.55;else->.63}).dp)
            if (key in listOf("douyin","tiktok")) {
                Icon(icon,null,mod.offset((-size*.033).dp,(-size*.025).dp),tint=Color(0xFF00F1E9))
                Icon(icon,null,mod.offset((size*.037).dp,(size*.031).dp),tint=Color(0xFFFF194F))
            }
            Icon(icon,null,mod,tint=if (key=="snapchat") Color.Black else Color.White)
        } else if(key=="direct" || key=="web") Glyph(G.Video,Color.White,(size*.64).toInt())
        else Text(p.title.take(1),fontWeight=bold,color=Color.White,fontSize=(size*.45).sp)
    }
}
@Composable fun Logo(size:Int=34) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * .24).dp)), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.logo_bg), null, Modifier.fillMaxSize())
        Image(painterResource(R.drawable.logo_fg), null, Modifier.fillMaxSize().scale(1.44f))
    }
}
