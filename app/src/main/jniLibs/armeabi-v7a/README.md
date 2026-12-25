# FFmpeg Prebuilt Native Libraries (armeabi-v7a)

Place the following **LGPL-compliant** `armeabi-v7a` FFmpeg shared libraries here before running Gradle Sync:

- `libavcodec.so`
- `libavformat.so`
- `libavutil.so`
- `libswresample.so`

Make sure they are compiled against the same FFmpeg version as `app/src/main/cpp/include/` headers and aligned to 16 KB page size (`-Wl,-z,max-page-size=16384`) for Android 15+ compatibility.
