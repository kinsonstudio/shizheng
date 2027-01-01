package studio.kinson.framepick.data

import studio.kinson.framepick.tr
import studio.kinson.framepick.R
import java.net.IDN
import java.net.URI
import java.util.Locale

enum class Route(private val labelId: Int) {
    SITE(R.string.site), PAGE(R.string.page), FILE(R.string.direct);
    val label get() = tr(labelId)
}

data class Platform(
    val key: String,
    private val nameId: Int,
    val hosts: List<String>,
    val international: Boolean = false,
    val route: Route = Route.SITE,
    val alias: String = "",
    private val noteId: Int = 0,
) {
    val title get() = tr(nameId)
    val note get() = if (noteId == 0) "" else tr(noteId)
    val home: String get() = "https://${hosts.first()}/"
    fun handles(host: String) = hosts.any { host == it || host.endsWith(".$it") }
    fun matches(search: String) = search.isBlank() ||
        (listOf(key, title, alias, route.label) + hosts).any { it.contains(search.trim(), true) }
}

object Platforms {
    private fun cn(key: String, name: Int, domains: String, alias: String = "", note: Int = 0, route: Route = Route.SITE) =
        Platform(key, name, domains.split(' '), false, route, alias, note)
    private fun world(key: String, name: Int, domains: String, alias: String = "", note: Int = 0, route: Route = Route.SITE) =
        Platform(key, name, domains.split(' '), true, route, alias, note)
    val china = listOf(
        cn("bilibili", R.string.platform_bilibili, "bilibili.com b23.tv bilibili.cn bilivideo.com", "B站 B 站 BV", R.string.platform_bilibili_hint),
        cn("douyin", R.string.platform_douyin, "douyin.com iesdouyin.com amemv.com", "DY", R.string.platform_douyin_hint),
        cn("kuaishou", R.string.platform_kuaishou, "kuaishou.com gifshow.com kuaishou.cn kspkg.com", "KS 快手极速版", R.string.platform_kuaishou_hint, Route.PAGE),
        cn("weibo", R.string.platform_weibo, "weibo.com weibo.cn t.cn weibo.tv", "新浪微博 sina"),
        cn("ixigua", R.string.platform_ixigua, "ixigua.com xigua.com", "西瓜"),
        cn("toutiao", R.string.platform_toutiao, "toutiao.com toutiaoimg.com", "头条"),
        cn("acfun", R.string.platform_acfun, "acfun.cn acfun.tv", "A站 A 站"),
        cn("zhihu", R.string.platform_zhihu, "zhihu.com", "知视频", R.string.platform_zhihu_hint),
        cn("tencent", R.string.platform_tencent, "v.qq.com m.v.qq.com film.qq.com", "v.qq"),
        cn("youku", R.string.platform_youku, "youku.com", "优酷视频"),
        cn("iqiyi", R.string.platform_iqiyi, "iqiyi.com iq.com qiyi.com", "奇艺"),
        cn("mgtv", R.string.platform_mgtv, "mgtv.com hunantv.com", "芒果TV"),
        cn("wechat", R.string.platform_wechat, "channels.weixin.qq.com weixin.qq.com weixinbridge.com", "微信 公众号 WeChat", R.string.platform_wechat_hint, Route.PAGE),
        cn("haokan", R.string.platform_haokan, "haokan.baidu.com haokan.com", "百度好看", route = Route.PAGE),
        cn("sohu", R.string.platform_sohu, "tv.sohu.com v.sohu.com sohu.com", "搜狐"),
        cn("cctv", R.string.platform_cctv, "tv.cctv.com cctv.com cctv.cn cntv.cn cntv.com", "央视 CCTV"),
        cn("yangshipin", R.string.platform_yangshipin, "yangshipin.cn", "央视", route = Route.PAGE),
        cn("pear", R.string.platform_pear, "pearvideo.com", "Pear Video"),
        cn("douyu", R.string.platform_douyu, "v.douyu.com douyu.com", "斗鱼视频", R.string.platform_douyu_hint),
        cn("huya", R.string.platform_huya, "v.huya.com huya.com", "虎牙视频", R.string.platform_huya_hint),
        cn("meipai", R.string.platform_meipai, "meipai.com"),
        cn("56", R.string.platform_56, "56.com", "我乐网"),
        cn("sina", R.string.platform_sina, "video.sina.com.cn video.sina.cn", "Sina"),
        cn("kankan", R.string.platform_kankan, "kankanews.com"),
        cn("pipix", R.string.platform_pipix, "pipix.com pipixia.com", route = Route.PAGE),
        cn("weishi", R.string.platform_weishi, "weishi.qq.com weishi.com", "腾讯微视", route = Route.PAGE),
        cn("netease", R.string.platform_netease, "v.163.com 163.com 126.net", "网易新闻", route = Route.PAGE),
    )
    val global = listOf(
        world("youtube", R.string.platform_youtube, "youtube.com youtu.be youtube-nocookie.com", "油管 Shorts YT", R.string.platform_youtube_hint),
        world("tiktok", R.string.platform_tiktok, "tiktok.com tiktokv.com", "国际版抖音 抖音海外版", R.string.platform_tiktok_hint),
        world("instagram", R.string.platform_instagram, "instagram.com instagr.am", "IG Ins Reels", R.string.platform_instagram_hint),
        world("x", R.string.platform_x, "x.com twitter.com t.co", "Twitter 推特"),
        world("facebook", R.string.platform_facebook, "facebook.com fb.watch fb.com facebook.watch", "FB 脸书"),
        world("vimeo", R.string.platform_vimeo, "vimeo.com"),
        world("reddit", R.string.platform_reddit, "reddit.com redd.it redditmedia.com"),
        world("pinterest", R.string.platform_pinterest, "pinterest.com pin.it", "Pin"),
        world("twitch", R.string.platform_twitch, "twitch.tv twitch.com", "Clips", R.string.platform_twitch_hint),
        world("dailymotion", R.string.platform_dailymotion, "dailymotion.com dai.ly"),
        world("snapchat", R.string.platform_snapchat, "snapchat.com", "Spotlight"),
        world("threads", R.string.platform_threads, "threads.com threads.net", route = Route.PAGE),
        world("bluesky", R.string.platform_bluesky, "bsky.app"),
        world("vk", R.string.platform_vk, "vk.com vkvideo.ru vk.ru", "VK Video"),
        world("rutube", R.string.platform_rutube, "rutube.ru"),
        world("niconico", R.string.platform_niconico, "nicovideo.jp nico.ms", "Niconico N站"),
        world("naver", R.string.platform_naver, "tv.naver.com naver.com naver.me", "Naver"),
        world("biliintl", R.string.platform_biliintl, "bilibili.tv biliintl.com", "哔哩哔哩国际版"),
        world("wetv", R.string.platform_wetv, "wetv.vip iflix.com"),
        world("tumblr", R.string.platform_tumblr, "tumblr.com"),
        world("telegram", R.string.platform_telegram, "t.me telegram.me", "电报", R.string.platform_telegram_hint),
        world("likee", R.string.platform_likee, "likee.video likee.com"),
        world("kwai", R.string.platform_kwai, "kwai.com kw.ai kwai-video.com", "海外快手", route = Route.PAGE),
        world("flickr", R.string.platform_flickr, "flickr.com flic.kr"),
        world("ted", R.string.platform_ted, "ted.com", "TED Talks"),
        world("loom", R.string.platform_loom, "loom.com"),
        world("rumble", R.string.platform_rumble, "rumble.com"),
        world("odysee", R.string.platform_odysee, "odysee.com lbry.tv"),
        world("streamable", R.string.platform_streamable, "streamable.com"),
        world("linkedin", R.string.platform_linkedin, "linkedin.com lnkd.in", "领英"),
        world("archive", R.string.platform_archive, "archive.org", "互联网档案馆"),
    )
    val sites = china + global
    val favorites = china.take(4) + global[0] + global.drop(1).take(5)
    val file = Platform("direct", R.string.direct, emptyList(), route = Route.FILE)
    val web = Platform("web", R.string.web, emptyList(), route = Route.PAGE)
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
    // Keep the video ID only. Do not retain referral, playlist, timestamp or tracking fields.
    fun youtubeVideo(input: String): String? = runCatching {
        val uri = URI(input)
        if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.rawUserInfo != null ||
            uri.port !in setOf(-1, 443, 80)) return null
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return null
        val parts = uri.path.trim('/').split('/')
        val id = when (host) {
            "youtu.be", "www.youtu.be" -> parts.singleOrNull()
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
            "youtube-nocookie.com", "www.youtube-nocookie.com" -> when {
                parts == listOf("watch") -> uri.rawQuery?.split('&')?.firstOrNull { it.startsWith("v=") }
                    ?.substringAfter('=')
                parts.size == 2 && parts.first() in setOf("shorts", "embed", "v", "live") -> parts.last()
                else -> null
            }
            else -> null
        } ?: return null
        if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return null
        "https://www.youtube.com/watch?v=$id"
    }.getOrNull()

    private fun parse(candidate: String): VideoLink? = runCatching {
        val text = clean(candidate)
        if (text.length !in 9..8192 || '\\' in text) return null
        val uri = URI(text)
        if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.rawUserInfo != null) return null
        val host = IDN.toASCII(uri.host?.trimEnd('.') ?: return null).lowercase(Locale.ROOT)
        if (host.length > 253 || '.' !in host || host.matches(unsafe) || uri.port !in -1..65535 || uri.port == 0) return null
        val platform = Platforms.identify(host, uri.path.orEmpty())
        val normalized = uri.toASCIIString().let { uri.scheme.lowercase() + it.substring(uri.scheme.length) }
        val single = if (platform.key == "youtube") youtubeVideo(normalized) else null
        VideoLink(single ?: normalized, if (single != null) "www.youtube.com" else host, platform)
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
