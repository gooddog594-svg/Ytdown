import sys
import json
import unittest
import tempfile
from pathlib import Path
from unittest.mock import MagicMock, patch
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from downloader import validate_url, select_streams, rate_options, download

def fmt(id, height=None, v='avc1.640028', a='none', ext='mp4', **kwargs):
    return dict(format_id=id, height=height, vcodec=v, acodec=a, ext=ext,
                url='https://example.org/file', protocol='https', **kwargs)

COMBINED=fmt('18',360,a='mp4a.40.2')
VIDEO=fmt('137',1080)
AUDIO=fmt('140',v='none',a='mp4a.40.2',ext='m4a',abr=128)

class DownloaderTests(unittest.TestCase):
    def test_valid(self):
        self.assertEqual(validate_url(' https://example.org/video.mp4 '), 'https://example.org/video.mp4')
    def test_invalid(self):
        for value in ('http://example.org','https://a:b@example.org','https://[bad','https://example.org:8080','https://example.org/a b'):
            with self.subTest(value=value), self.assertRaises(ValueError):
                validate_url(value)
    def test_auto_best_split(self):
        self.assertEqual(select_streams([COMBINED,VIDEO,AUDIO],0),(VIDEO,AUDIO))
    def test_exact(self):
        self.assertEqual(select_streams([COMBINED,VIDEO,AUDIO],360),(COMBINED,None))
    def test_fallback(self):
        self.assertEqual(select_streams([COMBINED,VIDEO,AUDIO],720),(VIDEO,AUDIO))
    def test_combined_only(self):
        self.assertEqual(select_streams([COMBINED,VIDEO],0),(COMBINED,None))
    def test_unsupported_codecs(self):
        with self.assertRaises(ValueError):
            select_streams([fmt('vp9',1080,v='vp9',ext='webm'),AUDIO],0)
    def test_no_playable_formats(self):
        for items in ([], [AUDIO], [dict(VIDEO,has_drm=True),AUDIO]):
            with self.assertRaises(ValueError): select_streams(items,0)
    def test_bad_quality(self):
        with self.assertRaises(ValueError): select_streams([COMBINED],999)
    def test_rate_limit(self):
        self.assertEqual(rate_options(0), {})
        self.assertEqual(rate_options(512*1024),{'ratelimit':524288,'concurrent_fragment_downloads':1})
        for invalid in (-1,11*1024*1024,'512K'):
            with self.assertRaises(ValueError): rate_options(invalid)
    def test_split_download(self):
        callback=MagicMock(); callback.isCancelled.return_value=False
        fake=MagicMock(); config=[]
        def create(opts):
            config.append(opts); manager=MagicMock(); client=manager.__enter__.return_value
            client.extract_info.return_value={'age_limit':0,'formats':[COMBINED,VIDEO,AUDIO]}
            def transfer(urls):
                selected=list(opts['format']({'formats':[COMBINED,VIDEO,AUDIO]}))
                self.assertEqual(len(selected),1)
                file=opts['outtmpl'].split('%(title)')[0]+'sample.'+selected[0]['ext']
                Path(file).write_bytes(b'synthetic')
                return 0
            client.download.side_effect=transfer
            return manager
        fake.YoutubeDL.side_effect=create
        with tempfile.TemporaryDirectory() as tmp, patch.dict(sys.modules, {'yt_dlp':fake}):
            result=json.loads(download('https://example.org/video',0,tmp,callback,1024))
            self.assertTrue(Path(result['video']).exists())
            self.assertTrue(Path(result['audio']).exists())
            self.assertEqual(result['name'],'sample.mp4')
            self.assertEqual([x['ratelimit'] for x in config],[1024]*3)
    def test_age_restricted_rejected(self):
        callback=MagicMock(); callback.isCancelled.return_value=False
        fake=MagicMock(); client=fake.YoutubeDL.return_value.__enter__.return_value
        client.extract_info.return_value={'age_limit':18,'formats':[COMBINED]}
        with tempfile.TemporaryDirectory() as tmp, patch.dict(sys.modules, {'yt_dlp':fake}):
            with self.assertRaises(ValueError): download('https://example.org/video',0,tmp,callback)
            client.download.assert_not_called()
    def test_cancel_before_discovery(self):
        callback=MagicMock(); callback.isCancelled.return_value=True
        fake=MagicMock()
        with tempfile.TemporaryDirectory() as tmp, patch.dict(sys.modules, {'yt_dlp':fake}):
            with self.assertRaises(RuntimeError): download('https://example.org/video',0,tmp,callback)
            fake.YoutubeDL.assert_not_called()

    def test_spotify_links_not_downloadable(self):
        for url in ('https://open.spotify.com/track/test', 'https://spotify.link/test', 'https://spoti.fi/test'):
            with self.assertRaisesRegex(ValueError, 'Spotify tab'):
                validate_url(url)
