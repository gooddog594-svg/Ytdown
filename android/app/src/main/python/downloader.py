"""Foreground downloader for authorized public video files. No credentials or DRM handling."""
import json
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
    host = parsed.hostname.lower().rstrip('.')
    if host in ('spotify.com', 'spotify.link', 'spoti.fi') or host.endswith(('.spotify.com', '.spotify.link', '.spoti.fi')):
        raise ValueError('Open Spotify links in the Spotify tab; audio extraction is not supported')
    return value

def rate_options(bytes_per_second):
    if not isinstance(bytes_per_second, int) or not 0 <= bytes_per_second <= 10 * 1024 * 1024:
        raise ValueError("Invalid speed limit")
    return {"ratelimit": bytes_per_second, "concurrent_fragment_downloads": 1} if bytes_per_second else {}

def blocked_reason(info, *, incomplete=False):
    if info.get('_type') in ('playlist', 'multi_video') or info.get('is_live'):
        return "Only individual, non-live videos are supported"
    if (info.get('age_limit') or 0) >= 18:
        return "Age-restricted videos are not supported"
    if info.get('has_drm'):
        return "Protected video is not supported"
    return None

def select_streams(formats, height):
    """Prefer exact requested resolution, otherwise best compatible video with sound."""
    if height not in (0, 360, 480, 720, 1080, 2160):
        raise ValueError("Invalid quality")
    def codec(f, key):
        return str(f.get(key) or 'none').lower()
    def eligible(f):
        return (f.get('url') and f.get('format_id') and not f.get('has_drm')
                and f.get('protocol') in ('https', 'http_dash_segments', 'm3u8_native'))
    usable = [f for f in formats if eligible(f)]
    audio = [f for f in usable if f.get('ext') == 'm4a'
             and codec(f, 'vcodec') == 'none' and codec(f, 'acodec').startswith('mp4a')]
    best_audio = max(audio, key=lambda f: f.get('abr') or f.get('tbr') or 0, default=None)
    candidates = []
    for f in usable:
        v, a = codec(f, 'vcodec'), codec(f, 'acodec')
        if v == 'none':
            continue
        if a != 'none' and f.get('ext') in ('mp4', 'webm', 'mkv', 'mov', '3gp'):
            candidates.append((f, None))
        elif best_audio and a == 'none' and f.get('ext') == 'mp4' and v.startswith(('avc1', 'avc3')):
            candidates.append((f, best_audio))
    if not candidates:
        raise ValueError("No compatible video with audio is available. The source may require unsupported formats or additional playback support.")
    exact = [pair for pair in candidates if height and pair[0].get('height') == height]
    return max(exact or candidates, key=lambda pair: (
        pair[0].get('height') or 0, pair[0].get('fps') or 0,
        pair[0].get('tbr') or 0, pair[1] is None))

def download(url, height, directory, callback, bytes_per_second=0):
    import yt_dlp
    url = validate_url(url)
    root = Path(directory).resolve()
    root.mkdir(parents=True, exist_ok=True)
    if height not in (0, 360, 480, 720, 1080, 2160):
        raise ValueError("Invalid quality")

    def check_cancel():
        if callback.isCancelled():
            raise RuntimeError("Cancelled")

    check_cancel()
    opts = {
        'noplaylist': True, 'restrictfilenames': True, 'overwrites': False,
        'socket_timeout': 15, 'retries': 2, 'fragment_retries': 2,
        'quiet': True, 'no_warnings': True, 'hls_prefer_native': True,
        'match_filter': blocked_reason,
    }
    opts.update(rate_options(bytes_per_second))
    # Discover all offered formats even when no pre-muxed stream exists.
    with yt_dlp.YoutubeDL(dict(opts, format='bestvideo/best/bestaudio',
                               ignore_no_formats_error=True)) as ydl:
        info = ydl.extract_info(url, download=False)
    check_cancel()
    if not isinstance(info, dict):
        raise ValueError("No available video metadata; private or restricted videos are not supported")
    reason = blocked_reason(info)
    if reason:
        raise ValueError(reason)
    formats = info.get('formats') or ([info] if info.get('url') else [])
    video, audio = select_streams(formats, height)

    def transfer(fmt, prefix, offset, span):
        check_cancel()
        def progress(data):
            check_cancel()
            total = data.get("total_bytes") or data.get("total_bytes_estimate") or 0
            done = data.get("downloaded_bytes") or 0
            callback.progress(offset + min(span, int(done * span / total)) if total else -1)
        def selector(context):
            # Select only the format discovered earlier; do not change access settings.
            for candidate in context.get('formats', []):
                if candidate.get('format_id') == fmt['format_id'] and not candidate.get('has_drm'):
                    yield candidate
                    return
        transfer_opts = dict(opts, format=selector, progress_hooks=[progress],
                             outtmpl=str(root / (prefix + '%(title).120B [%(id)s].%(ext)s')))
        with yt_dlp.YoutubeDL(transfer_opts) as ydl:
            result = ydl.download([url])
            if result:
                raise RuntimeError("Download failed")
        check_cancel()
        files = [p for p in root.iterdir() if p.is_file() and p.name.startswith(prefix)
                 and not p.name.endswith(('.part', '.ytdl', '.temp'))]
        if len(files) != 1 or files[0].stat().st_size == 0:
            raise RuntimeError("No complete video or audio file was produced")
        return files[0]

    if audio is None:
        file = transfer(video, 'media-', 0, 90)
        # Temporary prefix is removed for the final shared file name.
        named = file.with_name(file.name.removeprefix('media-'))
        file.rename(named)
        return json.dumps({'video': str(named)})
    video_file = transfer(video, 'video-', 0, 70)
    audio_file = transfer(audio, 'audio-', 70, 20)
    return json.dumps({'video': str(video_file), 'audio': str(audio_file),
                       'name': video_file.name.removeprefix('video-')})
