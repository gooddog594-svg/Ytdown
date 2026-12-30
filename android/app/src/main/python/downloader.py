"""Foreground downloader for authorized public video files. No credentials or DRM handling."""
from pathlib import Path
from urllib.parse import urlsplit

def validate_url(value):
    value = value.strip()
    try:
        parsed = urlsplit(value)
        port = parsed.port
    except ValueError:
        raise ValueError("Invalid link") from None
    if (parsed.scheme != "https" or not parsed.hostname or parsed.username
            or parsed.password or any(c.isspace() for c in value) or port not in (None, 443)):
        raise ValueError("Enter a valid HTTPS video link")
    return value

def format_for(height):
    if height not in (0, 360, 480, 720, 1080, 2160):
        raise ValueError("Invalid quality")
    # Only pre-muxed streams: no native FFmpeg dependency.
    best = "best[vcodec!=none][acodec!=none]"
    return best if height == 0 else f"{best}[height={height}]/{best}"

def rate_options(bytes_per_second):
    if not isinstance(bytes_per_second, int) or not 0 <= bytes_per_second <= 10 * 1024 * 1024:
        raise ValueError("Invalid speed limit")
    return {"ratelimit": bytes_per_second, "concurrent_fragment_downloads": 1} if bytes_per_second else {}

def download(url, height, directory, callback, bytes_per_second=0):
    import yt_dlp
    url = validate_url(url)
    root = Path(directory).resolve()
    root.mkdir(parents=True, exist_ok=True)

    def check_cancel():
        if callback.isCancelled():
            raise RuntimeError("Cancelled")

    def progress(data):
        check_cancel()
        total = data.get("total_bytes") or data.get("total_bytes_estimate") or 0
        done = data.get("downloaded_bytes") or 0
        callback.progress(min(95, int(done * 95 / total)) if total else -1)

    check_cancel()
    opts = {
        'format': format_for(height), 'outtmpl': str(root / '%(title).120B [%(id)s].%(ext)s'),
        'noplaylist': True, 'restrictfilenames': True, 'overwrites': False,
        'socket_timeout': 15, 'retries': 2, 'fragment_retries': 2,
        'progress_hooks': [progress], 'quiet': True, 'no_warnings': True,
        'hls_prefer_native': True,
    }
    opts.update(rate_options(bytes_per_second))
    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(url, download=False)
        check_cancel()
        if info.get('_type') in ('playlist', 'multi_video') or info.get('is_live'):
            raise ValueError("Only individual, non-live videos are supported")
        if (info.get('age_limit') or 0) >= 18:
            raise ValueError("Age-restricted videos are not supported")
        result = ydl.download([url])
        if result:
            raise RuntimeError("Download failed")
    check_cancel()
    files = [p for p in root.iterdir() if p.is_file() and not p.name.endswith(('.part', '.ytdl', '.temp'))]
    if len(files) != 1 or files[0].stat().st_size == 0:
        raise RuntimeError("No complete video file was produced")
    return str(files[0])
