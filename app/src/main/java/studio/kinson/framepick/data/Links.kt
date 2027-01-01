package studio.kinson.framepick.data

import java.net.IDN
import java.net.URI
import java.util.Locale

enum class Route(val label: String) { SITE("站点解析"), PAGE("公开页面"), FILE("视频直链") }

data class Platform(
    val key: String,
    val title: String,
    val hosts: List<String>,
    val international: Boolean = false,
    val route: Route = Route.SITE,
    val alias: String = "",
    val note: String = "",
) {
    val home: String get() = "https://${hosts.first()}/"
    fun handles(host: String) = hosts.any { host == it || host.endsWith(".$it") }
    fun matches(search: String) = search.isBlank() ||
        (listOf(key, title, alias, route.label) + hosts).any { it.contains(search.trim(), true) }
}

object Platforms {
    private fun cn(key: String, name: String, domains: String, alias: String = "", note: String = "", route: Route = Route.SITE) =
        Platform(key, name, domains.split(' '), false, route, alias, note)
    private fun world(key: String, name: String, domains: String, alias: String = "", note: String = "", route: Route = Route.SITE) =
        Platform(key, name, domains.split(' '), true, route, alias, note)
    val china = listOf(
        cn("bilibili", "哔哩哔哩", "bilibili.com b23.tv bilibili.cn bilivideo.com", "B站 B 站 BV", "支持 BV、av 视频页与 b23.tv 短链。分 P 视频请打开对应分集后复制链接。"),
        cn("douyin", "抖音", "douyin.com iesdouyin.com amemv.com", "DY", "粘贴公开单条视频或图文链接。图集按原顺序保存，文案可在下载记录中复制。"),
        cn("kuaishou", "快手", "kuaishou.com gifshow.com kuaishou.cn kspkg.com", "KS 快手极速版", "尝试读取分享页公开提供的播放地址。只在客户端内播放的作品无法保存。", Route.PAGE),
        cn("weibo", "微博", "weibo.com weibo.cn t.cn weibo.tv", "新浪微博 sina"),
        cn("ixigua", "西瓜视频", "ixigua.com xigua.com", "西瓜"),
        cn("toutiao", "今日头条", "toutiao.com toutiaoimg.com", "头条"),
        cn("acfun", "AcFun", "acfun.cn acfun.tv", "A站 A 站"),
        cn("zhihu", "知乎", "zhihu.com", "知视频", "支持知乎的 zvideo 视频网址。"),
        cn("tencent", "腾讯视频", "v.qq.com m.v.qq.com film.qq.com", "v.qq"),
        cn("youku", "优酷", "youku.com", "优酷视频"),
        cn("iqiyi", "爱奇艺", "iqiyi.com iq.com qiyi.com", "奇艺"),
        cn("mgtv", "芒果 TV", "mgtv.com hunantv.com", "芒果TV"),
        cn("wechat", "微信视频号", "channels.weixin.qq.com weixin.qq.com weixinbridge.com", "微信 公众号 WeChat", "仅尝试带公开网页地址的视频。不支持视频号口令、二维码或仅能在微信内打开的内容。", Route.PAGE),
        cn("haokan", "好看视频", "haokan.baidu.com haokan.com", "百度好看", route = Route.PAGE),
        cn("sohu", "搜狐视频", "tv.sohu.com v.sohu.com sohu.com", "搜狐"),
        cn("cctv", "央视网", "tv.cctv.com cctv.com cctv.cn cntv.cn cntv.com", "央视 CCTV"),
        cn("yangshipin", "央视频", "yangshipin.cn", "央视", route = Route.PAGE),
        cn("pear", "梨视频", "pearvideo.com", "Pear Video"),
        cn("douyu", "斗鱼", "v.douyu.com douyu.com", "斗鱼视频", "请使用已发布的点播视频或剪辑，暂不录制直播。"),
        cn("huya", "虎牙", "v.huya.com huya.com", "虎牙视频", "支持公开点播页，暂不录制直播。"),
        cn("meipai", "美拍", "meipai.com"),
        cn("56", "56 视频", "56.com", "我乐网"),
        cn("sina", "新浪视频", "video.sina.com.cn video.sina.cn", "Sina"),
        cn("kankan", "看看新闻", "kankanews.com"),
        cn("pipix", "皮皮虾", "pipix.com pipixia.com", route = Route.PAGE),
        cn("weishi", "微视", "weishi.qq.com weishi.com", "腾讯微视", route = Route.PAGE),
        cn("netease", "网易视频", "v.163.com 163.com 126.net", "网易新闻", route = Route.PAGE),
    )
    val global = listOf(
        world("youtube", "YouTube", "youtube.com youtu.be youtube-nocookie.com", "油管 Shorts YT", "支持单条视频、Shorts 和 youtu.be 短链接。部分地区或视频会要求登录验证。"),
        world("tiktok", "TikTok", "tiktok.com tiktokv.com", "国际版抖音 抖音海外版", "支持公开作品与 vm.tiktok.com、vt.tiktok.com 分享链接。"),
        world("instagram", "Instagram", "instagram.com instagr.am", "IG Ins Reels", "支持含视频的公开帖子和 Reels。若平台要求登录，任务会停止。"),
        world("x", "X", "x.com twitter.com t.co", "Twitter 推特"),
        world("facebook", "Facebook", "facebook.com fb.watch fb.com facebook.watch", "FB 脸书"),
        world("vimeo", "Vimeo", "vimeo.com"),
        world("reddit", "Reddit", "reddit.com redd.it redditmedia.com"),
        world("pinterest", "Pinterest", "pinterest.com pin.it", "Pin"),
        world("twitch", "Twitch", "twitch.tv twitch.com", "Clips", "支持已发布的剪辑和回放。"),
        world("dailymotion", "Dailymotion", "dailymotion.com dai.ly"),
        world("snapchat", "Snapchat", "snapchat.com", "Spotlight"),
        world("threads", "Threads", "threads.com threads.net", route = Route.PAGE),
        world("bluesky", "Bluesky", "bsky.app"),
        world("vk", "VK 视频", "vk.com vkvideo.ru vk.ru", "VK Video"),
        world("rutube", "RUTUBE", "rutube.ru"),
        world("niconico", "ニコニコ", "nicovideo.jp nico.ms", "Niconico N站"),
        world("naver", "NAVER TV", "tv.naver.com naver.com naver.me", "Naver"),
        world("biliintl", "BiliBili TV", "bilibili.tv biliintl.com", "哔哩哔哩国际版"),
        world("wetv", "WeTV", "wetv.vip iflix.com"),
        world("tumblr", "Tumblr", "tumblr.com"),
        world("telegram", "Telegram", "t.me telegram.me", "电报", "仅支持带公开网页播放器的帖子。"),
        world("likee", "Likee", "likee.video likee.com"),
        world("kwai", "Kwai", "kwai.com kw.ai kwai-video.com", "海外快手", route = Route.PAGE),
        world("flickr", "Flickr", "flickr.com flic.kr"),
        world("ted", "TED", "ted.com", "TED Talks"),
        world("loom", "Loom", "loom.com"),
        world("rumble", "Rumble", "rumble.com"),
        world("odysee", "Odysee", "odysee.com lbry.tv"),
        world("streamable", "Streamable", "streamable.com"),
        world("linkedin", "LinkedIn", "linkedin.com lnkd.in", "领英"),
        world("archive", "Internet Archive", "archive.org", "互联网档案馆"),
    )
    val sites = china + global
    val favorites = china.take(4) + global[0] + global.drop(1).take(5)
    val file = Platform("direct", "视频直链", emptyList(), route = Route.FILE)
    val web = Platform("web", "其他网页", emptyList(), route = Route.PAGE)
    val byKey = (sites + file + web).associateBy { it.key }
    private val directPattern = Regex("""(?i)\.(mp4|mov|webm|m4v|mkv|avi|ts|3gp|m3u8|mpd)$""")
    fun identify(host: String, path: String): Platform =
        sites.firstOrNull { it.handles(host) } ?: if (directPattern.containsMatchIn(path)) file else web
}

data class VideoLink(val url: String, val host: String, val platform: Platform)

object Links {
    // Use the URL alone. A share message may also contain personal text and referral codes.
    private val raw = Regex("""(?i)https?://[^\s\p{Z}\p{Cc}<>"'“”‘’【】《》「」『』，。！？、；：（）｜]+""")
    private val bare = Regex("""(?i)(?<![\w@./:])((?:[a-z0-9-]+\.)+[a-z]{2,15}/[^\s\p{Z}<>"'“”【】《》，。！？、；：（）]+)""")
    private val bv = Regex("""(?i)^BV[A-Za-z0-9]{10}$""")
    private val av = Regex("""(?i)^av\d{2,16}$""")
    private val unsafe = Regex("""(?i)^(?:localhost|.*\.(?:local|localhost|internal|lan|home|invalid|test|onion)|[0-9.x]+)$""")
    private fun clean(candidate: String): String {
        var u = candidate.replace("&amp;", "&", ignoreCase = true).trimEnd('.', ',', '!', ';', ':', '?', ']', '}', '>', '…', '。')
        while (u.endsWith(")") && u.count { it == '(' } < u.count { it == ')' }) u = u.dropLast(1)
        return u
    }
    private fun parse(candidate: String): VideoLink? = runCatching {
        val text = clean(candidate)
        if (text.length !in 9..8192 || '\\' in text) return null
        val uri = URI(text)
        if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.rawUserInfo != null) return null
        val host = IDN.toASCII(uri.host?.trimEnd('.') ?: return null).lowercase(Locale.ROOT)
        if (host.length > 253 || '.' !in host || host.matches(unsafe) || uri.port !in -1..65535 || uri.port == 0) return null
        val platform = Platforms.identify(host, uri.path.orEmpty())
        val normalized = uri.toASCIIString().let { uri.scheme.lowercase() + it.substring(uri.scheme.length) }
        VideoLink(normalized, host, platform)
    }.getOrNull()
    fun findAll(input: String): List<VideoLink> {
        val s = input.take(32768).replace(Regex("[\u200B-\u200F\uFEFF]"), "").trim()
            .replace("https\\://", "https://", ignoreCase = true)
            .replace("http\\://", "http://", ignoreCase = true)
        if (bv.matches(s) || av.matches(s)) return listOfNotNull(parse("https://www.bilibili.com/video/$s/"))
        val urls = raw.findAll(s).take(20).mapNotNull { parse(it.value) }.distinctBy { it.url }.toList()
        if (urls.isNotEmpty() || "://" in s) return urls
        return bare.findAll(s).take(8).mapNotNull { parse("https://${it.value}") }
            .filter { it.platform != Platforms.web || s.startsWith(it.host, true) }
            .distinctBy { it.url }.toList()
    }
    fun first(input: String) = findAll(input).firstOrNull()
}
