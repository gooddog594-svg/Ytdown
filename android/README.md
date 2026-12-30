# Ytdown Android preview

Native Android UI and embedded Python, no Termux required. Supports Android 10+ on arm64-v8a and x86_64. In the YouTube app, choose Share → Ytdown to populate the URL. Only download content you own or are authorized to download, in accordance with the source's terms. Does not use account credentials, DRM circumvention, or private app data.

Auto selects the best compatible stream, including separate AVC MP4 video and AAC M4A audio merged using Android MediaMuxer without FFmpeg. When a specific quality is selected, that exact resolution is preferred; if unavailable, the downloader falls back to the best compatible option. Sources that do not offer compatible downloadable streams are reported without attempting to bypass restrictions. Live streams and age-restricted videos are not supported. Downloads run in the activity; leaving the app or Android reclaiming the process can interrupt them. Cancellation is cooperative and may take until the next network timeout or progress callback. Completed videos are published directly in the shared internal-storage Movies folder (no Ytdown subfolder) using MediaStore. Dark mode follows the system initially and can be toggled; the selected appearance, quality and speed limit are remembered. Speed limiting uses yt-dlp's byte-per-second setting, with a single fragment worker; overhead and brief bursts may vary. Temporary data is removed on normal failure/cancel.

GitHub Actions builds a debug-signed APK and publishes a preview release after a successful build. Debug signatures are not suitable for production distribution and may change between runs. Tests are offline; actual Android devices and downloads require separate validation.

Local build: JDK 17, Gradle 8.9, Python 3.11, Android SDK 35, and internet access to dependency repositories. Run `gradle -p android :app:assembleDebug` from the repository root.

## Spotify and local audio

Share a direct Spotify track, album or playlist link to Ytdown, or paste it on the Spotify tab. Open it in the official Spotify app (or the browser if unavailable), or save/remove it from a private on-device link library. No Spotify authentication, audio extraction, Premium bypass, or Spotify downloads are implemented. For your own audio files, use Android's document picker, keep read access, and play/pause/stop them in the local audio library. Removing an entry never deletes the original file. Playback stops when leaving the activity or switching to the YouTube tab. Dark mode applies across both tabs.
