"""Policy for the watermark-free download path. Does not change signed CDN URLs."""
from urllib.parse import urlsplit, urlunsplit, parse_qs, unquote, parse_qsl, urlencode
import re
import json

_POSITIVE = {'watermark', 'watermarked', 'iswatermarked', 'haswatermark', 'iswatermark',
             'withwatermark', 'addwatermark', 'needwatermark', 'showwatermark',
             'videowatermark', 'usewatermark', 'displaywatermark', 'watermarkenabled',
             'haslogo', 'showlogo', 'withlogo', 'needlogo', 'wm', 'iswm', 'withwm', 'addwm'}
_NEGATIVE = {'', '0', 'none', 'false', 'no', 'off', 'absent', 'disabled', 'null', 'no_watermark'}
_MARKED = re.compile(r'(?i)(?:^|[\s,._/(\-])(?:water[-_ ]?mark(?:ed)?|playwm|withwm|wmvideo|wm)(?:$|[\s,._/)\-])|有水印|带水印|水印版')
_CLEAN = re.compile(r'(?i)(?:(?:without|no|non|un)[\s._-]*(?:water[\s._-]*mark(?:ed)?|wm)|watermark[\s._-]*free|无水印版?)')
_TRUSTED_PLAY_HOSTS = {'aweme.snssdk.com', 'aweme-hl.snssdk.com',
                       'www.iesdouyin.com'}


def compact(s):
    return re.sub('[^a-z0-9]', '', str(s).casefold())


def flag(data):
    """Only inspect dedicated fields, never ordinary titles or descriptions."""
    if not isinstance(data, dict):
        return False
    for k, v in data.items():
        if compact(k) not in _POSITIVE:
            continue
        if isinstance(v, (dict, list)):
            if v and (not isinstance(v, dict) or v.get('enabled', True) not in (False, 0, '0')):
                return True
        elif str(v).strip().casefold() not in _NEGATIVE:
            return True
    return False


def marked_label(text):
    return bool(_MARKED.search(_CLEAN.sub('', str(text or ''))))


def marked_url(url):
    if not isinstance(url, str) or not url:
        return False
    try:
        u = urlsplit(url)
        if marked_label(unquote(u.path)):
            return True
        values = parse_qs(u.query, max_num_fields=256)
        for k, seq in values.items():
            for part in seq:
                if flag({k: part}):
                    return True
                if k.lower() in ('format', 'type', 'variant', 'version', 'source_type', 'quality', 'logo_type') and marked_label(part):
                    return True
        return False
    except ValueError:
        return True


def plain_playback(url):
    """Use only the public player variant on an official, unsigned Douyin share URL."""
    if not isinstance(url, str):
        return None
    p = urlsplit(url)
    if (p.scheme == 'https' and p.netloc.lower() in _TRUSTED_PLAY_HOSTS
            and p.path.rstrip('/') == '/aweme/v1/playwm'):
        # Current mobile shares specify an overlay style, e.g. aweme_diversion_search.
        # Build the public player request only from unambiguous player parameters.
        if p.fragment or p.query.count('&') >= 5:
            return url
        pairs = parse_qsl(p.query, keep_blank_values=True)
        params = dict(pairs)
        if len(params) != len(pairs) or not set(params) <= {'video_id', 'ratio', 'line', 'media_type', 'logo_name'}:
            return url
        if not re.fullmatch(r'[A-Za-z0-9_-]{6,128}', params.get('video_id', '')):
            return url
        if not all(re.fullmatch(r'[A-Za-z0-9_.-]{0,64}', value) for key, value in pairs if key != 'video_id'):
            return url
        query = urlencode([(key, value) for key, value in pairs if key != 'logo_name'])
        return urlunsplit(p._replace(path='/aweme/v1/play/', query=query))
    return url


def rejected(fmt, site=''):
    if not isinstance(fmt, dict):
        return True
    if fmt.get('vcodec') == 'none':
        return False
    if flag(fmt):
        return True
    if any(marked_url(fmt.get(k)) for k in ('url', 'manifest_url', 'fragment_base_url')):
        return True
    if any(marked_label(fmt.get(k)) for k in ('format_note', 'format_id', 'quality_label', 'format')):
        return True
    if site in ('tiktok', 'douyin') and (
            str(fmt.get('format_id', '')).lower().startswith('download')
            or str(fmt.get('format_note', '')).lower().startswith('download video')):
        return True
    return False


def tagged_file(metadata):
    """Refuse a finished file with a positive platform watermark tag."""
    parts = [metadata.get('format') or {}, *(metadata.get('streams') or [])]
    for part in parts:
        tags = part.get('tags') or {}
        if flag(tags):
            return True
        for key, value in tags.items():
            if not isinstance(value, str) or len(value) > 8192:
                continue
            if key.lower() in ('description', 'comment', 'extra', 'metadata', 'video_info') and value.startswith('{'):
                try:
                    if flag(json.loads(value)):
                        return True
                except (ValueError,RecursionError):
                    pass
    return False
