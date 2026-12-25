#pragma once

#include <atomic>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <vector>

/**
 * Wait-free Single-Producer Single-Consumer (SPSC) ring buffer for interleaved stereo Float32 PCM.
 * Real-time safe on the audio callback thread: zero mutexes, zero allocations, zero syscalls.
 */
class SpscRingBuffer {
public:
    explicit SpscRingBuffer(size_t capacityFrames = 65536) {
        size_t pow2 = 1;
        while (pow2 < capacityFrames) pow2 <<= 1;
        mCapacityFrames = pow2;
        mMask = pow2 - 1;
        mData.assign(mCapacityFrames * 2, 0.0f);
    }

    size_t capacityFrames() const noexcept { return mCapacityFrames; }

    size_t availableReadFrames() const noexcept {
        const uint64_t w = mWritePos.load(std::memory_order_acquire);
        const uint64_t r = mReadPos.load(std::memory_order_relaxed);
        return static_cast<size_t>(w - r);
    }

    size_t availableWriteFrames() const noexcept {
        const uint64_t w = mWritePos.load(std::memory_order_relaxed);
        const uint64_t r = mReadPos.load(std::memory_order_acquire);
        const uint64_t used = w - r;
        return (used >= mCapacityFrames) ? 0 : static_cast<size_t>(mCapacityFrames - used);
    }

    /** Producer thread: writes up to [frameCount] interleaved stereo float frames. */
    size_t write(const float* stereoSrc, size_t frameCount) noexcept {
        if (!stereoSrc || frameCount == 0) return 0;
        const uint64_t w = mWritePos.load(std::memory_order_relaxed);
        const uint64_t r = mReadPos.load(std::memory_order_acquire);
        const size_t freeFrames = (w - r >= mCapacityFrames) ? 0 : static_cast<size_t>(mCapacityFrames - (w - r));
        const size_t toWrite = std::min(frameCount, freeFrames);
        if (toWrite == 0) return 0;

        const size_t startFrame = static_cast<size_t>(w & mMask);
        const size_t firstPart = std::min(toWrite, mCapacityFrames - startFrame);
        std::memcpy(&mData[startFrame * 2], stereoSrc, firstPart * 2 * sizeof(float));

        const size_t secondPart = toWrite - firstPart;
        if (secondPart > 0) {
            std::memcpy(&mData[0], stereoSrc + firstPart * 2, secondPart * 2 * sizeof(float));
        }

        mWritePos.store(w + toWrite, std::memory_order_release);
        return toWrite;
    }

    /** Consumer (real-time audio callback): reads up to [frameCount] interleaved stereo float frames. */
    size_t read(float* stereoDst, size_t frameCount) noexcept {
        if (!stereoDst || frameCount == 0) return 0;
        const uint64_t r = mReadPos.load(std::memory_order_relaxed);
        const uint64_t w = mWritePos.load(std::memory_order_acquire);
        const size_t avail = static_cast<size_t>(w - r);
        const size_t toRead = std::min(frameCount, avail);
        if (toRead == 0) return 0;

        const size_t startFrame = static_cast<size_t>(r & mMask);
        const size_t firstPart = std::min(toRead, mCapacityFrames - startFrame);
        std::memcpy(stereoDst, &mData[startFrame * 2], firstPart * 2 * sizeof(float));

        const size_t secondPart = toRead - firstPart;
        if (secondPart > 0) {
            std::memcpy(stereoDst + firstPart * 2, &mData[0], secondPart * 2 * sizeof(float));
        }

        mReadPos.store(r + toRead, std::memory_order_release);
        return toRead;
    }

    /** Resets queue safely from control thread when stream is stopped/paused or flush requested. */
    void clear() noexcept {
        const uint64_t w = mWritePos.load(std::memory_order_acquire);
        mReadPos.store(w, std::memory_order_release);
    }

    void resetAll() noexcept {
        mReadPos.store(0, std::memory_order_relaxed);
        mWritePos.store(0, std::memory_order_release);
    }

private:
    size_t mCapacityFrames = 0;
    size_t mMask = 0;
    std::vector<float> mData;
    alignas(64) std::atomic<uint64_t> mWritePos{0};
    alignas(64) std::atomic<uint64_t> mReadPos{0};
};
