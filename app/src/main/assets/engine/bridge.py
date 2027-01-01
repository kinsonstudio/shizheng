"""Single-use, public-web video worker. JSON in and newline-delimited JSON out.

URLs arrive over stdin, never in a shell command. All files are scoped to the
Android task directory. Android publishes the result only after validation.
"""
import ipaddress
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import time
from urllib.parse import unquote, urlsplit

HOME = Path(__file__).resolve().parent
sys.path[:0] = [str(HOME), str(HOME / 'ytdlp.whl'), str(HOME / 'ejs.whl')]
from clean import marked_url, plain_playback, rejected, tagged_file
from pages import (DESKTOP, PHONE, MEDIA_TYPES, SPECIAL, PAGE_ONLY, Stop, belongs,
                   clean_title, http, normalized_page, public_info)

FFMPEG = os.getenv('FP_FFMPEG') or shutil.which('ffmpeg')
FFPROBE = os.getenv('FP_FFPROBE') or shutil.which('ffprobe')
QJS = os.getenv('FP_QJS') or shutil.which('qjs')
MIB = 1024 * 1024
ALLOWED = ('http', 'https', 'm3u8', 'm3u8_native', 'http_dash_segments')
TLS_ERROR = ('certificate verify', 'ssl:', 'sslerror', 'sslcertverificationerror')
SAFE_TYPES = ('mp4', 'webm', 'mkv', 'mov', 'avi', 'm4v', 'ts', '3gp')
SHORT_HOSTS = ('v.douyin.com', 'b23.tv', 'v.kuaishou.com', 'vm.tiktok.com', 'vt.tiktok.com', 'v.kuaishou.cn')
LAST = 0
CURRENT = 0
FIRST_FILE = None
TRACKS = 1
ESTIMATED = 0
TOTAL_WRITTEN = 0
PROBE_ONLY = False
TRIED_DOWNLOAD = False


def emit(kind, **info):
    print(json.dumps(dict(kind=kind, **info), separators=(',', ':'), ensure_ascii=True), flush=True)


def local_ip(addr):
    ip = ipaddress.ip_address(addr.split('%', 1)[0])
    if getattr(ip, 'ipv4_mapped', None):
        ip = ip.ipv4_mapped
    if ip.version == 6 and ip in ipaddress.ip_network('64:ff9b::/96'):
        ip = ipaddress.ip_address(int(ip) & 0xFFFFFFFF)
    return not ip.is_global or ip.is_multicast or ip.is_unspecified or ip.is_loopback or ip.is_link_local


def guard_hosts():
    original = socket.getaddrinfo
    synthetic = set()
    fake_net = ipaddress.ip_network('198.18.0.0/15')

    def resolve(host, *args, **kwargs):
        answers = original(host, *args, **kwargs)
        public = [a for a in answers if not local_ip(a[4][0])]
        # A number of Android VPNs return synthetic DNS answers in RFC 2544's
        # benchmark range. Only accept a real DNS name over verified HTTPS.
        label = host.decode('ascii', 'ignore') if isinstance(host, bytes) else str(host)
        if not public and re.fullmatch(r'(?i)[a-z0-9.-]+\.[a-z]{2,63}\.?', label):
            for answer in answers:
                addr, port = answer[4][:2]
                if port == 443 and ipaddress.ip_address(addr) in fake_net:
                    synthetic.add((addr, port))
                    public.append(answer)
        if not public:
            raise OSError('private_network')
        return public

    def audit(event, args):
        if event == 'socket.connect' and isinstance(args[1], tuple):
            try:
                unsafe = local_ip(args[1][0])
            except ValueError:  # do not allow a second unvalidated hostname lookup
                unsafe = True
            if unsafe and args[1][:2] not in synthetic:
                raise OSError('private_network')
        if event == 'subprocess.Popen':
            exe, command = args[:2]
            if exe not in (FFMPEG, FFPROBE, QJS):
                raise OSError('unexpected_process')
            if exe in (FFMPEG, FFPROBE):
                if any(re.match(r'(?i)^(?:https?|ftp|rtmp|tcp|udp|srt|concat|crypto|data):', str(s)) for s in command):
                    raise OSError('nonlocal_media')
    socket.getaddrinfo = resolve
    sys.addaudithook(audit)


def classify(msg):
    msg = re.sub(r'https?://\S+', ' ', str(msg).lower())
    msg = re.sub(r'\[youtube(?:[:+]\w+)?\]\s*[\w-]{11}:', ' ', msg)
    # A generic help suffix is not evidence of a login requirement.
    msg = re.split(r'\buse --cookies(?:-from-browser)?\b', msg, 1)[0]
    if 'private_network' in msg or 'nonlocal_media' in msg:
        return 'private_net'
    if any(key in msg for key in TLS_ERROR):
        return 'tls'
    if any(key in msg for key in ('no space left', 'disk quota', 'not enough free space')):
        return 'storage'
    if any(key in msg for key in ('drm', 'protected content', 'encrypted', 'premium', 'paid content', 'members-only')):
        return 'restricted'
    if any(key in msg for key in ('geo-restricted', 'geo restricted', 'your region', 'your country', 'not available in your location')):
        return 'geo'
    if any(key in msg for key in ('private video', 'private account', 'private post', 'age-restricted', 'sign in', 'login', 'cookies required',
                                  'log in', 'not a bot', 'verification', 'captcha', 'unauthorized', 'http error 412', 'http error 401', '验证', '登录')):
        return 'verify'
    if any(key in msg for key in ('too many requests', 'http error 429', 'rate-limit')):
        return 'rate'
    if any(key in msg for key in ('permission denied', 'http error 403', 'forbidden', 'denied')):
        return 'denied'
    if any(key in msg for key in ('timed out', 'getaddrinfo', 'network is unreachable', 'connection refused',
                                  'name or service', 'resolve host', 'no address associated', 'connection reset',
                                  'could not resolve', 'remote end closed', 'failed to establish a new connection', 'temporary failure')):
        return 'network'
    if any(key in msg for key in ('http error 404', '404 not found', '410 gone', 'removed', 'not found', 'no longer available', 'deleted')):
        return 'expired'
    if 'live event' in msg or 'is live' in msg or 'livestream' in msg:
        return 'live'
    if 'playlist' in msg:
        return 'playlist'
    if any(key in msg for key in ('ffmpeg', 'ffprobe', 'postprocessing', 'conversion failed')):
        return 'merge'
    if 'unavailable' in msg or 'format' in msg or 'no video' in msg or 'unable to extract' in msg:
        return 'no_video'
    return 'unsupported'


def youtube_failure(message, warning=''):
    """Return only a fixed reason code. Never publish the raw downloader output."""
    msg = re.sub(r'https?://\S+', ' ', str(message).casefold())
    msg = re.sub(r'\[youtube(?:[:+]\w+)?\]\s*[\w-]{11}:', ' ', msg)
    msg = re.split(r'\buse --cookies(?:-from-browser)?\b', msg, 1)[0]
    if any(i in msg for i in ('too many requests', 'http error 429', 'rate limit', 'rate-limit')):
        return 'rate'
    if any(i in msg for i in ('not a bot', 'confirm you’re human', 'confirm you are human', 'captcha',
                              'unusual traffic', '不是机器人', '並非機器人')):
        return 'yt_bot'
    if any(i in msg for i in ('private video', 'video is private', '私享视频', '私人影片')):
        return 'yt_private'
    if any(i in msg for i in ('age-restricted', 'confirm your age', 'age verification', 'verify your age')):
        return 'yt_age'
    code = classify(msg)
    if code == 'verify' or 'login_required' in msg:
        return 'yt_login'
    if code not in ('no_video', 'unsupported'):
        return code
    if any(i in msg for i in ('video unavailable', 'video is unavailable', 'account has been terminated')):
        return 'yt_unavailable'
    detail = msg + ' ' + str(warning).lower()
    if any(i in detail for i in ('javascript runtime', 'challenge solving failed', 'nsig extraction',
                                  'signature extraction failed', 'failed to load challenge solver')):
        return 'yt_runtime'
    if any(i in detail for i in ('requested format', 'only images', 'no video formats', 'no formats',
                                  'missing a url', 'missing formats', 'po token')):
        return 'yt_format'
    return code


def check_hls(text):
    if not text.lstrip('\ufeff \n\r\t').startswith('#EXTM3U'):
        raise Stop('no_video')
    if re.search(r'(?im)^#EXT-X-(?:SESSION-)?KEY:(?![^\r\n]*METHOD=NONE(?:,|\s|$))', text):
        raise Stop('restricted')
    if '#EXT-X-ENDLIST' not in text:
        raise Stop('live')
    if '#EXTINF' not in text:
        raise Stop('no_video')


def have_space(required=0):
    available = shutil.disk_usage('.').free
    if available < 48 * MIB + required:
        raise Stop('storage')


def progress(report):
    global LAST, CURRENT, TOTAL_WRITTEN, FIRST_FILE
    now = time.monotonic()
    if report['status'] == 'downloading' and now - LAST < .28:
        return
    LAST = now
    have_space()
    downloaded = int(report.get('downloaded_bytes') or 0)
    total = int(report.get('total_bytes') or report.get('total_bytes_estimate') or 0)
    file = report.get('filename')
    if FIRST_FILE is None:
        FIRST_FILE = file
    active = 1 if TRACKS > 1 and file != FIRST_FILE else 0
    if not active:
        TOTAL_WRITTEN = max(TOTAL_WRITTEN, downloaded)
    current_bytes = TOTAL_WRITTEN + downloaded if active else downloaded
    frac = min(1, downloaded / max(total, 1)) if total else 0
    if report['status'] == 'finished':
        frac = 1
    if not total and report.get('fragment_count'):
        frac = (report.get('fragment_index') or 0) / report['fragment_count']
    rate = int(report.get('speed') or 0)
    if frac:
        if TRACKS == 1:
            CURRENT = max(CURRENT, int(95 * frac))
        else:
            CURRENT = max(CURRENT, int((85 + 10 * frac) if active else (85 * frac)))
    emit('progress', percent=min(95, CURRENT), size=current_bytes,
         total=ESTIMATED if TRACKS > 1 else total, rate=rate)


class Log:
    def __init__(self):
        self.last_error = self.last_warning = ''
    def debug(self, msg): pass
    def info(self, msg): pass
    def warning(self, msg):
        self.last_warning = str(msg)[-1500:]
        specific = youtube_failure(msg)
        if specific in ('yt_runtime', 'yt_format', 'network', 'rate', 'denied'):
            self.diagnostic = specific
    diagnostic = ''
    def error(self, msg): self.last_error = str(msg)[-1500:]


def media_options(quality, logger):
    # Prefer an MP4/H.264 combination at a similar resolution, permit lower quality.
    cap = quality if quality in (480, 720, 1080, 2160) else 0
    limit = f'[height<=?{cap}]' if cap else ''
    combo = f'bv*{limit}+ba/b{limit}/bv{limit}'
    if limit:
        combo += '/wv*+wa/w'
    return {
        'quiet': True, 'logger': logger, 'no_warnings': False, 'noprogress': True,
        'ignoreerrors': False, 'socket_timeout': 16, 'retries': 2, 'fragment_retries': 2,
        'extractor_retries': 1, 'concurrent_fragment_downloads': 3, 'cachedir': False,
        'skip_unavailable_fragments': False, 'continuedl': False, 'hls_prefer_native': True,
        'external_downloader': 'native', 'proxy': '', 'noplaylist': True,
        'playlist_items': '1', 'format': combo, 'format_sort': ['res', 'vcodec:h264', 'acodec:aac', 'ext:mp4:m4a'],
        'outtmpl': {'default': str(Path.cwd() / 'clip.%(ext)s')}, 'overwrites': True,
        'ffmpeg_location': FFMPEG, 'js_runtimes': {'quickjs': {'path': QJS}} if QJS else {},
        'remote_components': set(), 'allow_unplayable_formats': False, 'enable_file_urls': False,
        'postprocessor_args': {'ffmpeg_i': ['-protocol_whitelist', 'file,pipe']},
        'merge_output_format': 'mp4/mkv', 'progress_hooks': [progress],
        'postprocessor_hooks': [lambda d: emit('merge') if d['status'] == 'started' else None],
        'geo_bypass': False, 'no_color': True, 'updatetime': False,
    }


def public_candidate(ydl, url, site, allow_repair=False):
    from yt_dlp.networking import Request
    page = normalized_page(site, url)
    ua = DESKTOP if site == 'tiktok' else PHONE
    def read(link, agent):
        with ydl.urlopen(Request(link, headers={'User-Agent': agent, 'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.8'})) as r:
            final = r.url
            mime = r.headers.get('content-type', '').lower()
            if mime.startswith('video/'):
                return final, ''
            body = r.read(5 * MIB).decode('utf-8', 'replace')
            return final, body
    final, text = read(page, ua)
    normalized = normalized_page(site, final)
    resolved = urlsplit(final)
    same_post = (site == 'douyin' and resolved._replace(query='',fragment='').geturl() == normalized
                 and '_ROUTER_DATA' in text)
    if not same_post and normalized != page and normalized != final and not belongs(urlsplit(normalized).hostname, *SHORT_HOSTS):
        final, text = read(normalized, ua)
    if any(part in urlsplit(final).path.lower() for part in ('/login', '/verify/', '/passport/', '/captcha')):
        raise Stop('verify')
    result = public_info(site, text, final, ua, allow_repair)
    if same_post and not result:
        final, text = read(normalized, ua)
        result = public_info(site, text, final, ua, allow_repair)
    if not result and site in ('kuaishou', 'kwai', 'douyin') and any(
            tok in text for tok in ('请登录后', '请完成验证', '访问频繁', 'jsvmprt', '安全验证', '滑动验证')):
        raise Stop('verify')
    if not result and site == 'bilibili':
        # Use the canonical single-video URL if the mobile page only has DASH.
        final = final.replace('://m.bilibili.com/', '://www.bilibili.com/')
    return result, final


def make_downloader(site=''):
    from yt_dlp import YoutubeDL
    from yt_dlp.networking import Request
    from yt_dlp.downloader.hls import HlsFD

    class PublicDL(YoutubeDL):
        stage_urls = frozenset()
        check_redirects = frozenset()
        needs_repair = False

        def urlopen(self, req):
            url = req if isinstance(req, str) else getattr(req, 'url', '')
            if not http(url):
                raise Stop('private_net')
            response = super().urlopen(req)
            if marked_url(response.url) and (response.headers.get('content-type') or '').lower().split(';')[0] in (
                    'video/mp4', 'video/webm', 'application/octet-stream', 'application/x-mpegurl', 'video/mp2t'):
                if site == 'douyin' and url in (self.stage_urls | self.check_redirects):
                    self.needs_repair = True
                else:
                    response.close()
                    raise Stop('watermark')
            return response

        tested_streams = 0
        skipped_streams = 0
        stream_error = ''

        def _check_formats(self, formats, warning=True):
            # Only test public, direct HTTPS streams, never live/paid/encrypted media.
            if site != 'youtube' or PROBE_ONLY:
                yield from super()._check_formats(formats, warning)
                return
            for fmt in formats:
                if fmt.get('__working') is not None:
                    if fmt.get('__working'):
                        yield fmt
                    continue
                if self.tested_streams >= 5:
                    raise Stop(self.stream_error or 'yt_format')
                self.tested_streams += 1
                log = self.params['logger']
                log.last_error = ''
                working = next(super()._check_formats([fmt], warning), None)
                if working is not None:
                    yield working
                    continue
                cause = youtube_failure(log.last_error)
                if cause in ('yt_login', 'yt_age', 'yt_private', 'yt_bot', 'rate', 'restricted',
                             'tls', 'private_net', 'storage', 'geo', 'network'):
                    raise Stop(cause)
                self.stream_error = 'denied' if cause == 'denied' else 'yt_format'
                self.skipped_streams += 1
                emit('stream_skipped', count=self.skipped_streams)

        def process_video_result(self, info_dict, download=True):
            # Filter before quality selection, including the generic fallback and split A/V.
            origin = str(info_dict.get('extractor_key') or info_dict.get('extractor') or '').lower()
            service = 'tiktok' if 'tiktok' in origin else 'douyin' if 'douyin' in origin else site
            if site == 'youtube' and (info_dict.get('is_live') or info_dict.get('live_status') in
                                      ('is_live', 'is_upcoming', 'post_live')):
                raise Stop('live')
            formats = info_dict.get('formats')
            if formats:
                good, bad = [], []
                for item in formats:
                    variant = item.copy()
                    if site == 'douyin' and variant.get('url') in self.stage_urls:
                        good.append(variant)
                        continue
                    if service == 'douyin' and variant.get('url'):
                        variant['url'] = plain_playback(variant['url'])
                    if rejected(variant, service):
                        bad.append(variant)
                    else:
                        good.append(variant)
                if bad and not any(f.get('vcodec') != 'none' and f.get('ext') not in ('mhtml', 'jpg', 'png') for f in good):
                    raise Stop('watermark')
                if len(good) > 1 and service in ('douyin', 'tiktok', 'kuaishou', 'kwai') and not PROBE_ONLY:
                    # Check only the selected video. On refusal, try another public, clean candidate.
                    for item in good:
                        if item.get('vcodec') != 'none':
                            item['__needs_testing'] = True
                if site == 'youtube' and not PROBE_ONLY:
                    usable = [f for f in good if not (f.get('has_drm') or f.get('hls_aes'))]
                    if good and not usable:
                        raise Stop('restricted')
                    good = usable
                    for item in good:
                        if (item.get('protocol') == 'https' and str(item.get('url')).startswith('https://')
                                and item.get('ext') in ('mp4', 'webm', 'm4a') and not item.get('fragments')):
                            item['__needs_testing'] = True
                info_dict['formats'] = good
            elif rejected(info_dict, service):
                raise Stop('watermark')
            return super().process_video_result(info_dict, download)


        def process_ie_result(self, ie_result, download=True, extra_info=None):
            if ie_result.get('_type') in ('playlist', 'multi_video', 'compat_list'):
                raise Stop('playlist')
            return super().process_ie_result(ie_result, download, extra_info)

        def process_info(self, info_dict):
            global TRACKS, ESTIMATED, TRIED_DOWNLOAD
            if info_dict.get('is_live') or info_dict.get('live_status') in ('is_live', 'is_upcoming', 'post_live'):
                raise Stop('live')
            tracks = info_dict.get('requested_formats') or [info_dict]
            if all(item.get('vcodec') == 'none' for item in tracks):
                raise Stop('no_video')
            for f in tracks:
                if rejected(f, site) and not (site == 'douyin' and f.get('url') in self.stage_urls):
                    raise Stop('watermark')
                if f.get('has_drm') or f.get('hls_aes'):
                    raise Stop('restricted')
                if not http(f.get('url')) or f.get('protocol') not in ALLOWED:
                    raise Stop('unsupported')
                if f.get('protocol') in ('m3u8', 'm3u8_native'):
                    if not f.get('hls_media_playlist_data'):
                        with self.urlopen(Request(f['url'], headers=f.get('http_headers') or {})) as r:
                            data = r.read(12 * MIB).decode('utf-8', 'replace')
                            f['url'] = r.url
                    else:
                        data = f['hls_media_playlist_data']
                    check_hls(data)
                    if not HlsFD.can_download(data, f):
                        raise Stop('unsupported')
                    f['hls_media_playlist_data'] = data
            TRACKS = len(tracks)
            ESTIMATED = sum(int(f.get('filesize') or f.get('filesize_approx') or 0) for f in tracks)
            title = clean_title(info_dict.get('title'))
            if title.startswith(('http://', 'https://')):
                title = urlsplit(title).hostname or '视频'
            emit('meta', title=title, height=info_dict.get('height') or 0, total=ESTIMATED, tracks=TRACKS)
            if PROBE_ONLY:
                return
            have_space(ESTIMATED * 2)
            TRIED_DOWNLOAD = True
            return super().process_info(info_dict)
    return PublicDL


def process_public_video(ydl, public):
    """Try clean sources first. Staging is only enabled by the Android repair pipeline."""
    backups = public.pop('_repair_formats', None)
    if backups is None:
        return ydl.process_ie_result(public, download=True)
    formats = public['formats']
    if formats:
        ydl.check_redirects = frozenset(f['url'] for f in formats)
        try:
            return ydl.process_ie_result(dict(public, formats=[f.copy() for f in formats]), download=True)
        except Exception as exc:
            code = str(exc) if isinstance(exc, Stop) else classify(exc)
            if not backups or code not in ('expired', 'no_video', 'unsupported', 'watermark'):
                raise
            if any(Path.cwd().glob('clip.*')):
                raise
    if not backups:
        raise Stop('no_video')
    ydl.stage_urls = frozenset(f['url'] for f in backups)
    ydl.needs_repair = True
    return ydl.process_ie_result(dict(public, formats=backups), download=True)


def finish(allow_repair=False, needs_repair=False):
    files = [f for f in Path.cwd().glob('clip.*') if f.suffix[1:].lower() in SAFE_TYPES
             and f.is_file() and not f.is_symlink() and len(f.suffixes) == 1]
    if len(files) != 1 or files[0].stat().st_size < 256:
        raise Stop('no_video')
    file = files[0]
    emit('validate')
    with file.open('rb') as stream:
        prefix = stream.read(512).lstrip()
    if prefix.startswith((b'<', b'{', b'[', b'#EXT', b'ID3', b'GIF8', b'\xff\xd8\xff', b'\x89PNG')):
        raise Stop('no_video')
    proc = subprocess.run([FFPROBE, '-v', 'error', '-protocol_whitelist', 'file,pipe',
                           '-show_entries', 'stream=codec_type,width,height:stream_disposition=attached_pic:format=duration:format_tags:stream_tags',
                           '-of', 'json', str(file)], capture_output=True, timeout=35)
    meta = json.loads(proc.stdout or b'{}')
    if tagged_file(meta):
        needs_repair = True
    if needs_repair and not allow_repair:
        raise Stop('watermark')
    streams = meta.get('streams') or []
    video = next((s for s in streams if s.get('codec_type') == 'video' and s.get('width')
                  and s.get('height') and not get_attached(s)), None)
    if proc.returncode != 0 or not video:
        raise Stop('no_video')
    duration = float(meta.get('format', {}).get('duration') or 0)
    emit('staged' if needs_repair else 'done', file=file.name, width=video['width'], height=video['height'],
         size=file.stat().st_size, duration=int(duration * 1000), audio=any(s.get('codec_type') == 'audio' for s in streams))


def get_attached(s):
    return s.get('disposition', {}).get('attached_pic', 0) == 1


def public_youtube_formats(url, info):
    """Convert only public, direct NewPipe media. Never accept headers or downloader options."""
    found = re.fullmatch(r'https://www\.youtube\.com/watch\?v=([A-Za-z0-9_-]{11})', url)
    if not found or not isinstance(info, dict) or info.get('id') != found[1]:
        raise Stop('yt_format')
    candidates = info.get('formats')
    if not isinstance(candidates, list) or not 1 <= len(candidates) <= 96:
        raise Stop('yt_format')
    formats = []
    seen = set()
    for f in candidates:
        if not isinstance(f, dict) or any(f.get(k) for k in ('has_drm', 'hls_aes', 'drm', 'is_live')):
            raise Stop('restricted')
        link = f.get('url')
        if not isinstance(link, str) or not re.fullmatch(
                r'https://[a-zA-Z0-9.-]+\.googlevideo\.com/videoplayback\?[^#\\\s\x00-\x1f\x7f]{1,8100}', link):
            raise Stop('private_net')
        if link in seen:
            continue
        seen.add(link)
        kind, ext = f.get('kind'), f.get('ext')
        item = dict(format_id=f'np-{len(formats)}', url=link, protocol='https', ext=ext)
        codec = str(f.get('codec') or '').split(',')[0].strip()
        if not re.fullmatch('[a-zA-Z0-9._-]{1,64}', codec):
            codec = ''
        if kind == 'audio' and ext in ('m4a', 'webm'):
            item.update(vcodec='none', acodec=codec or ('opus' if ext == 'webm' else 'mp4a.40.2'))
            if type(f.get('bitrate')) is int and 0 < f['bitrate'] < 10_000_000:
                item['abr'] = f['bitrate']/1000
        elif kind in ('video', 'muxed') and ext in ('mp4', 'webm'):
            if type(f.get('height')) is not int or not 1 <= f['height'] <= 16384:
                continue
            audio = 'none' if kind == 'video' else ('opus' if ext == 'webm' else 'mp4a.40.2')
            item.update(height=f['height'], acodec=audio, vcodec=codec or ('vp9' if ext == 'webm' else 'avc1'))
            if type(f.get('width')) is int and 0 < f['width'] <= 16384:
                item['width'] = f['width']
        else:
            continue
        formats.append(item)
    if not any(f['vcodec'] == 'none' for f in formats):
        formats = [f for f in formats if f['acodec'] != 'none']
    if not any(f['vcodec'] != 'none' for f in formats):
        raise Stop('yt_format')
    title = clean_title(str(info.get('title') or 'YouTube')[:240])
    return dict(id=found[1], title=title, extractor='youtube', extractor_key='Youtube', formats=formats)



def run(job):
    global PROBE_ONLY
    PROBE_ONLY = bool(job.get('inspect'))
    if job.get('regions') and not PROBE_ONLY:
        from repair import process
        process(job, FFPROBE, FFMPEG, emit, have_space)
        finish()
        return
    site, url = job['site'], job['url']
    allow_repair = site == 'douyin' and job.get('localRepair') is True
    if not http(url):
        raise Stop('private_net')
    if url.startswith('http://') and belongs(urlsplit(url).hostname, *SHORT_HOSTS):
        url = 'https://' + url[7:]
    if belongs(urlsplit(url).hostname, 'xiaohongshu.com', 'xhslink.com', 'rednote.com'):
        raise Stop('excluded')
    if site == 'youtube' and urlsplit(url).path.startswith(('/playlist', '/channel/', '/feed/')):
        raise Stop('playlist')
    if site == 'bilibili' and belongs(urlsplit(url).hostname, 'live.bilibili.com'):
        raise Stop('live')
    emit('resolving')
    logger = Log()
    PublicDL = make_downloader(site)
    quality = int(job.get('quality') or 0)
    opts = media_options(quality, logger)
    if site == 'youtube':
        # Limit retry cost on a mobile connection. yt-dlp handles transient transport errors.
        opts.update(socket_timeout=12, retries=1, concurrent_fragment_downloads=2)
    if 'publicFormats' in job:
        # Never silently publish a video-only fallback if the audio request failed.
        opts['format'] = '/'.join(part for part in opts['format'].split('/') if not part.startswith('bv[') and part != 'bv')
    with PublicDL(opts) as ydl:
        public = None
        resolved = url
        direct = urlsplit(url).path.lower().rpartition('.')[2] in MEDIA_TYPES
        if 'publicFormats' in job:
            if site != 'youtube':
                raise Stop('unsupported')
            public = public_youtube_formats(url, job['publicFormats'])
        elif direct:
            if marked_url(url):
                raise Stop('watermark')
            name = unquote(urlsplit(url).path.rsplit('/', 1)[-1]).rsplit('.', 1)[0]
            public = {'id': 'direct', 'title': clean_title(name) or '视频', 'url': url,
                      'ext': urlsplit(url).path.lower().rpartition('.')[2],
                      'extractor': 'direct', 'extractor_key': 'Generic'}
        elif site in SPECIAL or site in PAGE_ONLY:
            try:
                public, resolved = public_candidate(ydl, url, site, allow_repair)
            except Stop:
                raise
            except Exception as ex:
                if classify(ex) in ('private_net', 'tls', 'rate', 'restricted', 'verify'):
                    raise Stop(classify(ex))
                if site in ('kuaishou', 'kwai') and classify(ex) != 'unsupported':
                    raise Stop(classify(ex))
        if public and public.get('pictures'):
            from album import download
            download(ydl, public, emit, have_space, PROBE_ONLY)
            return
        if public:
            if quality and site == 'bilibili' and not direct and (public['formats'][0].get('height') or 0) > quality:
                # A mobile page may offer only a single rendition. Try the regular quality ladder.
                try:
                    ydl.extract_info(resolved.replace('://m.bilibili.com/', '://www.bilibili.com/'), download=True)
                    public = None
                except Stop:
                    raise
                except Exception as ex:
                    if TRIED_DOWNLOAD or classify(ex) in ('restricted', 'private_net'):
                        raise
            if public:
                process_public_video(ydl, public)
        else:
            try:
                ydl.extract_info(resolved, download=True)
            except Stop:
                raise
            except Exception as exc:
                if site == 'youtube':
                    code = youtube_failure(str(exc), logger.last_warning)
                    if code in ('no_video', 'unsupported', 'yt_format'):
                        code = ydl.stream_error or logger.diagnostic or code
                    raise Stop(code) from exc
                code = classify(str(exc) + ' ' + logger.last_error)
                if code in ('no_video', 'unsupported'):
                    specific = classify(logger.last_warning)
                    if specific not in ('no_video', 'unsupported'):
                        code = specific
                raise Stop(code) from exc
    if PROBE_ONLY:
        emit('inspected')
    else:
        finish(allow_repair and bool(ydl.stage_urls or ydl.check_redirects), ydl.needs_repair)


if __name__ == '__main__':
    try:
        guard_hosts()
        run(json.loads(sys.stdin.readline(2 * MIB)))
    except Stop as ex:
        emit('error', reason=str(ex))
        sys.exit(2)
    except Exception as ex:
        emit('error', reason=classify(ex), category=type(ex).__name__)
        sys.exit(3)
