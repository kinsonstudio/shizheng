"""Read ordinary share-page metadata. Never run page scripts or rewrite media parameters."""
import html
import json
import re
from html.parser import HTMLParser
from clean import flag, marked_url, plain_playback
from urllib.parse import urlsplit, urljoin, parse_qs, unquote

PHONE = ('Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 '
         '(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36')
DESKTOP = ('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 '
           '(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36')
MEDIA_TYPES = ('mp4', 'webm', 'mov', 'm4v', 'mkv', 'avi', '3gp', 'ts')
SPECIAL = ('bilibili', 'douyin', 'kuaishou', 'kwai', 'tiktok')
PAGE_ONLY = ('kuaishou', 'kwai', 'wechat', 'haokan', 'weishi', 'pipix', 'netease', 'yangshipin', 'threads')


class Stop(Exception):
    """A structured, non-retryable limitation intended for display as a local message."""


def belongs(host, *suffixes):
    return bool(host) and any(host == end or host.endswith('.' + end) for end in suffixes)


def http(link):
    try:
        p = urlsplit(link)
        return p.scheme in ('http', 'https') and p.hostname and not p.username and not p.password
    except (TypeError, ValueError):
        return False


def unjs(raw):
    """Only parse JSON, with the null-like undefined token permitted in object values."""
    raw = raw.lstrip()
    decoder = json.JSONDecoder()
    try:
        return decoder.raw_decode(raw)[0]
    except (ValueError, RecursionError):
        try:
            fixed = re.sub(r'"(?:\\.|[^"\\])*"|(?<=[,:\[])\s*(?:undefined|NaN)(?=\s*[,}\]])',
                           lambda m: m[0] if m[0].startswith('"') else 'null', raw)
            return decoder.raw_decode(fixed)[0]
        except (ValueError, RecursionError):
            return {}


def state(doc, name):
    marker = re.search(r'(?:window\s*\.\s*)?\b' + re.escape(name) + r'\s*=\s*', doc)
    if marker:
        v = unjs(doc[marker.end():])
        if isinstance(v, dict):
            return v
    return {}


def tag_json(doc, name):
    m = re.search(r'''<script[^>]*\bid=["']''' + re.escape(name) + r'''["'][^>]*>(.+?)</script>''',
                  doc, re.I | re.S)
    if m:
        raw = m[1].strip()
        if raw.startswith('%'):
            raw = unquote(raw)
        return unjs(raw)
    return {}


def get(x, *keys):
    for k in keys:
        if isinstance(x, dict):
            x = x.get(k)
        elif isinstance(x, list) and isinstance(k, int) and 0 <= k < len(x):
            x = x[k]
        else:
            return None
    return x


def objects(data, depth=0):
    if depth > 12:
        return
    if isinstance(data, dict):
        yield data
        for item in data.values():
            yield from objects(item, depth + 1)
    elif isinstance(data, list):
        for item in data[:90]:
            yield from objects(item, depth + 1)


def number(n):
    try:
        return max(0, min(int(n), 65535))
    except (TypeError, ValueError, OverflowError):
        return 0


class PageMedia(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.title = ''
        self.links = []
        self.video = self.in_title = self.ld = False
        self.schema = []

    def handle_starttag(self, tag, attrs):
        a = dict(attrs)
        if tag == 'title':
            self.in_title = True
        if tag == 'script' and a.get('type') == 'application/ld+json':
            self.ld = True
        if tag == 'meta':
            prop = a.get('property') or a.get('name') or a.get('itemprop')
            if prop in ('og:video', 'og:video:url', 'og:video:secure_url',
                        'twitter:player:stream', 'contentUrl'):
                self.links.append(a.get('content'))
            if prop in ('og:title', 'twitter:title') and a.get('content'):
                self.title = a['content']
        if tag == 'video':
            self.video = True
            if 'nodownload' in (a.get('controlslist') or '').lower():
                raise Stop('restricted')
        if self.video and tag in ('video', 'source') and a.get('src'):
            self.links.append(a['src'])

    def handle_endtag(self, tag):
        if tag == 'title':
            self.in_title = False
        if tag == 'script':
            self.ld = False
        if tag == 'video':
            self.video = False

    def handle_data(self, data):
        if self.in_title and not self.title:
            self.title = data.strip()
        if self.ld:
            for node in objects(unjs(data)):
                if node.get('@type') == 'VideoObject' and node.get('contentUrl'):
                    self.links.append(node.get('contentUrl'))
                    self.title = node.get('name') or self.title


def public_info(site, doc, page_url, ua=PHONE, allow_repair=False):
    """Turn public media fields into a format list. Never download a recommended post."""
    parsed = urlsplit(page_url)
    formats, title, seen = [], '', set()
    blocked = False
    repair_sources = {}
    repair_allowed = False

    def add(src, h=None, w=None, quality=0, strict=False):
        nonlocal blocked
        if isinstance(src, dict):
            if flag(src):
                blocked = True
                return
            src = src.get('url') or src.get('src')
        if not isinstance(src, str) or not src.strip():
            return
        link = urljoin(page_url, html.unescape(src).strip())
        if not http(link) or link in seen or len(link) > 16384:
            return
        if site == 'douyin':
            link = plain_playback(link)
        if marked_url(link):
            blocked = True
            return
        path = urlsplit(link).path.lower()
        ext = path.rpartition('.')[2]
        if strict and ext not in MEDIA_TYPES and 'video_mp4' not in link and 'video/mp4' not in link:
            return
        if ext in ('html', 'php', 'm3u8', 'mpd', 'jpg', 'webp', 'png', 'gif', 'aac', 'mp3', 'm4a'):
            return
        seen.add(link)
        entry = {'url': link, 'ext': ext if ext in MEDIA_TYPES else 'mp4',
                 'quality': quality, 'format_id': f'page-{len(seen)}'}
        if number(h):
            entry['height'] = number(h)
        if number(w):
            entry['width'] = number(w)
        formats.append(entry)

    if site == 'douyin':
        data = state(doc, '_ROUTER_DATA')
        ident = re.search(r'/(?:video|note|slides)/(\d+)', parsed.path)
        for loader in (data.get('loaderData') or {}).values():
            item = get(loader, 'videoInfoRes', 'item_list', 0) or get(loader, 'item_list', 0)
            if not isinstance(item, dict):
                continue
            if ident and item.get('aweme_id') and str(item['aweme_id']) != ident[1]:
                continue
            if (item.get('prevent_download') or item.get('private_status')
                    or get(item, 'video_control', 'allow_download') in (False, 0, '0', 'false')
                    or item.get('is_private') or item.get('is_live') or item.get('is_paid')):
                raise Stop('restricted')
            if item.get('filter_reason'):
                raise Stop('expired' if 'deleted' in str(item['filter_reason']) else 'restricted')
            from album import read_note
            note = read_note(item, 'https://www.iesdouyin.com/', ua)
            if note:
                return note
            v = item.get('video') or {}
            title = item.get('desc', '')
            if v.get('has_drm') or v.get('encrypted') or v.get('is_drm'):
                raise Stop('restricted')
            repair_allowed = bool(allow_repair and parsed.scheme == 'https' and
                belongs(parsed.hostname, 'douyin.com', 'iesdouyin.com', 'amemv.com') and
                ident and str(item.get('aweme_id')) == ident[1])
            def player(addr, quality=0, stamped=False):
                nonlocal blocked
                if not isinstance(addr, dict) or addr.get('has_drm') or addr.get('encrypted'):
                    return
                stamped = stamped or flag(item) or flag(v) or flag(addr)
                height = addr.get('height') or v.get('height')
                width = addr.get('width') or v.get('width')
                for src in addr.get('url_list') or []:
                    if not isinstance(src, str) or len(src) > 16384 or not http(src):
                        continue
                    u = urlsplit(src)
                    # Keep marked public streams isolated from ordinary format selection.
                    if (repair_allowed and (stamped or marked_url(src)) and u.scheme == 'https'
                            and belongs(u.hostname, 'snssdk.com', 'iesdouyin.com', 'douyinvod.com',
                                        'douyin.com', 'douyincdn.com', 'bytecdn.cn')
                            and not u.path.lower().endswith(('.m3u8', '.mpd'))):
                        repair_sources[src] = dict(url=src, ext='mp4', format_id='local-repair-' + str(len(repair_sources)),
                            height=number(height), width=number(width), quality=quality)
                    if not stamped:
                        add(src, height, width, quality)
                if stamped:
                    blocked = True
            for alt in v.get('bit_rate') or []:
                if isinstance(alt, dict) and not alt.get('has_drm') and not alt.get('encrypted'):
                    player(alt.get('play_addr'), 2, flag(alt))
            for key in ('play_addr_h264', 'play_addr', 'play_addr_bytevc1'):
                player(v.get(key))
            if not formats and not repair_sources and v.get('download_addr'):
                player(v['download_addr'], -1, True)
            if not formats and not repair_sources and (v.get('download_addr') or v.get('play_addr')):
                raise Stop('watermark')
            if formats or repair_sources:
                break

    if site in ('kuaishou', 'kwai'):
        roots = [state(doc, key) for key in ('INIT_STATE', '__APOLLO_STATE__', '__INITIAL_STATE__')]
        for root in roots:
            for node in objects(root):
                photo = node.get('photo') if isinstance(node.get('photo'), dict) else node
                if not photo.get('mainMvUrls') and not (photo.get('photoUrl') and photo.get('caption')):
                    continue
                if photo.get('isPrivate') or photo.get('disableDownload') or photo.get('allowDownload') is False:
                    raise Stop('restricted')
                if flag(photo):
                    raise Stop('watermark')
                title = photo.get('caption') or photo.get('userName')
                for adaptation in get(photo, 'manifest', 'adaptationSet') or []:
                    for row in adaptation.get('representation') or []:
                        if flag(row) or row.get('hidden') or row.get('mute'):
                            continue
                        add(row.get('url'), row.get('height'), row.get('width'), 1, strict=True)
                for src in (photo.get('mainMvUrls') or []) + [photo.get('photoUrl')]:
                    add(src, photo.get('height'), photo.get('width'))
                if formats:
                    break
            if formats:
                break

    if site == 'bilibili':
        video = get(state(doc, '__INITIAL_STATE__'), 'video') or {}
        meta = video.get('viewInfo') or {}
        rights = meta.get('rights') or {}
        if rights.get('pay') or rights.get('ugc_pay') or meta.get('is_upower_exclusive') or meta.get('is_upower_preview'):
            raise Stop('restricted')
        if flag(video):
            raise Stop('watermark')
        if rights.get('download') == 0:
            raise Stop('restricted')
        parts = video.get('playUrlInfo') or []
        title = meta.get('title') or ''
        page_index = parse_qs(parsed.query).get('p', ['1'])[0]
        if number(page_index) > 1 and number(video.get('p')) != number(page_index):
            return None
        if number(page_index) > 1:
            title += ' P' + str(number(page_index))
        if isinstance(parts, list) and len(parts) == 1:
            height = {6:240, 16:360, 32:480, 64:720, 74:720, 80:1080, 112:1080, 116:1080, 120:2160}.get(video.get('streamQuality'))
            if flag(parts[0]):
                raise Stop('watermark')
            add(get(parts, 0, 'url'), height)
            for backup in get(parts, 0, 'backup_url') or []:
                add(backup, height, quality=-1)

    if site == 'tiktok':
        data = tag_json(doc, '__UNIVERSAL_DATA_FOR_REHYDRATION__')
        item = get(data, '__DEFAULT_SCOPE__', 'webapp.video-detail', 'itemInfo', 'itemStruct') or {}
        if item.get('privateItem') or item.get('secret') or get(item, 'video', 'downloadEnabled') is False:
            raise Stop('restricted')
        if item.get('imagePost'):
            raise Stop('photo')
        video = item.get('video') or {}
        title = item.get('desc') or ''
        if flag(item) or flag(video):
            raise Stop('watermark')
        download = video.get('downloadAddr') or get(video, 'download', 'url')
        def play_variant(src, h, w, quality):
            nonlocal blocked
            original = (src.get('src') or src.get('url')) if isinstance(src, dict) else src
            if original and original == download:
                blocked = True
                return
            if isinstance(original, str) and urlsplit(original).path.endswith('/media-video-hvc1/'):
                return
            add(src, h, w, quality)
        for variant in video.get('bitrateInfo') or []:
            if not isinstance(variant, dict) or flag(variant) or 'bytevc2' in str(variant.get('CodecType')):
                continue
            addr = variant.get('PlayAddr') or {}
            if flag(addr):
                blocked = True
                continue
            for u in addr.get('UrlList') or []:
                play_variant(u, addr.get('Height'), addr.get('Width'), 1)
        values = video.get('playAddr')
        for src in values if isinstance(values, list) else [values]:
            play_variant(src, video.get('height'), video.get('width'), 2)
        if not formats and download:
            raise Stop('watermark')

    if not formats and not repair_sources and blocked:
        raise Stop('watermark')
    if not formats and not repair_sources:
        parser = PageMedia()
        parser.feed(doc)
        title = title or parser.title
        for src in parser.links:
            add(src, strict=True)
        if site in PAGE_ONLY:
            for data in (state(doc, '__INITIAL_STATE__'), state(doc, '__NEXT_DATA__'), tag_json(doc, '__NEXT_DATA__')):
                for node in objects(data):
                    if node.get('isPrivate') or node.get('hasDrm') or node.get('encrypted'):
                        continue
                    for k in ('videoUrl', 'playUrl', 'play_url', 'video_url', 'mp4Url', 'playbackUrl'):
                        add(node.get(k), node.get('height'), node.get('width'), strict=True)
                    if formats:
                        break
                if formats:
                    break
    if not formats and not repair_sources:
        if blocked:
            raise Stop('watermark')
        return None
    safe_ref = f'{parsed.scheme}://{parsed.netloc}/'
    referer = 'https://www.bilibili.com/' if site == 'bilibili' else safe_ref
    return {'id': 'public-video', 'title': clean_title(title) or '分享视频',
            **({'_repair_formats': list(repair_sources.values())} if repair_allowed else {}),
            'webpage_url': page_url, 'formats': formats, 'extractor': site, 'extractor_key': 'Generic',
            'http_headers': {'User-Agent': ua, 'Referer': referer}}


def clean_title(text):
    text = re.sub(r'[\x00-\x1f\x7f\u202a-\u202e\u2066-\u2069]', ' ', html.unescape(str(text or '')))
    return ' '.join(text.split())[:110]


def normalized_page(site, url):
    """Construct stable public permalinks from share links, preserving original tokens."""
    p = urlsplit(url)
    host = p.hostname or ''
    if site == 'douyin' and belongs(host, 'douyin.com', 'iesdouyin.com', 'amemv.com'):
        m = re.search(r'/(?:video|note|slides)/(\d+)', p.path)
        v = (m[1] if m else (parse_qs(p.query).get('modal_id') or [''])[0])
        if v.isdigit():
            kind = 'note' if re.search(r'/(?:note|slides)/', p.path) else 'video'
            return f'https://www.iesdouyin.com/share/{kind}/{v}/'
    if site == 'bilibili' and belongs(host, 'bilibili.com', 'bilibili.cn'):
        m = re.search(r'/video/((?:[Bb][Vv][a-zA-Z0-9]{10})|(?:av\d+))', p.path)
        if m:
            part = parse_qs(p.query).get('p', [''])[0]
            return 'https://m.bilibili.com/video/' + m[1] + '/' + (f'?p={part}' if part.isdigit() else '')
    if site == 'kuaishou' and belongs(host, 'kuaishou.com') and p.path.startswith('/short-video/'):
        return url
    return url
