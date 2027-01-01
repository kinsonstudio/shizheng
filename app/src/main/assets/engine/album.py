"""Read the display assets of public Douyin notes, preserving order and caption."""
import html
import re
from pathlib import Path
from urllib.parse import urlsplit, unquote
from clean import flag, marked_url

MAX_PHOTOS = 100
MAX_BYTES = 48 * 1024 * 1024


def _marked(url):
    return (marked_url(url) or bool(re.search(
        r'(?:^|[-_/])(?:water|watermark|wm|watered|withlogo)(?:[:./_-]|$)',
        unquote(urlsplit(url).path).lower())))


def _public(url):
    from pages import belongs, http
    if not isinstance(url, str) or not http(url):
        return False
    p = urlsplit(url)
    return p.scheme == 'https' and belongs(p.hostname, 'douyinpic.com', 'douyin.com', 'douyincdn.com',
        'byteimg.com', 'bytedance.com', 'pstatp.com', 'snssdk.com', 'toutiaoimg.com',
        'douyinstatic.com', 'ibyteimg.com', 'zjcdn.com', 'volccdn.com', 'tos-cn-i-dy.img.dbankcdn.com')


def _urls(v):
    if isinstance(v, str):
        yield v
    elif isinstance(v, list):
        for entry in v:
            yield from _urls(entry)
    elif isinstance(v, dict) and not flag(v):
        for key in ('url_list', 'urlList', 'url', 'src'):
            yield from _urls(v.get(key))


def read_note(item, ref, ua):
    from pages import Stop, clean_title
    post = item.get('image_post_info') or item.get('imagePostInfo') or {}
    rows = item.get('images') or (post.get('images') if isinstance(post, dict) else None)
    if not rows:
        return None
    if not isinstance(rows, list) or len(rows) > MAX_PHOTOS:
        raise Stop('album_invalid')
    pictures = []
    for row in rows:
        if not isinstance(row, dict) or flag(row):
            raise Stop('watermark')
        stamped = set()
        for key in ('download_url_list', 'downloadUrlList', 'download_image', 'watermark_image'):
            stamped.update(_urls(row.get(key)))
        choices = []
        for key in ('display_image', 'displayImage', 'url_list', 'urlList', 'origin_image', 'image_url', 'src'):
            for candidate in _urls(row.get(key)):
                if _public(candidate) and candidate not in stamped and not _marked(candidate) and candidate not in choices:
                    choices.append(candidate)
        if not choices:
            raise Stop('watermark' if stamped or row.get('url_list') else 'album_invalid')
        pictures.append(choices[:8])
    text = re.sub(r'[\x00-\x08\x0b\x0c\x0e-\x1f\x7f\u202a-\u202e\u2066-\u2069]', '',
                  html.unescape(str(item.get('desc') or item.get('caption') or ''))).strip()[:12000]
    title = str(item.get('item_title') or item.get('title') or '')
    if title and title not in text:
        text = (title + '\n' + text).strip()[:12000]
    return {'pictures':pictures, 'caption':text, 'title':clean_title(title or text) or '抖音图文',
            'http_headers': {'Referer':ref,'User-Agent':ua,'Accept':'image/webp,image/jpeg,image/png,*/*;q=0.4'}}


def kind(prefix):
    if prefix.startswith(b'\xff\xd8\xff'):
        return 'jpg'
    if prefix.startswith(b'\x89PNG\r\n\x1a\n'):
        return 'png'
    if prefix.startswith(b'RIFF') and prefix[8:12] == b'WEBP':
        return 'webp'
    if prefix.startswith((b'GIF87a',b'GIF89a')):
        return 'gif'
    return ''


def download(ydl, note, emit, space, inspect=False):
    from pages import Stop
    from yt_dlp.networking import Request
    count = len(note['pictures'])
    emit('meta', title=note['title'], count=count, height=0, tracks=1, total=0)
    if inspect:
        emit('inspected')
        return
    media = []
    size = 0
    tmp = Path('picture.part')
    for index, choices in enumerate(note['pictures']):
        last = 'album_invalid'
        for source in choices:
            try:
                if not _public(source) or _marked(source):
                    raise Stop('watermark')
                with ydl.urlopen(Request(source, headers=note['http_headers'])) as res:
                    if not _public(res.url) or _marked(res.url):
                        raise Stop('watermark')
                    expected = int(res.headers.get('content-length') or 0)
                    if expected > MAX_BYTES:
                        raise Stop('album_invalid')
                    first = res.read(128)
                    ext = kind(first)
                    if not ext:
                        raise Stop('album_invalid')
                    space(size + expected * 2)
                    with tmp.open('wb') as output:
                        output.write(first)
                        while True:
                            part = res.read(131072)
                            if not part:
                                break
                            if output.tell() + len(part) > MAX_BYTES:
                                raise Stop('album_invalid')
                            output.write(part)
                    actual = tmp.stat().st_size
                    if actual < 128 or (expected and actual != expected):
                        raise Stop('album_invalid')
                    name = f'photo_{index+1:03d}.{ext}'
                    tmp.replace(name)
                    media.append(name)
                    size += actual
                break
            except Stop as e:
                if str(e) in ('storage','private_net','watermark'):
                    raise
                last = str(e)
            except OSError as e:
                if e.errno == 28:
                    raise Stop('storage')
                last = 'network'
            except Exception:
                last = 'album_invalid'
            finally:
                tmp.unlink(missing_ok=True)
        else:
            raise Stop(last)
        emit('progress', size=size, percent=int((index+1)*90/count), current=index+1, count=count, total=0, rate=0)
    emit('done', file=media[0], photos=media, caption=note['caption'], size=size,
         width=0,height=0,duration=0,audio=False)
