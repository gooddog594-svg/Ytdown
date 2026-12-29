# Ytdown — Python prototype

Use only for videos you own or are authorized to download, consistent with platform terms. This is a command-line downloader, not an APK or native YouTube app integration. Simultaneous native playback is not implemented.

## Termux

```sh
pkg install git python ffmpeg
git clone https://github.com/gooddog594-svg/Ytdown.git
cd Ytdown
python install_dependencies.py
python run_youtube_downloader.py --help
```

Downloads default to the project downloads directory. FFmpeg is needed for merging separate video and audio streams. The format option selects the merge container; it does not guarantee transcoding. Android runtime compatibility and live downloads are unverified.

Run offline tests with `python -m unittest`.
