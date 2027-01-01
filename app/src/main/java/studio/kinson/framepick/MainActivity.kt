package studio.kinson.framepick

import android.Manifest
import android.content.res.Configuration
import android.content.*
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import studio.kinson.framepick.data.*
import studio.kinson.framepick.engine.*
import studio.kinson.framepick.ui.*

class MainActivity : ComponentActivity() {
    private var shared by mutableStateOf<Pair<Long,String>?>(null)
    private var openList by mutableLongStateOf(0L)
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        enableEdgeToEdge()
        if (savedInstanceState == null) accept(intent)
        setContent { App() }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        accept(intent)
    }
    private fun accept(value: Intent) {
        if (value.action == Intent.ACTION_SEND && value.type == "text/plain") {
            val s = value.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty().take(32768)
            shared=System.nanoTime() to s
        }
        if(value.action==DownloadService.OPEN_DOWNLOADS) openList=System.nanoTime()
    }
    private fun toast(message: String) = Toast.makeText(this,message,Toast.LENGTH_SHORT).show()
    private fun enableNotices() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else launchSafe(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,packageName))
    }
    private fun launchSafe(i:Intent) {
        runCatching { startActivity(i) }.onFailure { toast("没有可用的应用，请在文件管理器中打开") }
    }
    private fun media(t:Task, send:Boolean) {
        val uri = Uri.parse(t.uri)
        if (runCatching { contentResolver.openFileDescriptor(uri,"r")?.use { it.statSize } }.getOrNull() == null) {
            toast("文件已移走或删除"); return
        }
        val type = mimeFor(t.name.substringAfterLast('.'))
        val intent = if(send) Intent(Intent.ACTION_SEND).apply {
            this.type=type
            putExtra(Intent.EXTRA_STREAM,uri)
            clipData=ClipData.newRawUri(t.label,uri)
        } else Intent(Intent.ACTION_VIEW).setDataAndType(uri,type)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchSafe(if(send) Intent.createChooser(intent,"分享视频") else intent)
    }

    private fun sharePictures(task:Task,page:Int?=null) {
        val uris=ArrayList((if(page==null) task.photos else listOf(task.photos[page])).map(Uri::parse))
        if(uris.isEmpty()) return
        val multiple=uris.size>1
        val send=Intent(if(multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
            type="image/*"
            clipData=ClipData.newUri(contentResolver,"图文",uris.first()).also { clips ->
                uris.drop(1).forEach { clips.addItem(ClipData.Item(it)) }
            }
            if(multiple) putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
            else putExtra(Intent.EXTRA_STREAM,uris[0])
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launchSafe(Intent.createChooser(send,"分享图片"))
    }
    private fun copyCaption(t:Task) {
        getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("图文文案",t.caption))
        if(Build.VERSION.SDK_INT<33) toast("已复制文案")
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Composable private fun App() {
        val settings by Store.options.collectAsStateWithLifecycle()
        val tasks by Store.tasks.collectAsStateWithLifecycle()
        val night = when(settings.mode){ ThemeMode.AUTO -> isSystemInDarkTheme(); ThemeMode.DARK -> true; else -> false }
        val view = LocalView.current
        val focus = LocalFocusManager.current
        var tab by rememberSaveable { mutableIntStateOf(0) }
        SideEffect {
            WindowCompat.getInsetsController(window,view).apply {
                isAppearanceLightStatusBars = !night
                isAppearanceLightNavigationBars = !night
            }
        }
        var draft by rememberSaveable { mutableStateOf("") }
        var sheet by remember { mutableStateOf("") }
        var selected by remember { mutableStateOf<Platform?>(null) }
        var chosen by remember { mutableStateOf<Task?>(null) }
        var warning by rememberSaveable { mutableStateOf("") }
        var focusList by remember { mutableIntStateOf(0) }
        val chooseVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && uri.scheme=="content") {
                // Only the selected file is used. No broad gallery access and no persistence of grants.
                chosen=Task(
                    id=java.util.UUID.randomUUID().toString(),
                    source=uri.toString(),key="direct",host="手机视频",
                    quality=settings.quality,folder=settings.folder,title="本地视频",
                    uri=uri.toString(),stage=Stage.SAVED
                )
                sheet="repair"
            }
        }
        val matches = remember(draft) { Links.findAll(draft) }
        fun fill(text:String) {
            draft=text.take(32768)
            warning=if(text.isBlank()) "剪贴板里没有文字，请先复制视频链接" else if (Links.first(draft)==null) "没有找到有效视频链接，请重新复制" else ""
            sheet=""; tab=0; focus.clearFocus()
        }
        fun paste() {
            val value=runCatching { getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0) }
                .getOrNull()
            fill(value?.text?.toString() ?: value?.uri?.toString().orEmpty())
        }
        fun submit(task:Task) {
            focus.clearFocus()
            sheet=""
            if(DownloadService.start(this@MainActivity, task)) {
                draft=""; warning=""
            } else toast("相同链接已在下载队列中")
            tab=1; focusList++
        }
        fun review(t: Task) {
            if (Store.pendingFile(t.id).isFile) {
                chosen = t.copy(stage = Stage.REVIEW)
                sheet = "repair"
            } else {
                toast("临时文件已清理，正在重新获取")
                submit(Task(t.id, t.source, t.key, t.host, t.quality, t.folder))
            }
        }
        fun showMedia(t:Task) {
            if(t.photos.isNotEmpty()) { chosen=t; sheet="photos" }
            else { sheet=""; media(t,false) }
        }
        fun go() {
            val link=matches.firstOrNull()
            if (link==null) {
                warning=if(draft.isBlank()) "请先粘贴视频链接" else "未识别到公开链接，请检查文案"
                return
            }
            val old=tasks.firstOrNull { it.source==link.url && it.stage==Stage.SAVED && !it.localEdit && it.cleanPolicy && (it.key !in setOf("douyin","kuaishou","tiktok","kwai") || it.outcome.isNotEmpty()) }
            if(old!=null){chosen=old;sheet="repeat"} else submit(Task.fresh(link,settings))
        }
        fun example() = fill("https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4")
        LaunchedEffect(shared) { shared?.let { fill(it.second) } }
        LaunchedEffect(openList) { if(openList!=0L){tab=1;sheet=""; focusList++} }
        BackHandler(tab!=0 && sheet=="") { tab=0 }
        val colors = if (night) darkColorScheme(primary=Color(0xFF70B7FF),surface=Color(0xFF1C1C1E))
            else lightColorScheme(primary=Color(0xFF005FC9),surface=Color.White)
        MaterialTheme(colorScheme=colors) {
            val backdrop=rememberLayerBackdrop()
            val config = LocalConfiguration.current
            val themed = remember(config, night) {
                Configuration(config).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                        (if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
                }
            }
            CompositionLocalProvider(Night provides night, Solid provides settings.solidControls, LocalConfiguration provides themed) {
                Box(Modifier.fillMaxSize().background(base),contentAlignment=Alignment.TopCenter) {
                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(base).imePadding(),contentAlignment=Alignment.TopCenter) {
                        if (tab == 0) AppCanvas()
                        val region = Modifier.statusBarsPadding().displayCutoutPadding()
                        Box(Modifier.widthIn(max=610.dp).fillMaxSize().then(region)){
                            when(tab) {
                                0 -> Home(draft, matches, warning, settings, {draft=it.take(32768);warning=""}, ::paste, ::go, {focus.clearFocus();chooseVideo.launch(arrayOf("video/*"))},
                                    {focus.clearFocus();sheet=it},{selected=it;sheet="platform"})
                                1 -> Library(tasks,focusList,{tab=0},{sheet="clear"},
                                    {chosen=it;sheet="task"},{Store.cancel(it.id)},{if(it.inputUri == Store.REVIEW_INPUT) review(it)
                                    else if(it.localEdit && it.error in setOf("missing","scan_empty","scan_failed")) {
                                        if(it.error=="missing") chooseVideo.launch(arrayOf("video/*"))
                                        else { chosen=it.copy(uri=it.inputUri,duration=0);sheet="repair" }
                                    } else submit(it.copy(stage=Stage.WAIT,cleanPolicy=true,percent=0,created=System.currentTimeMillis(),error="",size=0,total=0,rate=0))},
                                    ::showMedia)
                                else -> Settings(settings,{sheet=it},::enableNotices)
                            }
                        }
                    }
                    if(!WindowInsets.isImeVisible) Box(Modifier.align(Alignment.BottomCenter)) {
                        Nav(backdrop,tab,tasks.count { it.active }) { tab=it;focus.clearFocus() }
                    }
                }
                if(sheet=="photos"){
                    chosen?.let { item -> PhotoReader(item,{sheet=""},{copyCaption(item)}){sharePictures(item,it)} }
                } else if(sheet=="repair") {

                    chosen?.let { item ->
                        RepairDialog(item, close={sheet=""}) { boxes,method ->
                            val edit = if (item.stage == Stage.REVIEW) item.copy(
                                stage=Stage.WAIT, inputUri=Store.REVIEW_INPUT, regions=boxes, method=method,
                                error="", percent=0, created=System.currentTimeMillis()
                            ) else Task(
                                id=java.util.UUID.randomUUID().toString(), source=item.source, key=item.key,
                                host=item.host, quality=item.quality, folder=settings.folder,
                                title=item.label.take(42) + " · 去水印", inputUri=item.uri, regions=boxes, method=method
                            )
                            submit(edit)
                        }
                    }
                } else if(sheet.isNotEmpty()) {
                    key(sheet) {
                        ModalBottomSheet(onDismissRequest={sheet=""}, containerColor=paper,
                            sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true), contentColor=ink) {
                            val task = tasks.find { it.id==chosen?.id } ?: chosen
                            when(sheet) {
                                "all" -> Directory {selected=it; sheet="platform"}
                                "platform" -> selected?.let { platform ->
                                    SheetBody(platform.title) {
                                        Row(verticalAlignment=Alignment.CenterVertically){
                                            Brand(platform,46)
                                            Spacer(Modifier.width(14.dp))
                                            Column {Text(platform.hosts.first(),fontWeight=bold,color=ink); Text(platform.route.label,color=dim,fontSize=13.sp)}
                                        }
                                        Explanation(platform.note.ifBlank { if(platform.route==Route.PAGE) "尝试识别公开网页中的视频地址。仅限客户端、需授权或受保护的内容无法提取。" else "在平台内打开单条公开视频，选择分享并复制链接，再回到拾帧粘贴。需要登录或付费的内容无法下载。" })
                                        MainButton("粘贴链接",G.Clipboard,::paste)
                                        TextButton(onClick={sheet="";launchSafe(Intent(Intent.ACTION_VIEW, Uri.parse(platform.home)))},Modifier.align(Alignment.CenterHorizontally)) { Text("打开${platform.title}",color=accent) }
                                    }
                                }
                                "quality" -> SheetBody("下载画质") {
                                    Quality.entries.forEach { q -> Choice(q.title,q.desc,settings.quality==q) {Store.configure { it.copy(quality=q) };sheet=""} }
                                    Explanation("优先选取对应画质。平台仅提供一种画质时，保存原有视频。")
                                }
                                "folder" -> SheetBody("保存位置") {
                                    Folder.entries.forEach { f -> Choice(f.title, f.path,settings.folder==f){Store.configure { it.copy(folder=f) };sheet=""} }
                                }
                                "theme" -> SheetBody("外观") {
                                    ThemeMode.entries.forEach { m->Choice(m.title,"",settings.mode==m){Store.configure{it.copy(mode=m)};sheet=""} }
                                }
                                "clear" -> SheetBody("清空下载记录？") {
                                    Explanation("只清除已结束的记录。视频和图片会保留，保存在记录中的图文文案会一并清除。")
                                    MainButton("确认清空",G.Trash){Store.clear();sheet=""}
                                    TextButton({sheet=""}, Modifier.align(Alignment.CenterHorizontally)){ Text("取消") }
                                }
                                "repeat" -> SheetBody("已保存过这个作品") {
                                    Explanation(task?.label.orEmpty())
                                    MainButton("查看已保存的作品",G.Play){ task?.let(::showMedia) }
                                    TextButton({matches.firstOrNull()?.let { submit(Task.fresh(it,settings)) }}, Modifier.align(Alignment.CenterHorizontally)){Text("重新提取无水印版本")}
                                }
                                "task" -> task?.let { t->
                                    SheetBody(t.stage.title) {
                                        Text(t.label,color=ink,fontWeight=bold,maxLines=3)
                                        Explanation(if(t.stage==Stage.SAVED) "${t.outputPath}/${t.name}\n${t.statusLine}  ${t.outcome}" else t.statusLine)
                                        if(t.inputUri == Store.REVIEW_INPUT && !t.active) {
                                            MainButton("框选水印",G.Repair){review(t)}
                                        } else if(t.stage==Stage.SAVED && t.photos.isNotEmpty()){
                                            MainButton("查看 ${t.photos.size} 张图片",G.Album){showMedia(t)}
                                            if(t.caption.isNotBlank()) Option(G.Clipboard,"复制图文文案"){copyCaption(t);sheet=""}
                                            Option(G.Share,"分享全部图片"){sheet="";sharePictures(t)}
                                        } else if(t.stage==Stage.SAVED) {
                                            MainButton("播放视频",G.Play){sheet="";media(t,false)}
                                            Option(G.Repair,"视频去水印","自动、框选或裁边"){chosen=t;sheet="repair"}
                                            Option(G.Share,"分享视频"){sheet="";media(t,true)}
                                        }
                                        if(!t.source.startsWith("content:")) {
                                            Option(G.Link,"重新填入链接"){fill(t.source)}
                                        Option(G.Clipboard,"复制原链接"){getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("视频链接",t.source));sheet=""}
                                        }
                                        if(!t.active) Option(G.Trash,if(t.inputUri == Store.REVIEW_INPUT) "移除记录和临时文件" else "移除记录，保留文件"){Store.clear(t.id);sheet=""}
                                        else if(t.stage!=Stage.PUBLISH) Option(G.Close,"取消下载"){Store.cancel(t.id);sheet=""}
                                    }
                                }
                                "about" -> SheetBody("关于拾帧") {
                                    Logo(52)
                                    Explanation("拾帧  ${BuildConfig.VERSION_NAME} · 视频与图文\n链接在设备上解析，直接访问平台及其媒体服务器。不会自动读取剪贴板，也不需要账号。开启历史记录后，原链接会保存在应用私有目录。")
                                    Explanation("使用 AndroidLiquidGlass、ML Kit 中文识别、yt-dlp 2026.12.12、yt-dlp-ejs、Python、QuickJS 与 FFmpeg。图标选自 Simple Icons，各商标归原权利人所有。")
                                    Option(G.External,"AndroidLiquidGlass"){launchSafe(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/Kyant0/AndroidLiquidGlass")))}
                                    Option(G.External,"yt-dlp"){launchSafe(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/yt-dlp/yt-dlp")))}
                                }
                                else -> SheetBody("如何保存作品") {
                                    Explanation("1   打开视频或抖音图文，点「分享」并复制链接。\n2   回到拾帧粘贴，整段分享文案也可以。\n3   点「一键无水印下载」，在下载页查看进度。")
                                    Explanation("抖音图文将按顺序保存图片，在下载记录里可滑动看图或复制文案。视频优先使用公开播放源。抖音、快手和 TikTok 视频还会在手机上抽帧识别平台角标。")
                                    Explanation("自动识别可能漏掉复杂水印。如果仍有残留，点「本地去水印」选中视频，拖动框住水印填补，或选择裁边保留中间画面。另存副本会保留原视频。")
                                    Explanation("仅供学习，请只保存自己创作或已获授权的视频。示例使用 MDN 公开的 CC0 花朵短片。")
                                    MainButton("填入示例链接",G.Video,::example)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
