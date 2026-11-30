#pragma once

#include <atomic>
#include <algorithm>
#include <cstring>
#include <vector>

namespace scambluetooth {

class LockFreeRingBuffer {
public:
    explicit LockFreeRingBuffer(size_t frameCapacity = 16384, int channels = 2) {
        configure(frameCapacity, channels);
    }

    void configure(size_t minFrameCapacity, int channels) {
        channels_ = std::max(1, std::min(channels, 2));
        size_t cap = 1024;
        while (cap < minFrameCapacity) {
            cap <<= 1;
        }
        capacityFrames_ = cap;
        mask_ = cap - 1;
        storage_.assign(capacityFrames_ * static_cast<size_t>(channels_), 0.0f);
        writeFrame_.store(0, std::memory_order_relaxed);
        readFrame_.store(0, std::memory_order_relaxed);
    }

    void clear() {
        writeFrame_.store(0, std::memory_order_release);
        readFrame_.store(0, std::memory_order_release);
    }

    int channels() const noexcept { return channels_; }
    size_t capacityFrames() const noexcept { return capacityFrames_; }

    size_t availableReadFrames() const noexcept {
        const size_t w = writeFrame_.load(std::memory_order_acquire);
        const size_t r = readFrame_.load(std::memory_order_relaxed);
        return w - r;
    }

    size_t availableWriteFrames() const noexcept {
        const size_t w = writeFrame_.load(std::memory_order_relaxed);
        const size_t r = readFrame_.load(std::memory_order_acquire);
        return capacityFrames_ - (w - r);
    }

    size_t write(const float* src, size_t frameCount) noexcept {
        const size_t w = writeFrame_.load(std::memory_order_relaxed);
        const size_t r = readFrame_.load(std::memory_order_acquire);
        const size_t freeFrames = capacityFrames_ - (w - r);
        const size_t toWrite = std::min(frameCount, freeFrames);
        if (toWrite == 0) {
            return 0;
        }

        const size_t ch = static_cast<size_t>(channels_);
        const size_t startIdx = w & mask_;
        const size_t firstPart = std::min(toWrite, capacityFrames_ - startIdx);
        std::memcpy(&storage_[startIdx * ch], src, firstPart * ch * sizeof(float));

        const size_t secondPart = toWrite - firstPart;
        if (secondPart > 0) {
            std::memcpy(&storage_[0], src + firstPart * ch, secondPart * ch * sizeof(float));
        }

        writeFrame_.store(w + toWrite, std::memory_order_release);
        return toWrite;
    }

    size_t read(float* dst, size_t frameCount) noexcept {
        const size_t w = writeFrame_.load(std::memory_order_acquire);
        const size_t r = readFrame_.load(std::memory_order_relaxed);
        const size_t avail = w - r;
        const size_t toRead = std::min(frameCount, avail);
        if (toRead == 0) {
            return 0;
        }

        const size_t ch = static_cast<size_t>(channels_);
        const size_t startIdx = r & mask_;
        const size_t firstPart = std::min(toRead, capacityFrames_ - startIdx);
        std::memcpy(dst, &storage_[startIdx * ch], firstPart * ch * sizeof(float));

        const size_t secondPart = toRead - firstPart;
        if (secondPart > 0) {
            std::memcpy(dst + firstPart * ch, &storage_[0], secondPart * ch * sizeof(float));
        }

        readFrame_.store(r + toRead, std::memory_order_release);
        return toRead;
    }

    void discardFrames(size_t frameCount) noexcept {
        const size_t w = writeFrame_.load(std::memory_order_acquire);
        const size_t r = readFrame_.load(std::memory_order_relaxed);
        const size_t avail = w - r;
        const size_t toSkip = std::min(frameCount, avail);
        readFrame_.store(r + toSkip, std::memory_order_release);
    }

private:
    std::vector<float> storage_;
    size_t capacityFrames_ = 16384;
    size_t mask_ = 16383;
    int channels_ = 2;
    alignas(64) std::atomic<size_t> writeFrame_{0};
    alignas(64) std::atomic<size_t> readFrame_{0};
};

}  // namespace scambluetooth
