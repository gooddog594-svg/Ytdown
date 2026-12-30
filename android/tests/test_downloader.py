import sys
import unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from downloader import validate_url, format_for, rate_options, download
from unittest.mock import MagicMock, patch
import tempfile

class DownloaderTests(unittest.TestCase):
    def test_valid(self):
        self.assertEqual(validate_url(' https://example.org/video.mp4 '), 'https://example.org/video.mp4')
    def test_invalid(self):
        for value in ('http://example.org', 'https://a:b@example.org', 'https://[bad', 'https://example.org:8080', 'https://example.org/a b'):
            with self.subTest(value=value), self.assertRaises(ValueError):
                validate_url(value)
    def test_quality(self):
        self.assertEqual(format_for(720), 'best[vcodec!=none][acodec!=none][height=720]/best[vcodec!=none][acodec!=none]')
        with self.assertRaises(ValueError):
            format_for(999)
    def test_muxed(self):
        self.assertIn('[acodec!=none]', format_for(1080))
        self.assertNotIn('+', format_for(1080))

    def test_auto_best(self):
        self.assertEqual(format_for(0), 'best[vcodec!=none][acodec!=none]')
    def test_rate_limit(self):
        self.assertEqual(rate_options(0), {})
        self.assertEqual(rate_options(512 * 1024), {'ratelimit': 524288, 'concurrent_fragment_downloads': 1})
        for invalid in (-1, 11 * 1024 * 1024, '512K'):
            with self.assertRaises(ValueError):
                rate_options(invalid)
    def test_download_passes_options(self):
        callback = MagicMock()
        callback.isCancelled.return_value = False
        fake = MagicMock()
        client = fake.YoutubeDL.return_value.__enter__.return_value
        client.extract_info.return_value = {'age_limit': 0}
        with tempfile.TemporaryDirectory() as tmp, patch.dict(sys.modules, {'yt_dlp': fake}):
            def write_file(urls):
                Path(tmp, 'video.mp4').write_bytes(b'example')
                return 0
            client.download.side_effect = write_file
            self.assertEqual(download('https://example.org/video', 0, tmp, callback, 1024), str(Path(tmp, 'video.mp4')))
            opts = fake.YoutubeDL.call_args.args[0]
            self.assertEqual(opts['ratelimit'], 1024)
            self.assertEqual(opts['format'], format_for(0))
    def test_age_restricted_rejected(self):
        callback = MagicMock()
        callback.isCancelled.return_value = False
        fake = MagicMock()
        client = fake.YoutubeDL.return_value.__enter__.return_value
        client.extract_info.return_value = {'age_limit': 18}
        with tempfile.TemporaryDirectory() as tmp, patch.dict(sys.modules, {'yt_dlp': fake}):
            with self.assertRaises(ValueError):
                download('https://example.org/video', 0, tmp, callback)
            client.download.assert_not_called()
