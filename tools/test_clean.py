"""Offline contract tests for the actual APK's worker. Run with python3.11 -B tools/test_clean.py."""
from pathlib import Path
import contextlib
import io
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest

ENGINE = Path(__file__).resolve().parents[1] / 'app/src/main/assets/engine'
sys.path.insert(0, str(ENGINE))
import bridge
from pages import public_info, Stop
from clean import marked_label, rejected, marked_url, plain_playback, tagged_file
from repair import prepare_filter

ORIGINAL = 'https://cdn.example.com/normal.mp4'
STAMPED = 'https://cdn.example.com/clip_watermarked.mp4'
DY = 'https://aweme.snssdk.com/aweme/v1/playwm/?video_id=abcdef345678&ratio=720p&line=0'


def tt_doc(video):
    obj={'__DEFAULT_SCOPE__':{'webapp.video-detail':{'itemInfo':{'itemStruct':{'video': video}}}}}
    return '<script id="__UNIVERSAL_DATA_FOR_REHYDRATION__">'+json.dumps(obj)+'</script>'


def dy_doc(video):
    obj={'loaderData':{'post':{'videoInfoRes':{'item_list':[{'aweme_id':'12345','video':video}]}}}}
    return 'window._ROUTER_DATA = '+json.dumps(obj)


class SourceTests(unittest.TestCase):
    def test_current_douyin_short_link_player(self):
        u = 'https://aweme.snssdk.com/aweme/v1/playwm/?line=0&logo_name=aweme_diversion_search&ratio=720p&video_id=abcdef123456'
        info = public_info('douyin', dy_doc({'play_addr':{'url_list':[u]}}),
                           'https://www.iesdouyin.com/share/video/12345/', allow_repair=True)
        self.assertEqual(info['formats'][0]['url'],
             'https://aweme.snssdk.com/aweme/v1/play/?line=0&ratio=720p&video_id=abcdef123456')
        self.assertEqual([v['url'] for v in info['_repair_formats']], [u])
        for extra in ('&sig=abc', '&video_id=other', '&token=abc', '&line=1'):
            self.assertEqual(plain_playback(u+extra), u+extra)

    def test_marked_douyin_is_never_a_clean_format(self):
        u = 'https://v.example.douyinvod.com/clip.mp4?watermark=1&sig=abc'
        page = 'https://www.iesdouyin.com/share/video/12345/'
        doc = dy_doc({'play_addr':{'url_list':[u]}})
        with self.assertRaisesRegex(Stop,'watermark'):
            public_info('douyin',doc,page)
        result = public_info('douyin',doc,page,allow_repair=True)
        self.assertFalse(result['formats'])
        self.assertEqual(result['_repair_formats'][0]['url'],u)
        with self.assertRaisesRegex(Stop,'restricted'):
            public_info('douyin',doc.replace('"aweme_id":','"prevent_download":true,"aweme_id":'),page,allow_repair=True)
        self.assertIsNone(public_info('douyin',doc,page.replace('12345','45678'),allow_repair=True))
        with self.assertRaisesRegex(Stop,'watermark'):
            public_info('douyin',doc.replace('v.example.douyinvod.com','example.com'),page,allow_repair=True)

    def test_douyin_backup_goes_through_validation(self):
        link = 'https://v.example.douyinvod.com/stamped.mp4?wm=1'
        doc = dy_doc({'download_addr': {'url_list':[link]}})
        info = public_info('douyin',doc,'https://www.iesdouyin.com/share/video/12345/',allow_repair=True)
        prior = bridge.PROBE_ONLY
        try:
            bridge.PROBE_ONLY = True
            with bridge.make_downloader('douyin')(bridge.media_options(0,bridge.Log())) as ydl:
                with contextlib.redirect_stdout(io.StringIO()):
                    bridge.process_public_video(ydl,info)
                self.assertTrue(ydl.needs_repair)
                self.assertEqual(ydl.stage_urls,frozenset([link]))
        finally:
            bridge.PROBE_ONLY = prior

    def test_dy_public_source(self):
        fmt = public_info('douyin',dy_doc({'play_addr':{'url_list':[DY]}}),
                          'https://www.iesdouyin.com/share/video/12345/')['formats'][0]
        self.assertEqual(fmt['url'],DY.replace('/playwm/', '/play/'))
        self.assertFalse(rejected(fmt,'douyin'))

    def test_only_scoped_player(self):
        for u in (DY.replace('aweme.snssdk.com', 'invalid.example'), DY+'&token=auth',DY+'&sig=abcd'):
            self.assertEqual(plain_playback(u),u)
            self.assertTrue(marked_url(u))

    def test_tt_skip_download(self):
        got = public_info('tiktok', tt_doc({'downloadAddr':STAMPED,'playAddr':ORIGINAL}),
                          'https://www.tiktok.com/@demo/video/12345')
        self.assertEqual([f['url'] for f in got['formats']],[ORIGINAL])

    def test_tt_only_download(self):
        with self.assertRaisesRegex(Stop,'watermark'):
            public_info('tiktok',tt_doc({'downloadAddr':ORIGINAL}),'https://www.tiktok.com/@demo/video/12345')

    def test_tt_same_asset_not_accepted(self):
        with self.assertRaisesRegex(Stop,'watermark'):
            public_info('tiktok',tt_doc({'downloadAddr':ORIGINAL,'playAddr':ORIGINAL}),'https://www.tiktok.com/@demo/video/12345')

    def test_tt_multiformat(self):
        got=public_info('tiktok',tt_doc({'downloadAddr':STAMPED,'bitrateInfo':[
            {'PlayAddr':{'UrlList':[STAMPED]}},
            {'PlayAddr':{'UrlList':[ORIGINAL],'Width':720,'Height':1280}}]}),'https://www.tiktok.com/@demo/video/12345')
        self.assertEqual([f['url'] for f in got['formats']],[ORIGINAL])

    def test_ks_keep_only_clean(self):
        doc='window.INIT_STATE = '+json.dumps({'doc':{'photo':{'mainMvUrls':[{'url':STAMPED},{'url':ORIGINAL}]}}})
        got=public_info('kuaishou',doc,'https://www.kuaishou.com/short-video/123')
        self.assertEqual([f['url'] for f in got['formats']],[ORIGINAL])

    def test_ks_restrictions(self):
        doc='window.INIT_STATE = '+json.dumps({'doc':{'photo':{'mainMvUrls':[{'url':ORIGINAL}],'allowDownload':False}}})
        with self.assertRaisesRegex(Stop,'restricted'):
            public_info('kuaishou',doc,'https://www.kuaishou.com/short-video/123')

    def test_labels(self):
        for txt in ('watermarked', 'Download video, watermarked', '有水印', '带水印版','WM'):
            self.assertTrue(marked_label(txt),txt)
        for txt in ('无水印', 'watermark-free', 'no-watermark', 'without watermark', 'unwatermarked', 'preview'):
            self.assertFalse(marked_label(txt),txt)

    def test_flags_and_original_signatures(self):
        for url in (STAMPED,ORIGINAL+'?watermark=1', ORIGINAL+'?wm=true', ORIGINAL+'?isWatermarked=YES'):
            self.assertTrue(marked_url(url))
        for url in (ORIGINAL+'?wm=0', ORIGINAL+'?watermark=false', ORIGINAL+'?sig=abc%2Fwm%2Fabc'):
            self.assertFalse(marked_url(url))

    def test_metadata(self):
        self.assertTrue(tagged_file({'streams':[{'tags':{'is_watermarked':'true'}}]}))
        self.assertTrue(tagged_file({'format':{'tags':{'comment':'{"hasWatermark":true}'}}}))
        self.assertFalse(tagged_file({'format':{'tags':{'title':'关于水印的教程','wm':'0'}}}))

    def test_selector_does_not_switch_to_marked_4k(self):
        bridge.PROBE_ONLY=True
        logger=bridge.Log()
        for q in [0,480,720,1080]:
            capture = io.StringIO()
            with contextlib.redirect_stdout(capture):
                with bridge.make_downloader('tiktok')(bridge.media_options(q,logger)) as y:
                    y.process_ie_result({'id':'fixture','title':'test','extractor':'tiktok','extractor_key':'TikTok',
                      'formats':[{'url':STAMPED,'height':2160,'format_id':'download','format_note':'watermarked','ext':'mp4'},
                                 {'url':ORIGINAL,'height':480,'format_id':'play','ext':'mp4'}]})
            self.assertEqual(json.loads(capture.getvalue().strip())['height'],480)

    def test_no_silent_fallback(self):
        with self.assertRaisesRegex(Stop,'watermark'):
            with bridge.make_downloader('tiktok')(bridge.media_options(0,bridge.Log())) as y:
                y.process_ie_result({'id':'fixture','title':'test','formats':[
                    {'url':STAMPED,'format_id':'download','format_note':'watermarked','ext':'mp4'}]})

    def test_invalid_rectangles(self):
        for r in [[],[[0,0,1,1]],[[.2,.2,.1,.1]],[[.2,.2,.3,float('nan')]],[[.2,.2,.5,.5]]*5]:
            with self.assertRaises(Stop):
                prepare_filter(720,1280,r)

    @unittest.skipUnless(shutil.which('ffmpeg') and shutil.which('ffprobe'), 'FFmpeg not installed on test machine')
    def test_repair_pixels_and_duration(self):
        with tempfile.TemporaryDirectory() as folder:
            out=Path(folder)
            subprocess.run(['ffmpeg','-v','error','-f','lavfi','-i','color=c=0x295A9B:size=540x960:rate=25:duration=2',
                            '-f','lavfi','-i','anullsrc=channel_layout=stereo:sample_rate=44100','-vf',
                            'drawbox=x=345:y=43:w=148:h=42:color=white:t=fill,drawbox=x=354:y=50:w=130:h=28:color=red:t=fill',
                            '-shortest','-c:v','libx264','-threads','2','-c:a','aac','demo.mp4'],cwd=out,check=True)
            shutil.copyfile(out/'demo.mp4',out/'local.media')
            job={'regions':[[.628,.037,.924,.096]]}
            result=subprocess.run([sys.executable,'-IBS',str(ENGINE/'bridge.py')],cwd=out,text=True,input=json.dumps(job),
                                  capture_output=True,timeout=45,check=True)
            info=json.loads(result.stdout.splitlines()[-1])
            self.assertEqual(info['kind'],'done')
            self.assertEqual((info['width'],info['height'],info['duration'],info['audio']),(540,960,2000,True))
            def sample(file):
                return list(subprocess.check_output(['ffmpeg','-v','error','-i',file,'-vf','crop=120:22:358:52,scale=1:1',
                    '-frames:v','1','-pix_fmt','rgb24','-f','rawvideo','-'],cwd=out))
            self.assertGreater(sample('demo.mp4')[0],240)
            self.assertLess(max(abs(a-b) for a,b in zip(sample('clip.mp4'),[41,90,155])),10)
            self.assertTrue((out/'demo.mp4').exists())


    @unittest.skipUnless(shutil.which('ffmpeg') and shutil.which('ffprobe'), 'FFmpeg not installed on test machine')
    def test_rotation_two_regions_no_audio(self):
        with tempfile.TemporaryDirectory() as directory:
            root=Path(directory)
            def run(cmd):
                return subprocess.run(['ffmpeg','-loglevel','error',*cmd],check=True,cwd=root,capture_output=True).stdout
            run(['-f','lavfi','-i','color=c=0x295A9B:size=960x540:rate=24:duration=1',
                 '-vf','drawbox=x=12:y=12:w=100:h=42:color=red:t=fill,drawbox=x=842:y=472:w=100:h=42:color=green:t=fill',
                 '-c:v','libx264','-threads','2','test.mp4'])
            try:
                run(['-display_rotation:v:0','90','-i','test.mp4','-codec','copy','test-rotated.mp4'])
            except subprocess.CalledProcessError:
                run(['-y','-i','test.mp4','-metadata:s:v','rotate=90','-codec','copy','test-rotated.mp4'])
            (root/'test-rotated.mp4').rename(root/'local.media')
            task=dict(regions=[[0.001,0.87,0.11,0.998],[0.85,0.005,0.99,0.13]])
            out=subprocess.run([sys.executable,'-IBS',str(ENGINE/'bridge.py')],input=json.dumps(task),text=True,
                               capture_output=True,cwd=root,timeout=45,check=True)
            m=json.loads(out.stdout.splitlines()[-1])
            self.assertEqual((m['width'],m['height'],m['audio']),(540,960,False))
            for x,y in [(32,900),(482,52)]:
                pix=run(['-i','clip.mp4','-vf',f'crop=10:10:{x}:{y},scale=1:1',
                         '-frames:v','1','-pix_fmt','rgb24','-f','rawvideo','-'])
                self.assertLess(max(abs(a-b) for a,b in zip(pix,[41,90,155])),10)

if __name__=='__main__':
    unittest.main(verbosity=2)
