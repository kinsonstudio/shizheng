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
import androidx.activity.viewModels
import androidx.core.content.FileProvider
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

private const val PROJECT_URL = "https://github.com/kinsonstudio/shizheng"

class MainActivity : ComponentActivity() {
    private val updates by viewModels<UpdateManager>()
    private fun launchInstaller() {
        if (updates.state.value.phase != UpdateManager.Phase.READY || !updates.apk.isFile) {
            toast(tr(R.string.apk_gone))
            updates.check(true)
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.updates", updates.apk)
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri(tr(R.string.update_clip), uri)
            })
        }.onFailure { toast(tr(R.string.installer_error)) }
    }
    private var shared by mutableStateOf<Pair<Long,String>?>(null)
    private var openList by mutableLongStateOf(0L)
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLanguage.refresh(this)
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
        runCatching { startActivity(i) }.onFailure { toast(tr(R.string.no_viewer)) }
    }
    /** Ask the user's browser to host the page in a Custom Tab. The browser owns the login. */
    private fun youtubePage(url: String) {
        if (url !in setOf(YOUTUBE_SIGN_IN, STUDIO, STUDIO_HELP) && Links.youtubeVideo(url) != url) return
        val tab = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
            putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
        }
        launchSafe(tab)
    }

    private fun media(t:Task, send:Boolean) {
        val uri = Uri.parse(t.uri)
        if (runCatching { contentResolver.openFileDescriptor(uri,"r")?.use { it.statSize } }.getOrNull() == null) {
            toast(tr(R.string.file_missing)); return
        }
        val type = mimeFor(t.name.substringAfterLast('.'))
        val intent = if(send) Intent(Intent.ACTION_SEND).apply {
            this.type=type
            putExtra(Intent.EXTRA_STREAM,uri)
            clipData=ClipData.newRawUri(t.label,uri)
        } else Intent(Intent.ACTION_VIEW).setDataAndType(uri,type)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchSafe(if(send) Intent.createChooser(intent,tr(R.string.share_video)) else intent)
    }

    private fun sharePictures(task:Task,page:Int?=null) {
        val uris=ArrayList((if(page==null) task.photos else listOf(task.photos[page])).map(Uri::parse))
        if(uris.isEmpty()) return
        val multiple=uris.size>1
        val send=Intent(if(multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
            type="image/*"
            clipData=ClipData.newUri(contentResolver,tr(R.string.album),uris.first()).also { clips ->
                uris.drop(1).forEach { clips.addItem(ClipData.Item(it)) }
            }
            if(multiple) putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
            else putExtra(Intent.EXTRA_STREAM,uris[0])
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launchSafe(Intent.createChooser(send,tr(R.string.share_images)))
    }
    private fun copyCaption(t:Task) {
        getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(tr(R.string.caption),t.caption))
        if(Build.VERSION.SDK_INT<33) toast(tr(R.string.copied))
    }

    @OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
    @Composable private fun App() {
        val settings by Store.options.collectAsStateWithLifecycle()
        val tasks by Store.tasks.collectAsStateWithLifecycle()
        val updateState by updates.state.collectAsStateWithLifecycle()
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
        var restoreUpdate by rememberSaveable { mutableStateOf(false) }
        var sheet by remember { mutableStateOf(if (restoreUpdate) "update" else "") }
        SideEffect { restoreUpdate = sheet == "update" }
        var pendingInstall by rememberSaveable { mutableStateOf<String?>(null) }
        val allowInstall = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            sheet = "update"
            if (packageManager.canRequestPackageInstalls()) {
                if (updates.state.value.phase == UpdateManager.Phase.IDLE) updates.check()
                pendingInstall = "approved"
            } else {
                pendingInstall = null
                toast(tr(R.string.install_denied))
            }
        }
        LaunchedEffect(pendingInstall, updateState.phase) {
            if (pendingInstall == "approved" && updateState.phase !in
                setOf(UpdateManager.Phase.IDLE, UpdateManager.Phase.CHECKING)) {
                pendingInstall = null
                if (updateState.phase == UpdateManager.Phase.READY && packageManager.canRequestPackageInstalls())
                    launchInstaller()
            }
        }
        fun installUpdate() {
            if (packageManager.canRequestPackageInstalls()) launchInstaller()
            else runCatching {
                allowInstall.launch(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")))
            }.onFailure { toast(tr(R.string.install_allow)) }
        }
        var selected by remember { mutableStateOf<Platform?>(null) }
        var chosen by remember { mutableStateOf<Task?>(null) }
        var warning by rememberSaveable { mutableStateOf("") }
        var focusList by remember { mutableIntStateOf(0) }
        val chooseVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && uri.scheme=="content") {
                // Only the selected file is used. No broad gallery access and no persistence of grants.
                chosen=Task(
                    id=java.util.UUID.randomUUID().toString(),
                    source=uri.toString(),key="direct",host=tr(R.string.device_video),
                    quality=settings.quality,folder=settings.folder,title=tr(R.string.local_video),
                    uri=uri.toString(),stage=Stage.SAVED
                )
                sheet="repair"
            }
        }
        val matches = remember(draft) { Links.findAll(draft) }
        fun fill(text:String) {
            draft=text.take(32768)
            warning=if(text.isBlank()) tr(R.string.clipboard_empty) else if (Links.first(draft)==null) tr(R.string.link_invalid) else ""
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
            } else toast(tr(R.string.duplicate))
            tab=1; focusList++
        }
        val importVideo = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri?.scheme == "content" && !uri.authority.isNullOrBlank() && uri.authority != "$packageName.updates") {
                submit(Task(id=java.util.UUID.randomUUID().toString(), source=uri.toString(),
                    key="youtube", host="youtube.com", quality=settings.quality, folder=settings.folder,
                    title=tr(R.string.yt_my_upload), method="import",cleanPolicy=false))
            }
        }
        fun pickDownload() {
            importVideo.launch(arrayOf("video/mp4", "video/webm"))
        }
        fun retryPublic(t: Task) {
            val link = Links.first(t.source)
            if (link?.platform?.key != "youtube") { toast(tr(R.string.link_invalid)); return }
            submit(Task(t.id, link.url, link.platform.key, link.host, t.quality, t.folder))
        }
        fun review(t: Task) {
            if (Store.pendingFile(t.id).isFile) {
                chosen = t.copy(stage = Stage.REVIEW)
                sheet = "repair"
            } else {
                toast(tr(R.string.cache_miss))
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
                warning=if(draft.isBlank()) tr(R.string.paste_first) else tr(R.string.link_not_found)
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
                                    {chosen=it;sheet="task"},{Store.cancel(it.id)},{if(it.localImport) pickDownload()
                                    else if(it.inputUri == Store.REVIEW_INPUT) review(it)
                                    else if(it.localEdit && it.error in setOf("missing","scan_empty","scan_failed")) {
                                        if(it.error=="missing") chooseVideo.launch(arrayOf("video/*"))
                                        else { chosen=it.copy(uri=it.inputUri,duration=0);sheet="repair" }
                                    } else submit(it.copy(stage=Stage.WAIT,cleanPolicy=true,percent=0,created=System.currentTimeMillis(),error="",size=0,total=0,rate=0))},
                                    ::showMedia)
                                else -> Settings(settings,updateState,{sheet=it},::enableNotices)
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
                                title=item.label.take(42) + tr(R.string.clean_suffix), inputUri=item.uri, regions=boxes, method=method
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
                                "logs", "taskLogs" -> DiagnosticsSheet(
                                    if (sheet == "taskLogs") chosen?.id else null, settings.keepHistory
                                ) { report ->
                                    getSystemService(android.content.ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText(tr(R.string.logs_title),report))
                                    toast(tr(R.string.logs_copied))
                                }
                                "youtube", "youtubeTask" -> YouTubeSheet(
                                    task?.takeIf { sheet == "youtubeTask" && it.youtubeHelp },
                                    ::youtubePage, ::pickDownload, ::retryPublic
                                ) { sheet=if (sheet == "youtubeTask") "taskLogs" else "logs" }
                                "all" -> Directory {selected=it; sheet="platform"}
                                "platform" -> selected?.let { platform ->
                                    SheetBody(platform.title) {
                                        Row(verticalAlignment=Alignment.CenterVertically){
                                            Brand(platform,46)
                                            Spacer(Modifier.width(14.dp))
                                            Column {Text(platform.hosts.first(),fontWeight=bold,color=ink); Text(platform.route.label,color=dim,fontSize=13.sp)}
                                        }
                                        Explanation(platform.note.ifBlank { if(platform.route==Route.PAGE) tr(R.string.web_help) else tr(R.string.site_help) })
                                        MainButton(tr(R.string.paste_link),G.Clipboard,::paste)
                                        if (platform.key == "youtube") Option(G.Shield,tr(R.string.yt_tools)){sheet="youtube"}
                                        TextButton(onClick={sheet="";launchSafe(Intent(Intent.ACTION_VIEW, Uri.parse(platform.home)))},Modifier.align(Alignment.CenterHorizontally)) { Text(tr(R.string.open_site, platform.title),color=accent) }
                                    }
                                }
                                "quality" -> SheetBody(tr(R.string.quality)) {
                                    Quality.entries.forEach { q -> Choice(q.title,q.desc,settings.quality==q) {Store.configure { it.copy(quality=q) };sheet=""} }
                                    Explanation(tr(R.string.quality_tip))
                                }
                                "folder" -> SheetBody(tr(R.string.destination)) {
                                    Folder.entries.forEach { f -> Choice(f.title, f.path,settings.folder==f){Store.configure { it.copy(folder=f) };sheet=""} }
                                }
                                "language" -> SheetBody(tr(R.string.language)) {
                                    val selectedLanguage = AppLanguage.choice(this@MainActivity)
                                    AppLanguage.options.forEach { (tag, label) ->
                                        Choice(label.ifEmpty { tr(R.string.system_default) }, "", tag == selectedLanguage) {
                                            sheet = ""
                                            if (tag != selectedLanguage) AppLanguage.select(this@MainActivity, tag)
                                        }
                                    }
                                }
                                "theme" -> SheetBody(tr(R.string.appearance)) {
                                    ThemeMode.entries.forEach { m->Choice(m.title,"",settings.mode==m){Store.configure{it.copy(mode=m)};sheet=""} }
                                }
                                "clear" -> SheetBody(tr(R.string.clear_title)) {
                                    Explanation(tr(R.string.clear_detail))
                                    MainButton(tr(R.string.clear_confirm),G.Trash){Store.clear();sheet=""}
                                    TextButton({sheet=""}, Modifier.align(Alignment.CenterHorizontally)){ Text(tr(R.string.cancel)) }
                                }
                                "repeat" -> SheetBody(tr(R.string.saved_before)) {
                                    Explanation(task?.label.orEmpty())
                                    MainButton(tr(R.string.open_saved),G.Play){ task?.let(::showMedia) }
                                    TextButton({matches.firstOrNull()?.let { submit(Task.fresh(it,settings)) }}, Modifier.align(Alignment.CenterHorizontally)){Text(tr(R.string.download_again))}
                                }
                                "task" -> task?.let { t->
                                    SheetBody(t.stage.title) {
                                        Text(t.label,color=ink,fontWeight=bold,maxLines=3)
                                        Explanation(if(t.stage==Stage.SAVED) "${t.outputPath}/${t.name}\n${t.statusLine}  ${t.outcome}" else t.statusLine)
                                        if(t.inputUri == Store.REVIEW_INPUT && !t.active) {
                                            MainButton(tr(R.string.mark_region),G.Repair){review(t)}
                                        } else if(t.stage==Stage.SAVED && t.photos.isNotEmpty()){
                                            MainButton(tr(R.string.view_photos, t.photos.size),G.Album){showMedia(t)}
                                            if(t.caption.isNotBlank()) Option(G.Clipboard,tr(R.string.copy_full_caption)){copyCaption(t);sheet=""}
                                            Option(G.Share,tr(R.string.share_all)){sheet="";sharePictures(t)}
                                        } else if(t.stage==Stage.SAVED) {
                                            MainButton(tr(R.string.play_video),G.Play){sheet="";media(t,false)}
                                            Option(G.Repair,tr(R.string.remove_mark),tr(R.string.repair_modes)){chosen=t;sheet="repair"}
                                            Option(G.Share,tr(R.string.share_video)){sheet="";media(t,true)}
                                        }
                                        if(t.youtubeHelp) {
                                            MainButton(tr(R.string.yt_tools),G.Shield){sheet="youtubeTask"}
                                            Option(G.Retry,tr(R.string.yt_public_retry)){retryPublic(t)}
                                        }
                                        if(t.stage == Stage.FAILED)
                                            Option(G.Clipboard,tr(R.string.logs_task)){sheet="taskLogs"}
                                        if(!t.source.startsWith("content:")) {
                                            Option(G.Link,tr(R.string.reuse_link)){fill(t.source)}
                                        Option(G.Clipboard,tr(R.string.copy_link)){getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(tr(R.string.video_link),t.source));sheet=""}
                                        }
                                        if(!t.active) Option(G.Trash,if(t.inputUri == Store.REVIEW_INPUT) tr(R.string.remove_temp) else tr(R.string.remove_keep)){Store.clear(t.id);sheet=""}
                                        else if(t.stage!=Stage.PUBLISH) Option(G.Close,tr(R.string.cancel_download)){Store.cancel(t.id);sheet=""}
                                    }
                                }
                                "update" -> UpdateSheet(
                                    updates, updateState, ::installUpdate,
                                    open = { url -> launchSafe(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                )
                                "about" -> SheetBody(tr(R.string.about)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Logo(60)
                                        Column(Modifier.padding(start = 14.dp)) {
                                            Text(tr(R.string.app_name) + "  " + BuildConfig.VERSION_NAME,
                                                color = ink, fontSize = 19.sp, fontWeight = bold)
                                            Text(tr(R.string.developer), color = dim, fontSize = 15.sp)
                                        }
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Option(G.Retry,tr(R.string.check_updates)){sheet="update"}
                                    Option(G.External,tr(R.string.project_home)){launchSafe(Intent(Intent.ACTION_VIEW,Uri.parse(PROJECT_URL)))}
                                    Option(G.History, tr(R.string.releases)) {
                                        launchSafe(Intent(Intent.ACTION_VIEW, Uri.parse(ServerUpdates.page)))
                                    }
                                    Option(G.Help, tr(R.string.issues)) {
                                        launchSafe(Intent(Intent.ACTION_VIEW, Uri.parse(PROJECT_URL + "/issues")))
                                    }
                                    Explanation(tr(R.string.about_privacy))
                                    Explanation(tr(R.string.credits))
                                    Option(G.External,"AndroidLiquidGlass"){launchSafe(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/Kyant0/AndroidLiquidGlass")))}
                                    Option(G.External,"yt-dlp"){launchSafe(Intent(Intent.ACTION_VIEW,Uri.parse("https://github.com/yt-dlp/yt-dlp")))}
                                }
                                else -> SheetBody(tr(R.string.help_title)) {
                                    Explanation(tr(R.string.help_steps))
                                    Explanation(tr(R.string.help_albums))
                                    Explanation(tr(R.string.help_repair))
                                    Explanation(tr(R.string.help_use))
                                    MainButton(tr(R.string.sample),G.Video,::example)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
