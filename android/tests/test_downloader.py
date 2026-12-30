import sys
import unittest
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'app/src/main/python'))
from downloader import validate_url, format_for

class DownloaderTests(unittest.TestCase):
    def test_valid(self):
        self.assertEqual(validate_url(' https://example.org/video.mp4 '), 'https://example.org/video.mp4')
    def test_invalid(self):
        for value in ('http://example.org', 'https://a:b@example.org', 'https://[bad', 'https://example.org:8080', 'https://example.org/a b'):
            with self.subTest(value=value), self.assertRaises(ValueError):
                validate_url(value)
    def test_quality(self):
        self.assertIn('height<=720', format_for(720))
        with self.assertRaises(ValueError):
            format_for(999)
    def test_muxed(self):
        self.assertIn('[acodec!=none]', format_for(1080))
        self.assertNotIn('+', format_for(1080))
