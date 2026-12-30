# Ytdown Android preview

Native Android UI and embedded Python, no Termux required. Supports Android 10+ on arm64-v8a and x86_64. In the YouTube app, choose Share → Ytdown to populate the URL. Only download content you own or are authorized to download, in accordance with the source's terms. Does not use account credentials, DRM circumvention, or private app data.

Maximum quality is a cap, not a guarantee: only available combined audio/video streams are selected, because this build does not bundle FFmpeg. Some links may fail if the source requires a separate video/audio merge or other dependencies. Live streams and age-restricted videos are not supported. Downloads run in the activity; leaving the app or Android reclaiming the process can interrupt them. Cancellation is cooperative and may take until the next network timeout or progress callback. Completed files are published in Downloads/Ytdown using scoped storage. Temporary data is removed on normal failure/cancel.

GitHub Actions builds a debug-signed APK and publishes a preview release after a successful build. Debug signatures are not suitable for production distribution and may change between runs. Tests are offline; actual Android devices and downloads require separate validation.

Local build: JDK 17, Gradle 8.9, Python 3.11, Android SDK 35, and internet access to dependency repositories. Run `gradle -p android :app:assembleDebug` from the repository root.
