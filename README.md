# ANTU AUDIO — Universal Professional Audiophile Music Player

**Tagline:** Pure Sound. No Compromise.  
**Developer:** Antu Biswas (`antu.biswas.me@gmail.com`)  
**Platform:** Native Android (Kotlin, Jetpack Compose, Material 3, Room, DataStore)

## Implemented Architecture

- **Core Models & Registry** (`core/model`, `core/registry`): Centralized `AudioRegistry` exposing honest compatibility status for formats, decoders, and engines.
- **Database & Preferences** (`core/database`, `core/preferences`, `core/repository`): Room SQLite database (tracks, playlists, favorites, history, DSP presets, diagnostic logs) + DataStore preferences.
- **Decoder Framework** (`audio/decoder`):
  - `UncompressedPcmDecoder`: Pure-Kotlin RIFF/WAVE (`WAV`, `BWF`, `RF64`) and `AIFF`/`AIFC` parser & decoder (8/16/24/32-bit int & 32-bit float).
  - `DsdDecoder`: Pure-Kotlin `DSF` / `DSDIFF` (`.dff`) parser with real 1-bit DSD-to-PCM decimation filter & DC blocker (honestly reported as converted PCM).
  - `MediaCodecDecoder`: Real Android `MediaExtractor` + `MediaCodec` PCM decoder for FLAC, MP3, AAC, M4A, OGG Vorbis, Opus, AMR, and device-supported ALAC.
  - `TestSignalDecoder`: Real mathematical IEEE-float reference signal generator (1 kHz Sine, Hi-Res 24/96 Triad, L/R Channel ID, 20 Hz–20 kHz Log Sweep, Pink Noise, IMD Dual-Tone).
- **Audio Engine Framework** (`audio/engine`):
  - `AudioTrackEngine` (`AUDIOTRACK_PRO` & `AUDIOTRACK_LOW_LATENCY`): Supports 16/24-bit packed (API 31+), 32-bit int (API 31+), and 32-bit float PCM, explicit `AudioDeviceInfo` routing, and real underrun telemetry.
  - `PlatformMediaEngine`: Android `MediaPlayer` wrapper for MIDI, variable playback speed, and OEM codec passthrough.
  - Honest unbundled NDK entries (`Oboe`, `AAudio`, `FFmpeg`, `libVLC`, `libFLAC`, `libsndfile`, `WavPack`, `APE`, `libopenmpt`) are clearly marked **Not Bundled** in the registry.
- **DSP, Resampler & FFT** (`audio/dsp`):
  - Double-precision RBJ cookbook stereo biquad filters: 10/20/31-band Graphic EQ, Parametric EQ, HPF, LPF.
  - Preamp, ReplayGain, Headphone Crossfeed, Mid/Side Stereo Width, Channel Balance, Soft-Knee Limiter, Peak/RMS dBFS meters.
  - Pure-Kotlin Linear, Cubic Hermite, and Blackman-Windowed Sinc resampler.
  - Real 1024-pt Hann-windowed Radix-2 FFT spectrum & live waveform analyzer.
- **Hardware Output & USB DAC** (`audio/output`): Live `AudioDeviceCallback` capability inspection + `UsbManager` USB Audio Class detection & permission flow.
- **Foreground Playback Service** (`audio/service`): `mediaPlayback` foreground service with `MediaSession` and notification transport controls.
- **Library & Scanner** (`audio/scanner`): `MediaStore` audio indexer + zero-permission Storage Access Framework (`OpenDocumentTree` / `OpenDocument`) import + embedded cover art extraction.

## Honest Bit-Perfect Policy
Bit-Perfect status is only reported as **Verified** when every verifiable condition passes (DSP bypassed, native PCM without DSD conversion, matching source/engine rate, unity gain, direct AudioTrack engine, lossless-capable output route, OS mixer/DAC rate alignment, and preserved bit depth).
