"""Offline integration checks. Run with python3.11 -IBS tools/test_youtube.py."""
import contextlib
import io
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "app/src/main/assets/engine"))
import bridge
from pages import Stop


def formats(count=2):
    return [dict(format_id=str(i), url=f"https://cdn.example.org/video{i}.mp4", ext="mp4",
                 height=360*(i+1), protocol="https", vcodec="avc1", acodec="mp4a")
            for i in reversed(range(count))]


class YouTubeTests(unittest.TestCase):
    def setUp(self):
        self.logger = bridge.Log()
        self.ydl = bridge.make_downloader("youtube")(bridge.media_options(0, self.logger))
        self.addCleanup(self.ydl.close)
        prior = bridge.PROBE_ONLY
        self.addCleanup(setattr, bridge, 'PROBE_ONLY', prior)
        bridge.PROBE_ONLY = False

    def test_reason_codes(self):
        reasons = [
            ("Sign in to confirm you’re not a bot. Use --cookies-from-browser or --cookies", "yt_bot"),
            ("Sign in to confirm your age", "yt_age"),
            ("Private video. Sign in if you have been granted access", "yt_private"),
            ("Please sign in", "yt_login"),
            ("This video is unavailable", "yt_unavailable"),
            ("This video is not available in your country", "geo"),
            ("HTTP Error 429: Too Many Requests", "rate"),
            ("HTTP Error 403: Forbidden", "denied"),
            ("Connection timed out", "network"),
            ("Requested format is not available", "yt_format"),
            ("Members-only content", "restricted"),
        ]
        for text, result in reasons:
            with self.subTest(text=text):
                self.assertEqual(bridge.youtube_failure(text), result)

    def test_false_login_matches(self):
        self.assertEqual(bridge.youtube_failure(
            "ERROR: [youtube] abc401xx412: HTTP Error 403: Forbidden. Use --cookies for authentication"), "denied")
        self.assertEqual(bridge.youtube_failure(
            "ERROR: [youtube] abc401xx412: no video formats https://example.org/401?login=true"), "yt_format")
        self.assertEqual(bridge.youtube_failure("HTTP Error 404: Not Found. See cookie FAQ"), "expired")
        self.assertEqual(bridge.youtube_failure("No video", "No supported JavaScript runtime"), "yt_runtime")

    def test_selected_format_falls_back_to_working_public_stream(self):
        selected, probes = [], []
        def check(_name, info, test=False):
            self.assertTrue(test)
            probes.append(info['height'])
            return info['height'] == 360, True
        def save(info):
            selected.append(info['height'])
        events=io.StringIO()
        with patch.object(self.ydl,'dl',side_effect=check), patch.object(self.ydl,'process_info',side_effect=save), contextlib.redirect_stdout(events):
            self.ydl.process_ie_result(dict(id='fixture001',title='test',formats=formats(),extractor='youtube',extractor_key='Youtube'))
        self.assertEqual(probes, [720,360])
        self.assertEqual(selected, [360])
        self.assertEqual(json.loads(events.getvalue()), dict(kind='stream_skipped',count=1))

    def test_no_retries_after_access_or_rate_limit(self):
        for msg,cause in [('Sign in to confirm you’re not a bot', 'yt_bot'),('HTTP Error 429','rate'),
                          ('Private video', 'yt_private'),('Sign in to confirm your age','yt_age')]:
            def fail(*args, **kwargs):
                self.logger.error(msg)
                return False,False
            with patch.object(self.ydl,'dl',side_effect=fail) as check, self.assertRaisesRegex(Stop,cause):
                list(self.ydl._check_formats(formats()))
            self.assertEqual(check.call_count,1)

    def test_limit_alternative_requests(self):
        with patch.object(self.ydl,'dl',return_value=(False,False)) as check, contextlib.redirect_stdout(io.StringIO()):
            with self.assertRaisesRegex(Stop,'yt_format'):
                list(self.ydl._check_formats(formats(15)))
            self.assertEqual(check.call_count,5)

    def test_protected_or_live_never_probed(self):
        with patch.object(self.ydl,'dl',side_effect=AssertionError("attempted a transfer")):
            with self.assertRaisesRegex(Stop,'restricted'):
                self.ydl.process_video_result(dict(formats=[dict(x,has_drm=True) for x in formats()]))
            with self.assertRaisesRegex(Stop,'live'):
                self.ydl.process_video_result(dict(formats=formats(),is_live=True))


if __name__ == '__main__':
    unittest.main(verbosity=2)
