import tempfile
import unittest
from pathlib import Path
from download_youtube import options, main

class Tests(unittest.TestCase):
    def test_options(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp) / 'videos'
            opts = options(folder, 720, 'mp4')
            self.assertTrue(folder.is_dir())
            self.assertFalse(opts['overwrites'])
            self.assertIn('height<=720', opts['format'])
    def test_invalid_url(self):
        with self.assertRaises(SystemExit) as error:
            main(['invalid'])
        self.assertEqual(error.exception.code, 2)

if __name__ == '__main__':
    unittest.main()
