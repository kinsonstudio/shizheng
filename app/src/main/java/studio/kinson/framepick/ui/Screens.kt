package studio.kinson.framepick.ui

import android.net.Uri
import android.util.Size
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import studio.kinson.framepick.BuildConfig
import androidx.compose.foundation.selection.toggleable
import studio.kinson.framepick.R
import studio.kinson.framepick.data.*

@Composable fun LargeTitle(label: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).semantics { heading() }, color = ink, fontSize = 34.sp,
            lineHeight = 41.sp, fontWeight = bold)
        action()
    }
}

@Composable fun Home(draft:String,matches:List<VideoLink>,warning:String,settings:Options,edit:(String)->Unit,
    paste:()->Unit,go:()->Unit,pickLocal:()->Unit,open:(String)->Unit,platform:(Platform)->Unit) {
    val link = matches.firstOrNull()
    val compact = LocalConfiguration.current.screenWidthDp < 370
    val large = LocalDensity.current.fontScale > 1.25f
    val focus = LocalFocusManager.current
    val favorites = remember {
        listOf("douyin","bilibili","kuaishou","tiktok","youtube").mapNotNull { Platforms.byKey[it] }
    }
    val isNote = link?.url?.let { "/note/" in it || "/slides/" in it } == true
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = if (compact) 16.dp else 20.dp)) {
        LargeTitle("拾帧") { GlassCircle(G.Help, "使用帮助") { open("help") } }
        Panel(radius = 24) {
            Column(Modifier.padding(horizontal = 18.dp).padding(top = 8.dp, bottom = 18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (link == null) Glyph(G.Link, accent, 21) else Brand(link.platform, 25)
                    Text(link?.platform?.title ?: "分享链接", Modifier.padding(start = 8.dp).weight(1f),
                        color = ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (draft.isNotEmpty()) GlyphButton(G.Close, "清空链接", dim) { edit("") }
                    Text("粘贴", Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = paste)
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp).wrapContentSize(),
                        color = accent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                BasicTextField(
                    value = draft, onValueChange = edit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 78.dp else 100.dp)
                        .padding(vertical = 10.dp).semantics { contentDescription = "分享链接或文案" },
                    textStyle = TextStyle(color = ink, fontSize = 17.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(accent), maxLines = 5,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
                ) { inner ->
                    Box {
                        if (draft.isEmpty()) Text("粘贴视频或抖音图文链接，\n也可以直接粘贴整段分享文案。", color = dim,
                            fontSize = 17.sp, lineHeight = 26.sp)
                        inner()
                    }
                }
                if (warning.isNotEmpty() || matches.size > 1 || draft.isNotBlank() && link == null) {
                    Text(when {
                        warning.isNotEmpty() -> warning
                        matches.size > 1 -> "识别到 ${matches.size} 个链接，将保存第一条"
                        else -> "请检查链接是否完整"
                    }, Modifier.padding(bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (matches.size > 1) accent else danger, fontSize = 13.sp, lineHeight = 18.sp)
                }
                Rule()
                if (large) {
                    SelectField(G.Video, settings.quality.title) { open("quality") }
                    SelectField(G.Album, settings.folder.title) { open("folder") }
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SelectField(G.Video, settings.quality.title) { open("quality") }
                    SelectField(G.Album, settings.folder.title) { open("folder") }
                }
                Spacer(Modifier.height(6.dp))
                MainButton(if (isNote) "保存图文" else "一键无水印下载", if (isNote) G.Album else G.Down, go)
            }
        }
        Spacer(Modifier.height(20.dp))
        Panel(radius = 20) {
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = pickLocal)
                .padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).background(Brush.linearGradient(listOf(Color(0xFF8366FC),
                    Color(0xFF5540CC))), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                    Glyph(G.Repair, Color.White, 27)
                }
                Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
                    Text("本地去水印", fontWeight = FontWeight.SemiBold, color = ink,
                        fontSize = 17.sp, lineHeight = 22.sp)
                    Text("自动识别、框选或裁边", fontSize = 13.sp, lineHeight = 18.sp, color = dim,
                        modifier = Modifier.padding(top = 3.dp))
                }
                Glyph(G.Right, dim, 16)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("常用平台", Modifier.weight(1f).semantics { heading() }, color = ink, fontWeight = bold,
                fontSize = 20.sp, lineHeight = 25.sp)
            Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { open("all") }
                .padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("全部平台", color = accent, fontSize = 15.sp)
                Glyph(G.Right, accent, 16)
            }
        }
        val cols = if (large) 3 else 5
        favorites.chunked(cols).forEach { group ->
            Row(Modifier.fillMaxWidth()) {
                group.forEach { p ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { platform(p) }.padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Brand(p, if (compact) 43 else 48)
                        Text(if (p.key == "bilibili") "B 站" else p.title, color = ink,
                            fontSize = (if (compact) 12 else 13).sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
                    }
                }
                repeat(cols - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text("仅保存自有或已获授权的内容", Modifier.padding(top = 18.dp).align(Alignment.CenterHorizontally),
            color = dim, fontSize = 13.sp, lineHeight = 18.sp)
        Spacer(Modifier.navigationBarsPadding().height(110.dp))
    }
}

@Composable private fun SelectField(g: G, value: String, action: () -> Unit) {
    Row(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = action)
        .heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(g, dim, 19)
        Text(value, Modifier.padding(horizontal = 6.dp), fontSize = 14.sp, color = ink)
        Glyph(G.Expand, dim, 14)
    }
}

@Composable private fun Rule(inset: Dp = 0.dp) {
    HorizontalDivider(Modifier.padding(start = inset), color = dim.copy(.23f),
        thickness = with(LocalDensity.current) { 1f.toDp() })
}


@Composable fun Library(tasks:List<Task>,reset:Int,home:()->Unit,clear:()->Unit,detail:(Task)->Unit,cancel:(Task)->Unit,retry:(Task)->Unit,play:(Task)->Unit){
    var filter by rememberSaveable(reset){mutableIntStateOf(0)}
    val list=tasks.filter { when(filter){ 1 -> it.active;2 -> it.stage==Stage.SAVED;3-> it.canRetry;else->true} }
    Column(Modifier.fillMaxSize().padding(horizontal=20.dp)){
        LargeTitle("下载") {
            if (tasks.any { !it.active }) GlassCircle(G.Trash, "清空记录", clear)
        }
        Filters(listOf("全部","进行中","已保存","未完成"),filter){filter=it}
        if(list.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(bottom=60.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                Box(Modifier.size(82.dp).clip(RoundedCornerShape(28.dp)).background(tinted),contentAlignment=Alignment.Center){Glyph(G.Folder,accent,40)}
                Spacer(Modifier.height(20.dp))
                Text(listOf("还没有下载记录","当前没有下载任务","还没有保存的作品","没有未完成的下载")[filter],color=ink,fontWeight=bold,fontSize=18.sp)
                Spacer(Modifier.height(8.dp))
                Text("保存视频和图文后，可在这里查看",color=dim,fontSize=14.sp)
                TextButton(onClick=home){Text("去提取",fontWeight=bold,color=accent)}
            }
        } else LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(top=18.dp,bottom=142.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
            items(list,key={it.id}) { t->
                val done=t.stage==Stage.SAVED
                Panel(Modifier.animateItem(),20){
                    Column(Modifier.clickable {detail(t)}.padding(16.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically){
                            if(done) Thumb(t){play(t)} else Brand(t.platform,43)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)){
                                Text(t.label,color=ink,fontSize=17.sp,lineHeight=22.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                                Text("${t.origin}  ·  ${t.timeLabel}",fontSize=13.sp,color=dim,maxLines=1,modifier=Modifier.padding(top=5.dp))
                            }
                            GlyphButton(G.More,"任务详情",dim){detail(t)}
                        }
                        Spacer(Modifier.height(13.dp))
                        if(t.active) {
                            val mod=Modifier.fillMaxWidth().height(5.dp).clip(CircleShape)
                            if(t.percent>0) LinearProgressIndicator(progress={t.percent/100f},modifier=mod,color=accent,trackColor=tinted)
                            else LinearProgressIndicator(modifier=mod,color=accent,trackColor=tinted)
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.stage.title + if(t.active && t.percent>0) "  ${t.percent}%" else if(done) " · ${t.folder.title}" else "",
                                    color=when{done->green;t.active->accent;t.stage==Stage.FAILED->danger;else->dim},fontSize=14.sp,fontWeight=bold)
                                if(done && t.outcome.isNotEmpty()) Text(t.outcome,color=dim,fontSize=12.sp,modifier=Modifier.padding(top=3.dp))
                                if(t.statusLine!=t.stage.title) Text(t.statusLine,color=dim,fontSize=13.sp,lineHeight=18.sp,modifier=Modifier.padding(top=4.dp,end=8.dp))
                            }
                            if(t.stage!=Stage.PUBLISH){
                                val label=if(done) (if(t.isAlbum) "看图" else "播放") else if(t.active)"取消" else if(t.inputUri == Store.REVIEW_INPUT) "框选" else if(t.error=="missing" && t.localEdit) "重选" else "重试"
                                Text(label, color=if(t.active) dim else accent,fontWeight=bold,fontSize=14.sp,
                                    modifier=Modifier.clip(CircleShape).background(if(t.active)soft else tinted)
                                        .clickable { when {done->play(t);t.active->cancel(t);else->retry(t)} }.padding(horizontal=15.dp,vertical=9.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable fun Thumb(t:Task,play:()->Unit){
    val context=LocalContext.current
    val bmp by produceState<ImageBitmap?>(null,t.uri) {
        value=withContext(Dispatchers.IO) {runCatching{ context.contentResolver.loadThumbnail(Uri.parse(t.uri), Size(260,180),null).asImageBitmap() }.getOrNull() }
    }
    Box(Modifier.size(86.dp,62.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF303A65)).clickable(onClick=play),contentAlignment=Alignment.Center){
        bmp?.let {Image(it,null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)}
        Box(Modifier.size(30.dp).background(Color.Black.copy(.43f),CircleShape),contentAlignment=Alignment.Center){Glyph(if(t.isAlbum) G.Album else G.Play,Color.White,16,if(t.isAlbum)"看图" else "播放")}
        if(t.duration>0) Text(durationLabel(t.duration),color=Color.White,fontSize=10.sp,modifier=Modifier.align(Alignment.BottomEnd).background(Color.Black.copy(.6f),RoundedCornerShape(4.dp)).padding(horizontal=4.dp))
    }
}
@Composable fun Settings(settings:Options,open:(String)->Unit,notice:()->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp)){
        LargeTitle("设置")
        Section("下载偏好")
        Panel(radius=20) {
            Option(G.Video,"默认画质",settings.quality.title){ open("quality") }
            Rule(58.dp)
            Option(G.Folder,"保存位置",settings.folder.path){open("folder")}
            Rule(58.dp)
            Toggle(G.Wifi,"仅 Wi-Fi 下载",settings.wifiOnly){v->Store.configure { it.copy(wifiOnly=v) }}
            Rule(58.dp)
            Option(G.Bell,"下载通知","管理"){notice()}
        }
        Section("通用")
        Panel(radius=20){
            Option(G.Moon,"外观",settings.mode.title){open("theme")}
            Rule(58.dp)
            Toggle(G.Repair,"减少透明度",settings.solidControls){ v->Store.configure { it.copy(solidControls=v) } }
            Rule(58.dp)
            Toggle(G.History,"在本机保留记录",settings.keepHistory){v->Store.configure{it.copy(keepHistory=v)}}
            Rule(58.dp)
            Option(G.Trash,"清空下载记录"){open("clear")}
        }
        if(!settings.keepHistory) Text("关闭后仅在本次运行中显示记录，已下载的视频不受影响。",color=dim,fontSize=12.sp,modifier=Modifier.padding(12.dp))
        Section("帮助与说明")
        Panel(radius=20){
            Option(G.Grid,"平台目录","${Platforms.sites.size} 个平台"){open("all")}
            Rule(58.dp)
            Option(G.Help,"使用帮助"){open("help")}
            Rule(58.dp)
            Option(G.Info,"关于拾帧",BuildConfig.VERSION_NAME){open("about")}
        }
        Spacer(Modifier.height(142.dp))
    }
}
@Composable fun Filters(labels:List<String>, selected:Int, change:(Int)->Unit) {
    val fill = if (Night.current) Color(0xFF636366) else Color.White
    Row(Modifier.fillMaxWidth().background(dim.copy(.13f), CircleShape).padding(3.dp)) {
        labels.forEachIndexed { i, text ->
            val active = i == selected
            Box(Modifier.weight(1f).clip(CircleShape).background(if (active) fill else Color.Transparent)
                .clickable(role = Role.Tab) { change(i) }.semantics { this.selected = active }
                .heightIn(min = 44.dp).padding(vertical = 7.dp),
                contentAlignment = Alignment.Center) {
                Text(text, fontSize = 14.sp, textAlign = TextAlign.Center,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, color = ink)
            }
        }
    }
}

@Composable private fun SettingIcon(g: G) {
    val color = when (g) {
        G.Moon, G.Repair -> 0xFF5856D6
        G.Bell, G.Trash -> 0xFFEF3D40
        G.History, G.Info -> 0xFF767680
        G.Grid -> 0xFFFF8D28
        G.Video -> 0xFF22B865
        else -> 0xFF007AFF
    }
    Box(Modifier.size(30.dp).background(Color(color), RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center) { Glyph(g, Color.White, 20) }
}

@Composable fun Section(text:String) {
    Text(text, color = dim, fontSize = 13.sp, lineHeight = 18.sp,
        modifier = Modifier.padding(top = 13.dp, start = 16.dp, bottom = 8.dp).semantics { heading() })
}
@Composable fun Option(g:G,title:String,value:String="",onClick:()->Unit) {
    val stack = value.isNotEmpty() && (LocalDensity.current.fontScale > 1.2f || LocalConfiguration.current.screenWidthDp < 355)
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SettingIcon(g)
        Column(Modifier.padding(horizontal = 12.dp).weight(1f)) {
            Text(title, color = if (g == G.Trash) danger else ink, fontSize = 17.sp, lineHeight = 22.sp)
            if (stack) Text(value, color = dim, fontSize = 14.sp)
        }
        if (!stack && value.isNotEmpty()) Text(value, color = dim, fontSize = 15.sp, modifier = Modifier.padding(end = 5.dp))
        Glyph(G.Right, dim, 15)
    }
}
@Composable fun Toggle(g:G,title:String,value:Boolean,set:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = set)
        .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingIcon(g)
        Text(title, color = ink, fontSize = 17.sp, lineHeight = 22.sp, modifier = Modifier.padding(horizontal = 12.dp).weight(1f))
        GlassSwitch(value, set)
    }
}

@Composable fun SheetBody(title:String,children:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=22.dp).padding(bottom=27.dp)){
        Text(title,color=ink,fontSize=22.sp,fontWeight=bold,modifier=Modifier.padding(bottom=17.dp))
        children()
    }
}
@Composable fun Explanation(text:String){Text(text,color=dim,fontSize=15.sp,lineHeight=24.sp,modifier=Modifier.padding(top=8.dp,bottom=17.dp))}
@Composable fun Choice(title:String,info:String,on:Boolean,action:()->Unit){
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(if(on)tinted else Color.Transparent).clickable(onClick=action).padding(15.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)){
            Text(title,color=if(on)accent else ink,fontSize=16.sp,fontWeight=bold)
            if(info.isNotBlank())Text(info,color=dim,fontSize=13.sp,modifier=Modifier.padding(top=4.dp))
        }
        if(on) Glyph(G.Check,accent,20)
    }
}
@Composable fun Directory(open:(Platform)->Unit) {
    var search by remember {mutableStateOf("")}
    var group by remember {mutableIntStateOf(0)}
    val result=when(group){1->Platforms.china;2->Platforms.global;else->Platforms.sites}.filter {it.matches(search)}
    Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(horizontal=20.dp)){
        Text("全部平台",color=ink,fontWeight=bold,fontSize=23.sp)
        Explanation("可识别 ${Platforms.sites.size} 个平台的链接和视频直链。抖音支持视频与图文，部分作品无法公开保存。")
        BasicTextField(search,{search=it},singleLine=true,textStyle=TextStyle(fontSize=16.sp,color=ink),cursorBrush=SolidColor(accent),
            modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(soft).padding(horizontal=13.dp,vertical=14.dp),
            decorationBox={ inner->Row(verticalAlignment=Alignment.CenterVertically) {
                Glyph(G.Search,dim,19)
                Box(Modifier.padding(start=9.dp).weight(1f)){
                    if(search.isEmpty())Text("搜索平台名称或域名",color=dim,fontSize=15.sp)
                    inner()
                }
            }})
        Spacer(Modifier.height(10.dp))
        Filters(listOf("全部","国内","海外"),group){group=it}
        LazyColumn(Modifier.fillMaxWidth().weight(1f),contentPadding=PaddingValues(bottom=24.dp)){
            if(result.isEmpty()) item { Explanation("未匹配到平台，也可以直接粘贴公开的视频地址尝试提取。") }
            items(result,key={it.key}) { p->
                Row(Modifier.fillMaxWidth().clickable{open(p)}.padding(vertical=12.dp,horizontal=3.dp),verticalAlignment=Alignment.CenterVertically) {
                    Brand(p,40)
                    Column(Modifier.padding(horizontal=12.dp).weight(1f)) {
                        Text(p.title,color=ink,fontSize=15.sp,fontWeight=bold)
                        Text(p.hosts.first(),color=dim,fontSize=12.sp)
                    }
                    Text(p.route.label,color=dim,fontSize=12.sp)
                    Glyph(G.Right,dim,17)
                }
                HorizontalDivider(color=soft)
            }
        }
    }
}
