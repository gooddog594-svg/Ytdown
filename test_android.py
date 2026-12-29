import sys
import tempfile
import unittest
from unittest.mock import patch, MagicMock
from download_youtube import main

class AndroidTests(unittest.TestCase):
    def test_invalid_urls(self):
        for url in ['https://[bad', 'https://example.org:bad', 'https://a:b@example.org', 'https://example.org/a b']:
            with self.subTest(url=url), self.assertRaises(SystemExit):
                main([url])
    def test_results(self):
        for result in (0, 1):
            with tempfile.TemporaryDirectory() as tmp, patch.dict(sys.modules, {'yt_dlp': MagicMock()}) as modules:
                client = modules['yt_dlp'].YoutubeDL.return_value.__enter__.return_value
                client.download.return_value = result
                with patch('download_youtube.shutil.which', return_value=None):
                    self.assertEqual(main(['https://example.org/video', tmp]), result)
                client.download.assert_called_once_with(['https://example.org/video'])
    def test_missing_dependency(self):
        with patch.dict(sys.modules, {'yt_dlp': None}):
            self.assertEqual(main(['https://example.org/video']), 1)
