"""Local, non-destructive region interpolation for marks already encoded in the picture."""
import json
import math
from pathlib import Path
import subprocess
import time
from pages import Stop


def prepare_filter(width, height, regions):
    if not (isinstance(regions, list) and 1 <= len(regions) <= 4):
        raise Stop('region')
    if min(width, height) < 24 or max(width, height) > 8192:
        raise Stop('region')
    # The Android preview and FFmpeg both display rotation as in the source.
    # Use even dimensions for 4:2:0. Keep a one-pixel interpolation border.
    width -= width % 2
    height -= height % 2
    filters = ['format=yuv420p', f'crop={width}:{height}:0:0']
    for region in regions:
        if not isinstance(region, list) or len(region) != 4:
            raise Stop('region')
        if not all(isinstance(n,(float,int)) and math.isfinite(n) and 0 <= n <= 1 for n in region):
            raise Stop('region')
        left, top, right, bottom = region
        if right - left < .012 or bottom - top < .012 or (right-left) * (bottom-top) > .38:
            raise Stop('region')
        x = max(2, math.floor(width * left) - 2)
        y = max(2, math.floor(height * top) - 2)
        end_x = min(width - 2, math.ceil(width * right) + 2)
        end_y = min(height - 2, math.ceil(height * bottom) + 2)
        if end_x - x < 4 or end_y - y < 4:
            raise Stop('region')
        filters.append('delogo=x=%d:y=%d:w=%d:h=%d' % (x,y,end_x-x,end_y-y))
    return ','.join(filters)


def trim_filter(width, height, regions):
    """Crop to the area the user explicitly chose to retain."""
    if len(regions)!=1 or len(regions[0])!=4:
        raise Stop('region')
    coords = regions[0]
    if not all(isinstance(n,(int,float)) and math.isfinite(n) and 0<=n<=1 for n in coords):
        raise Stop('region')
    l,t,r,b=coords
    x,y=math.ceil(width*l/2)*2,math.ceil(height*t/2)*2
    w,h=math.floor(width*r/2)*2-x,math.floor(height*b/2)*2-y
    if min(w,h)<32 or w<.2*width or h<.2*height or (w==width and h==height):
        raise Stop('region')
    return f'format=yuv420p,crop={w}:{h}:{x}:{y}'


def process(job, ffprobe, ffmpeg, emit, have_space):
    src = Path('local.media')
    if not src.is_file() or src.is_symlink() or src.stat().st_size < 128:
        raise Stop('missing')
    src_size = src.stat().st_size
    have_space(src_size)
    probe = subprocess.run([ffprobe, '-v', 'error', '-protocol_whitelist', 'file,pipe', '-select_streams', 'v:0',
                            '-show_entries', 'stream=width,height:stream_tags=rotate:stream_side_data=rotation:format=duration,format_name',
                            '-of', 'json', str(src)], capture_output=True, timeout=25)
    info = json.loads(probe.stdout or b'{}')
    streams = info.get('streams', [])
    if not streams or probe.returncode:
        raise Stop('no_video')
    names = set((info.get('format',{}).get('format_name') or '').split(','))
    if not names & {'mp4','mov','webm','matroska','mpegts','avi','3gp','flv','m4v','mpeg'}:
        raise Stop('no_video')
    v = streams[0]
    rotation = next((row.get('rotation') for row in v.get('side_data_list',[]) if 'rotation' in row),
                    v.get('tags',{}).get('rotate', 0))
    w, h = int(v.get('width',0)), int(v.get('height',0))
    if int(rotation) % 180 == 90:
        w,h = h,w
    duration = float(info['format'].get('duration') or 0)
    vf = (trim_filter if job.get('method')=='trim' else prepare_filter)(w,h,job.get('regions'))
    output = Path('clip.mp4')
    emit('repair', percent=1)
    cmd = [ffmpeg, '-hide_banner','-nostdin','-y','-loglevel','error','-nostats','-progress','pipe:1',
           '-filter_threads','1','-threads','2','-protocol_whitelist','file,pipe','-i',str(src),
           '-map','0:v:0','-map','0:a:0?', '-map_metadata','-1', '-map_chapters','-1',
           '-vf',vf, '-c:v','libx264','-threads','2','-preset','superfast','-crf','18',
           # Some arm64 builds advertise SIMD instructions unavailable on the device.
           # libx264 then crashes with SIGILL. Disable its separate assembly dispatcher.
           '-x264-params','asm=0',
           '-pix_fmt','yuv420p','-c:a','aac','-b:a','192k','-movflags','+faststart',str(output)]
    # Limit external commands to known binaries and paths inside this task. No user URL is passed.
    previous = 0
    with subprocess.Popen(cmd, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL,
                          text=True) as child:
        try:
            for line in child.stdout:
                if not line.startswith('out_time_us=') or time.monotonic() - previous < .38:
                    continue
                have_space()
                previous = time.monotonic()
                t = line.strip().partition('=')[2]
                pct = int(95 * int(t) / (duration*1000000)) if t.isdigit() and duration > 0 else 1
                emit('repair', percent=max(1,min(95,pct)))
            if child.wait() != 0 or not output.is_file():
                raise Stop('repair_failed')
        finally:
            if child.poll() is None:
                child.terminate()
    src.unlink()
