cmake_minimum_required(VERSION 3.22.1)
project(antu_audio_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_library(log-lib log)
find_package(oboe REQUIRED CONFIG)

# 16KB ELF page-size alignment for Android 15+ / Google Play compliance
set(ANTU_LINKER_FLAGS "-Wl,-z,max-page-size=16384")

# Phase 2: Google Oboe Native C++ Audio Engine
add_library(antu_oboe SHARED
    OboeEngine.cpp
    OboeJni.cpp
)
target_include_directories(antu_oboe PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_options(antu_oboe PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
target_link_options(antu_oboe PRIVATE ${ANTU_LINKER_FLAGS})
target_link_libraries(antu_oboe
    oboe::oboe
    ${log-lib}
)

# Phase 3: Dedicated Android AAudio Direct NDK Engine (dlopen/dlsym — safe on minSdk 24+)
add_library(antu_aaudio SHARED
    AAudioEngine.cpp
    AAudioJni.cpp
)
target_include_directories(antu_aaudio PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_options(antu_aaudio PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
target_link_options(antu_aaudio PRIVATE ${ANTU_LINKER_FLAGS})
target_link_libraries(antu_aaudio
    dl
    ${log-lib}
)

# Phase 4: FFmpeg Custom C++ Audio Decoding & Resampling Pipeline (LGPL prebuilt libs)
set(FFMPEG_LIB_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")
set(FFMPEG_INC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/include")

add_library(antu_ffmpeg SHARED
    FFmpegDecoder.cpp
    FFmpegJni.cpp
)
target_include_directories(antu_ffmpeg PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
target_compile_options(antu_ffmpeg PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
target_link_options(antu_ffmpeg PRIVATE ${ANTU_LINKER_FLAGS})

if(EXISTS "${FFMPEG_LIB_DIR}/libavcodec.so" AND
   EXISTS "${FFMPEG_LIB_DIR}/libavformat.so" AND
   EXISTS "${FFMPEG_LIB_DIR}/libavutil.so" AND
   EXISTS "${FFMPEG_LIB_DIR}/libswresample.so" AND
   EXISTS "${FFMPEG_INC_DIR}/libavcodec/avcodec.h")

    message(STATUS "ANTU AUDIO: Linking prebuilt LGPL FFmpeg libraries for ABI=${ANDROID_ABI}")
    add_library(avcodec SHARED IMPORTED)
    set_target_properties(avcodec PROPERTIES IMPORTED_LOCATION "${FFMPEG_LIB_DIR}/libavcodec.so")

    add_library(avformat SHARED IMPORTED)
    set_target_properties(avformat PROPERTIES IMPORTED_LOCATION "${FFMPEG_LIB_DIR}/libavformat.so")

    add_library(avutil SHARED IMPORTED)
    set_target_properties(avutil PROPERTIES IMPORTED_LOCATION "${FFMPEG_LIB_DIR}/libavutil.so")

    add_library(swresample SHARED IMPORTED)
    set_target_properties(swresample PROPERTIES IMPORTED_LOCATION "${FFMPEG_LIB_DIR}/libswresample.so")

    target_include_directories(antu_ffmpeg PRIVATE "${FFMPEG_INC_DIR}")
    target_compile_definitions(antu_ffmpeg PRIVATE ANTU_HAS_FFMPEG=1)
    target_link_libraries(antu_ffmpeg
        avcodec
        avformat
        avutil
        swresample
        ${log-lib}
    )
else()
    message(STATUS "ANTU AUDIO: Prebuilt FFmpeg .so/headers missing for ABI=${ANDROID_ABI}; building honest ANTU_HAS_FFMPEG=0 JNI bridge")
    target_compile_definitions(antu_ffmpeg PRIVATE ANTU_HAS_FFMPEG=0)
    target_link_libraries(antu_ffmpeg
        ${log-lib}
    )
endif()

# Native Audiophile Decoder Bridges (libFLAC 1.5.0, libsndfile 1.2.2, WavPack 5.9.0, Monkey's Audio 13.72, libopenmpt 0.8.9)
set(ANTU_PREBUILT_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}")
set(ANTU_INC_DIR "${CMAKE_CURRENT_SOURCE_DIR}/include")

# 1. libFLAC Native
if(EXISTS "${ANTU_PREBUILT_DIR}/libFLAC.so" AND EXISTS "${ANTU_INC_DIR}/FLAC/stream_decoder.h")
    add_library(flac_prebuilt SHARED IMPORTED)
    set_target_properties(flac_prebuilt PROPERTIES IMPORTED_LOCATION "${ANTU_PREBUILT_DIR}/libFLAC.so")
    add_library(antu_flac SHARED FlacJni.cpp)
    target_include_directories(antu_flac PRIVATE "${ANTU_INC_DIR}")
    target_compile_options(antu_flac PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
    target_link_options(antu_flac PRIVATE ${ANTU_LINKER_FLAGS})
    target_link_libraries(antu_flac flac_prebuilt ${log-lib})
endif()

# 2. libsndfile Native (WAV, AIFF, CAF, FLAC, W64)
if(EXISTS "${ANTU_PREBUILT_DIR}/libsndfile.so" AND EXISTS "${ANTU_INC_DIR}/sndfile/sndfile.h")
    add_library(sndfile_prebuilt SHARED IMPORTED)
    set_target_properties(sndfile_prebuilt PROPERTIES IMPORTED_LOCATION "${ANTU_PREBUILT_DIR}/libsndfile.so")
    add_library(antu_sndfile SHARED SndfileJni.cpp)
    target_include_directories(antu_sndfile PRIVATE "${ANTU_INC_DIR}")
    target_compile_options(antu_sndfile PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
    target_link_options(antu_sndfile PRIVATE ${ANTU_LINKER_FLAGS})
    target_link_libraries(antu_sndfile sndfile_prebuilt ${log-lib})
endif()

# 3. WavPack Native (WV + DSD)
if(EXISTS "${ANTU_PREBUILT_DIR}/libwavpack.so" AND EXISTS "${ANTU_INC_DIR}/wavpack/wavpack.h")
    add_library(wavpack_prebuilt SHARED IMPORTED)
    set_target_properties(wavpack_prebuilt PROPERTIES IMPORTED_LOCATION "${ANTU_PREBUILT_DIR}/libwavpack.so")
    add_library(antu_wavpack SHARED WavpackJni.cpp)
    target_include_directories(antu_wavpack PRIVATE "${ANTU_INC_DIR}")
    target_compile_options(antu_wavpack PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
    target_link_options(antu_wavpack PRIVATE ${ANTU_LINKER_FLAGS})
    target_link_libraries(antu_wavpack wavpack_prebuilt ${log-lib})
endif()

# 4. Monkey's Audio Native (APE — 3-Clause BSD)
if(EXISTS "${ANTU_PREBUILT_DIR}/libMAC.so")
    add_library(mac_prebuilt SHARED IMPORTED)
    set_target_properties(mac_prebuilt PROPERTIES IMPORTED_LOCATION "${ANTU_PREBUILT_DIR}/libMAC.so")
    add_library(antu_ape SHARED ApeJni.cpp)
    target_compile_options(antu_ape PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
    target_link_options(antu_ape PRIVATE ${ANTU_LINKER_FLAGS})
    target_link_libraries(antu_ape mac_prebuilt ${log-lib})
endif()

# 5. libopenmpt Native (MOD, XM, S3M, IT, MPTM)
if(EXISTS "${ANTU_PREBUILT_DIR}/libopenmpt.so" AND EXISTS "${ANTU_INC_DIR}/libopenmpt/libopenmpt.h")
    add_library(openmpt_prebuilt SHARED IMPORTED)
    set_target_properties(openmpt_prebuilt PROPERTIES IMPORTED_LOCATION "${ANTU_PREBUILT_DIR}/libopenmpt.so")
    add_library(antu_openmpt SHARED OpenMptJni.cpp)
    target_include_directories(antu_openmpt PRIVATE "${ANTU_INC_DIR}")
    target_compile_options(antu_openmpt PRIVATE -O3 -Wall -Wextra -Wno-unused-parameter)
    target_link_options(antu_openmpt PRIVATE ${ANTU_LINKER_FLAGS})
    target_link_libraries(antu_openmpt openmpt_prebuilt ${log-lib})
endif()

