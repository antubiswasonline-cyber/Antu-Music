# FFmpeg C Headers Directory

Place the matching LGPL FFmpeg header directories here before running Gradle Sync:

```text
app/src/main/cpp/include/
├── libavcodec/
│   └── avcodec.h
├── libavformat/
│   └── avformat.h
├── libavutil/
│   ├── avutil.h
│   ├── channel_layout.h
│   ├── opt.h
│   └── samplefmt.h
└── libswresample/
    └── swresample.h
```

Both FFmpeg 4.x (`swr_alloc_set_opts`) and FFmpeg 5.1+ / 6.x / 7.x (`swr_alloc_set_opts2` / `AVChannelLayout`) are supported automatically by `FFmpegDecoder.cpp`.
