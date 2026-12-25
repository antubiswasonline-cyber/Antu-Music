# FFmpeg Prebuilt Native Libraries (arm64-v8a)

Place the following **LGPL-compliant** `arm64-v8a` FFmpeg shared libraries here before running Gradle Sync:

- `libavcodec.so`
- `libavformat.so`
- `libavutil.so`
- `libswresample.so`

Also place the matching FFmpeg header directories inside `app/src/main/cpp/include/`:
- `libavcodec/`
- `libavformat/`
- `libavutil/`
- `libswresample/`

Once present, `app/src/main/cpp/CMakeLists.txt` automatically switches `ANTU_HAS_FFMPEG=1` and links the full C++ FFmpeg decoding/resampling pipeline with zero manual edits.
