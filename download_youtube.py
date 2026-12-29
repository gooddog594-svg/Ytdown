"""Download authorized videos using yt-dlp; not native app automation."""
import argparse
import shutil
import sys
from pathlib import Path
from urllib.parse import urlsplit

def options(output, quality, fmt):
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    return {'outtmpl': str(output / '%(title)s [%(id)s].%(ext)s'),
            'format': f'bestvideo[height<={quality}]+bestaudio/best[height<={quality}]',
            'merge_output_format': fmt, 'restrictfilenames': True,
            'socket_timeout': 30, 'retries': 3, 'noplaylist': True,
            'overwrites': False, 'continuedl': True}

def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('url')
    parser.add_argument('output', nargs='?', default='downloads')
    parser.add_argument('--quality', type=int, choices=[360,480,720,1080,2160], default=1080)
    parser.add_argument('--format', choices=['mp4','webm','mkv'], default='mp4')
    args = parser.parse_args(argv)
    try:
        url = urlsplit(args.url)
        valid = url.scheme in ('http','https') and url.hostname and not url.username and not url.password
        _ = url.port
    except ValueError:
        valid = False
    if not valid or any(c.isspace() for c in args.url):
        parser.error('Provide a complete HTTP(S) video URL without credentials')
    try:
        import yt_dlp
        opts = options(args.output,args.quality,args.format)
        if not shutil.which('ffmpeg'):
            opts['format'] = f'best[height<={args.quality}]'
            print('FFmpeg missing: using combined audio/video formats.', file=sys.stderr)
        with yt_dlp.YoutubeDL(opts) as downloader:
            result = downloader.download([args.url])
        if result == 0:
            print('Download completed.')
        return result
    except KeyboardInterrupt:
        print('Cancelled; partial files may be resumed.', file=sys.stderr)
        return 130
    except ImportError:
        print('Missing dependency: run python install_dependencies.py', file=sys.stderr)
        return 1
    except Exception as exc:
        print(f'Download failed: {exc}', file=sys.stderr)
        return 1

if __name__ == '__main__':
    raise SystemExit(main())
