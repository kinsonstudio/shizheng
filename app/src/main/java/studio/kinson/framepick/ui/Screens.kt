package studio.kinson.framepick.ui

import studio.kinson.framepick.tr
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
import studio.kinson.framepick.engine.UpdateManager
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
    val large = LocalDensity.current.fontScale > 1.25f || (compact && studio.kinson.framepick.AppLanguage.locale.language == "en")
    val focus = LocalFocusManager.current
    val favorites = remember {
        listOf("douyin","bilibili","kuaishou","tiktok","youtube").mapNotNull { Platforms.byKey[it] }
    }
    val isNote = link?.url?.let { "/note/" in it || "/slides/" in it } == true
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(horizontal = if (compact) 16.dp else 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Logo(42)
            Text(tr(R.string.app_name), Modifier.weight(1f).padding(start = 12.dp).semantics { heading() },
                color = ink, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = bold)
            GlassCircle(G.Help, tr(R.string.help)) { open("help") }
        }
        Panel(radius = 24) {
            Column(Modifier.padding(horizontal = 18.dp).padding(top = 8.dp, bottom = 18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (link == null) Glyph(G.Link, accent, 21) else Brand(link.platform, 25)
                    Text(link?.platform?.title ?: tr(R.string.share_link), Modifier.padding(start = 8.dp).weight(1f),
                        color = ink, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (draft.isNotEmpty()) GlyphButton(G.Close, tr(R.string.clear_link), dim) { edit("") }
                    Text(tr(R.string.paste), Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = paste)
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp).wrapContentSize(),
                        color = accent, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
                BasicTextField(
                    value = draft, onValueChange = edit,
                    modifier = Modifier.fillMaxWidth().heightIn(min = if (compact) 78.dp else 100.dp)
                        .padding(vertical = 10.dp).semantics { contentDescription = tr(R.string.link_or_text) },
                    textStyle = TextStyle(color = ink, fontSize = 17.sp, lineHeight = 24.sp),
                    cursorBrush = SolidColor(accent), maxLines = 5,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() })
                ) { inner ->
                    Box {
                        if (draft.isEmpty()) Text(tr(R.string.link_hint), color = dim,
                            fontSize = 17.sp, lineHeight = 26.sp)
                        inner()
                    }
                }
                if (warning.isNotEmpty() || matches.size > 1 || draft.isNotBlank() && link == null) {
                    Text(when {
                        warning.isNotEmpty() -> warning
                        matches.size > 1 -> tr(R.string.multi_link, matches.size)
                        else -> tr(R.string.check_link)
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
                MainButton(if (isNote) tr(R.string.save_photos) else tr(R.string.save_clean), if (isNote) G.Album else G.Down, go)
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
                    Text(tr(R.string.local_repair), fontWeight = FontWeight.SemiBold, color = ink,
                        fontSize = 17.sp, lineHeight = 22.sp)
                    Text(tr(R.string.repair_hint), fontSize = 13.sp, lineHeight = 18.sp, color = dim,
                        modifier = Modifier.padding(top = 3.dp))
                }
                Glyph(G.Right, dim, 16)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr(R.string.favorites), Modifier.weight(1f).semantics { heading() }, color = ink, fontWeight = bold,
                fontSize = 20.sp, lineHeight = 25.sp)
            Row(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) { open("all") }
                .padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.all_platforms), color = accent, fontSize = 15.sp)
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
                        Text(if (p.key == "bilibili") tr(R.string.bili_short) else p.title, color = ink,
                            fontSize = (if (compact) 12 else 13).sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
                    }
                }
                repeat(cols - group.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text(tr(R.string.rights), Modifier.padding(top = 18.dp).align(Alignment.CenterHorizontally),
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
        LargeTitle(tr(R.string.downloads)) {
            if (tasks.any { !it.active }) GlassCircle(G.Trash, tr(R.string.clear_history), clear)
        }
        Filters(listOf(tr(R.string.all),tr(R.string.active),tr(R.string.saved),tr(R.string.unfinished)),filter){filter=it}
        if(list.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(bottom=60.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                Box(Modifier.size(82.dp).clip(RoundedCornerShape(28.dp)).background(tinted),contentAlignment=Alignment.Center){Glyph(G.Folder,accent,40)}
                Spacer(Modifier.height(20.dp))
                Text(listOf(tr(R.string.empty_history),tr(R.string.empty_active),tr(R.string.empty_saved),tr(R.string.empty_incomplete))[filter],color=ink,fontWeight=bold,fontSize=18.sp)
                Spacer(Modifier.height(8.dp))
                Text(tr(R.string.history_tip),color=dim,fontSize=14.sp)
                TextButton(onClick=home){Text(tr(R.string.go_home),fontWeight=bold,color=accent)}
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
                            GlyphButton(G.More,tr(R.string.task_details),dim){detail(t)}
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
                                val label=if(done) (if(t.isAlbum) tr(R.string.view) else tr(R.string.play)) else if(t.active)tr(R.string.cancel) else if(t.inputUri == Store.REVIEW_INPUT) tr(R.string.select_area) else if(t.localImport) tr(R.string.reselect) else if(t.youtubeHelp) tr(R.string.yt_help_action) else if(t.error=="missing" && t.localEdit) tr(R.string.reselect) else tr(R.string.retry)
                                Text(label, color=if(t.active) dim else accent,fontWeight=bold,fontSize=14.sp,
                                    modifier=Modifier.clip(CircleShape).background(if(t.active)soft else tinted)
                                        .clickable { when {done->play(t);t.active->cancel(t);t.youtubeHelp->detail(t);else->retry(t)} }.padding(horizontal=15.dp,vertical=9.dp))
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
        Box(Modifier.size(30.dp).background(Color.Black.copy(.43f),CircleShape),contentAlignment=Alignment.Center){Glyph(if(t.isAlbum) G.Album else G.Play,Color.White,16,if(t.isAlbum)tr(R.string.view) else tr(R.string.play))}
        if(t.duration>0) Text(durationLabel(t.duration),color=Color.White,fontSize=10.sp,modifier=Modifier.align(Alignment.BottomEnd).background(Color.Black.copy(.6f),RoundedCornerShape(4.dp)).padding(horizontal=4.dp))
    }
}
@Composable internal fun Settings(settings:Options,update:UpdateManager.State,open:(String)->Unit,notice:()->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp)){
        LargeTitle(tr(R.string.settings))
        Section(tr(R.string.preferences))
        Panel(radius=20) {
            Option(G.Video,tr(R.string.default_quality),settings.quality.title){ open("quality") }
            Rule(58.dp)
            Option(G.Folder,tr(R.string.destination),settings.folder.path){open("folder")}
            Rule(58.dp)
            Toggle(G.Wifi,tr(R.string.wifi_only),settings.wifiOnly){v->Store.configure { it.copy(wifiOnly=v) }}
            Rule(58.dp)
            Option(G.Bell,tr(R.string.notifications),tr(R.string.manage)){notice()}
        }
        Section(tr(R.string.general))
        Panel(radius=20){
            val language = studio.kinson.framepick.AppLanguage
            val choice = language.choice(LocalContext.current)
            Option(G.Grid, tr(R.string.language), language.options[choice].orEmpty().ifEmpty {
                tr(R.string.system_default)
            }) { open("language") }
            Rule(58.dp)
            Option(G.Moon,tr(R.string.appearance),settings.mode.title){open("theme")}
            Rule(58.dp)
            Toggle(G.Repair,tr(R.string.reduce_transparency),settings.solidControls){ v->Store.configure { it.copy(solidControls=v) } }
            Rule(58.dp)
            Toggle(G.History,tr(R.string.keep_history),settings.keepHistory){v->Store.configure{it.copy(keepHistory=v)}}
            Rule(58.dp)
            Option(G.Trash,tr(R.string.clear_downloads)){open("clear")}
        }
        if(!settings.keepHistory) Text(tr(R.string.history_off),color=dim,fontSize=12.sp,modifier=Modifier.padding(12.dp))
        Section(tr(R.string.support))
        Panel(radius=20){
            Option(G.Grid,tr(R.string.catalog),tr(R.string.site_count, Platforms.sites.size)){open("all")}
            Rule(58.dp)
            Option(G.Video,tr(R.string.yt_tools)){open("youtube")}
            Rule(58.dp)
            Option(G.Clipboard,tr(R.string.logs_title)){open("logs")}
            Rule(58.dp)
            Option(G.Help,tr(R.string.help)){open("help")}
            Rule(58.dp)
            val updateLabel = when (update.phase) {
                UpdateManager.Phase.DOWNLOADING -> if (update.total > 0) tr(R.string.update_percent, update.percent) else tr(R.string.update_running)
                UpdateManager.Phase.VERIFYING -> tr(R.string.update_checking)
                UpdateManager.Phase.READY -> tr(R.string.update_ready, update.release?.version)
                else -> "v${BuildConfig.VERSION_NAME}"
            }
            Option(G.Retry,tr(R.string.check_updates),updateLabel){open("update")}
            Rule(58.dp)
            Option(G.Info,tr(R.string.about)){open("about")}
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
        Text(tr(R.string.all_platforms),color=ink,fontWeight=bold,fontSize=23.sp)
        Explanation(tr(R.string.site_intro, Platforms.sites.size))
        BasicTextField(search,{search=it},singleLine=true,textStyle=TextStyle(fontSize=16.sp,color=ink),cursorBrush=SolidColor(accent),
            modifier=Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(soft).padding(horizontal=13.dp,vertical=14.dp),
            decorationBox={ inner->Row(verticalAlignment=Alignment.CenterVertically) {
                Glyph(G.Search,dim,19)
                Box(Modifier.padding(start=9.dp).weight(1f)){
                    if(search.isEmpty())Text(tr(R.string.site_search),color=dim,fontSize=15.sp)
                    inner()
                }
            }})
        Spacer(Modifier.height(10.dp))
        Filters(listOf(tr(R.string.all),tr(R.string.domestic),tr(R.string.international)),group){group=it}
        LazyColumn(Modifier.fillMaxWidth().weight(1f),contentPadding=PaddingValues(bottom=24.dp)){
            if(result.isEmpty()) item { Explanation(tr(R.string.site_not_found)) }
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
