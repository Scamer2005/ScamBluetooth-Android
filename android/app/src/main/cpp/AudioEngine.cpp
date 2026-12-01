#include "AudioEngine.h"

#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <cstring>

#define LOG_TAG "ScamBluetoothAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace scambluetooth {

namespace {

inline double linearToDb(double value) noexcept {
    if (value <= 0.00003162277) {
        return -90.0;
    }
    const double db = 20.0 * std::log10(value);
    return std::max(-90.0, std::min(0.0, db));
}

inline int32_t mapAudioApi(oboe::AudioApi api) noexcept {
    switch (api) {
        case oboe::AudioApi::AAudio:
            return 1;
        case oboe::AudioApi::OpenSLES:
            return 2;
        default:
            return 0;
    }
}

}  // namespace

AudioEngine::~AudioEngine() {
    stop();
}

void AudioEngine::setInputGain(float gainLinear) noexcept {
    inputGain_.store(std::clamp(gainLinear, 0.0f, 2.0f), std::memory_order_relaxed);
}

void AudioEngine::setOutputGain(float gainLinear) noexcept {
    outputGain_.store(std::clamp(gainLinear, 0.0f, 2.0f), std::memory_order_relaxed);
}

void AudioEngine::resetResamplerState() noexcept {
    resamplePhase_ = 0.0;
    currSampleL_ = 0.0f;
    currSampleR_ = 0.0f;
    nextSampleL_ = 0.0f;
    nextSampleR_ = 0.0f;
    resamplerPrimed_ = false;
}

bool AudioEngine::start(
    int32_t topologyOrdinal,
    int32_t inputDeviceId,
    int32_t outputDeviceId,
    int32_t requestedSampleRate,
    int32_t burstMultiplier,
    bool preferExclusive,
    bool useVoiceCommunication
) {
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    stopInternal();

    topology_ = static_cast<EngineTopology>(std::clamp(topologyOrdinal, 0, 3));
    burstMultiplier_.store(std::clamp(burstMultiplier, 2, 32), std::memory_order_relaxed);
    streamError_.store(false, std::memory_order_relaxed);
    errorCode_.store(0, std::memory_order_relaxed);
    xrunCount_.store(0, std::memory_order_relaxed);
    inputRmsDb_.store(-90.0, std::memory_order_relaxed);
    inputPeakDb_.store(-90.0, std::memory_order_relaxed);
    outputRmsDb_.store(-90.0, std::memory_order_relaxed);
    outputPeakDb_.store(-90.0, std::memory_order_relaxed);
    latencyMs_.store(0.0, std::memory_order_relaxed);
    isLatencyMeasured_.store(false, std::memory_order_relaxed);
    resetResamplerState();

    ringBuffer_.configure(32768, 2);

    const bool needInputStream =
        topology_ == EngineTopology::HARDWARE_TO_HARDWARE ||
        topology_ == EngineTopology::HARDWARE_TO_BRIDGE;

    const bool needOutputStream =
        topology_ == EngineTopology::HARDWARE_TO_HARDWARE ||
        topology_ == EngineTopology::BRIDGE_TO_HARDWARE;

    if (needOutputStream) {
        outputCallback_ = std::make_shared<OutputCallback>(this);
        outputErrorCallback_ = std::make_shared<ErrorCallback>(this, false);

        oboe::AudioStreamBuilder outBuilder;
        outBuilder.setDirection(oboe::Direction::Output)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(preferExclusive ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
            ->setUsage(useVoiceCommunication ? oboe::Usage::VoiceCommunication : oboe::Usage::Media)
            ->setContentType(useVoiceCommunication ? oboe::ContentType::Speech : oboe::ContentType::Music)
            ->setFormat(oboe::AudioFormat::Float)
            ->setChannelCount(oboe::ChannelCount::Stereo)
            ->setDataCallback(outputCallback_)
            ->setErrorCallback(outputErrorCallback_);

        if (requestedSampleRate > 0) {
            outBuilder.setSampleRate(requestedSampleRate);
        }
        if (outputDeviceId > 0) {
            outBuilder.setDeviceId(outputDeviceId);
        }

        oboe::Result outRes = outBuilder.openStream(outputStream_);
        if (outRes != oboe::Result::OK && preferExclusive) {
            LOGW("Exclusive output failed (%s), falling back to Shared", oboe::convertToText(outRes));
            outBuilder.setSharingMode(oboe::SharingMode::Shared);
            outRes = outBuilder.openStream(outputStream_);
        }
        if (outRes != oboe::Result::OK && requestedSampleRate > 0) {
            LOGW("Requested output sample rate %d failed (%s), falling back to hardware default", requestedSampleRate, oboe::convertToText(outRes));
            outBuilder.setSampleRate(oboe::kUnspecified);
            outRes = outBuilder.openStream(outputStream_);
        }
        if (outRes != oboe::Result::OK || !outputStream_) {
            LOGE("Failed to open output stream: %s", oboe::convertToText(outRes));
            errorCode_.store(static_cast<int32_t>(outRes), std::memory_order_relaxed);
            streamError_.store(true, std::memory_order_relaxed);
            return false;
        }

        const int32_t outBurst = std::max(32, outputStream_->getFramesPerBurst());
        const int32_t desiredBuffer = outBurst * burstMultiplier_.load(std::memory_order_relaxed);
        outputStream_->setBufferSizeInFrames(
            std::min(desiredBuffer, outputStream_->getBufferCapacityInFrames())
        );

        outputSampleRate_.store(outputStream_->getSampleRate(), std::memory_order_relaxed);
        outputChannels_.store(outputStream_->getChannelCount(), std::memory_order_relaxed);
        targetBufferFrames_.store(desiredBuffer, std::memory_order_relaxed);
        audioApiCode_.store(
            topology_ == EngineTopology::HARDWARE_TO_HARDWARE
                ? mapAudioApi(outputStream_->getAudioApi())
                : 3,
            std::memory_order_relaxed
        );
    } else {
        const int32_t fallbackRate = requestedSampleRate > 0 ? requestedSampleRate : 48000;
        outputSampleRate_.store(fallbackRate, std::memory_order_relaxed);
        outputChannels_.store(2, std::memory_order_relaxed);
        targetBufferFrames_.store(256 * burstMultiplier_.load(std::memory_order_relaxed), std::memory_order_relaxed);
    }

    if (needInputStream) {
        inputCallback_ = std::make_shared<InputCallback>(this);
        inputErrorCallback_ = std::make_shared<ErrorCallback>(this, true);

        oboe::AudioStreamBuilder inBuilder;
        inBuilder.setDirection(oboe::Direction::Input)
            ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
            ->setSharingMode(preferExclusive ? oboe::SharingMode::Exclusive : oboe::SharingMode::Shared)
            ->setInputPreset(useVoiceCommunication ? oboe::InputPreset::VoiceCommunication : oboe::InputPreset::Generic)
            ->setFormat(oboe::AudioFormat::Float)
            ->setDataCallback(inputCallback_)
            ->setErrorCallback(inputErrorCallback_);

        const int32_t targetInRate = requestedSampleRate > 0
            ? requestedSampleRate
            : outputSampleRate_.load(std::memory_order_relaxed);
        inBuilder.setSampleRate(targetInRate);

        if (inputDeviceId > 0) {
            inBuilder.setDeviceId(inputDeviceId);
        }

        oboe::Result inRes = inBuilder.openStream(inputStream_);
        if (inRes != oboe::Result::OK && preferExclusive) {
            LOGW("Exclusive input failed (%s), falling back to Shared", oboe::convertToText(inRes));
            inBuilder.setSharingMode(oboe::SharingMode::Shared);
            inRes = inBuilder.openStream(inputStream_);
        }
        if (inRes != oboe::Result::OK) {
            inBuilder.setSampleRate(oboe::kUnspecified);
            inRes = inBuilder.openStream(inputStream_);
        }
        if (inRes != oboe::Result::OK || !inputStream_) {
            LOGE("Failed to open input stream: %s", oboe::convertToText(inRes));
            stopInternal();
            errorCode_.store(static_cast<int32_t>(inRes), std::memory_order_relaxed);
            streamError_.store(true, std::memory_order_relaxed);
            return false;
        }

        inputSampleRate_.store(inputStream_->getSampleRate(), std::memory_order_relaxed);
        inputChannels_.store(inputStream_->getChannelCount(), std::memory_order_relaxed);
        if (!needOutputStream) {
            audioApiCode_.store(3, std::memory_order_relaxed);
        }
    } else {
        const int32_t fallbackRate = requestedSampleRate > 0 ? requestedSampleRate : 48000;
        inputSampleRate_.store(fallbackRate, std::memory_order_relaxed);
        inputChannels_.store(2, std::memory_order_relaxed);
        if (!needOutputStream) {
            audioApiCode_.store(3, std::memory_order_relaxed);
        }
    }

    isRunning_.store(true, std::memory_order_release);

    if (inputStream_) {
        const oboe::Result r = inputStream_->requestStart();
        if (r != oboe::Result::OK) {
            LOGE("Input requestStart failed: %s", oboe::convertToText(r));
            stopInternal();
            errorCode_.store(static_cast<int32_t>(r), std::memory_order_relaxed);
            streamError_.store(true, std::memory_order_relaxed);
            return false;
        }
    }
    if (outputStream_) {
        const oboe::Result r = outputStream_->requestStart();
        if (r != oboe::Result::OK) {
            LOGE("Output requestStart failed: %s", oboe::convertToText(r));
            stopInternal();
            errorCode_.store(static_cast<int32_t>(r), std::memory_order_relaxed);
            streamError_.store(true, std::memory_order_relaxed);
            return false;
        }
    }

    updateLatencyMetrics();
    return true;
}

void AudioEngine::stop() {
    std::lock_guard<std::mutex> lock(lifecycleMutex_);
    stopInternal();
}

void AudioEngine::stopInternal() {
    isRunning_.store(false, std::memory_order_release);

    if (inputStream_) {
        inputStream_->requestStop();
        inputStream_->close();
        inputStream_.reset();
    }
    if (outputStream_) {
        outputStream_->requestStop();
        outputStream_->close();
        outputStream_.reset();
    }
    inputCallback_.reset();
    outputCallback_.reset();
    inputErrorCallback_.reset();
    outputErrorCallback_.reset();
    ringBuffer_.clear();
    resetResamplerState();
}

oboe::DataCallbackResult AudioEngine::InputCallback::onAudioReady(
    oboe::AudioStream* stream,
    void* audioData,
    int32_t numFrames
) {
    if (!owner_->isRunning_.load(std::memory_order_acquire)) {
        return oboe::DataCallbackResult::Stop;
    }
    owner_->handleInputFrames(
        static_cast<const float*>(audioData),
        numFrames,
        stream->getChannelCount(),
        stream->getSampleRate()
    );
    return oboe::DataCallbackResult::Continue;
}

oboe::DataCallbackResult AudioEngine::OutputCallback::onAudioReady(
    oboe::AudioStream* stream,
    void* audioData,
    int32_t numFrames
) {
    if (!owner_->isRunning_.load(std::memory_order_acquire)) {
        std::memset(audioData, 0, static_cast<size_t>(numFrames) * stream->getChannelCount() * sizeof(float));
        return oboe::DataCallbackResult::Stop;
    }
    owner_->handleOutputFrames(
        static_cast<float*>(audioData),
        numFrames,
        stream->getChannelCount(),
        stream->getSampleRate()
    );
    return oboe::DataCallbackResult::Continue;
}

bool AudioEngine::ErrorCallback::onError(oboe::AudioStream*, oboe::Result error) {
    LOGW("Stream error (%s): %s", isInput_ ? "input" : "output", oboe::convertToText(error));
    return false;
}

void AudioEngine::ErrorCallback::onErrorAfterClose(oboe::AudioStream*, oboe::Result error) {
    LOGE("Stream disconnected (%s): %s", isInput_ ? "input" : "output", oboe::convertToText(error));
    owner_->errorCode_.store(static_cast<int32_t>(error), std::memory_order_relaxed);
    owner_->streamError_.store(true, std::memory_order_release);
    owner_->isRunning_.store(false, std::memory_order_release);
}

void AudioEngine::handleInputFrames(
    const float* data,
    int32_t numFrames,
    int32_t channels,
    int32_t sampleRate
) {
    if (numFrames <= 0 || !data || channels <= 0) return;
    inputSampleRate_.store(sampleRate, std::memory_order_relaxed);
    inputChannels_.store(channels, std::memory_order_relaxed);

    const float gain = inputGain_.load(std::memory_order_relaxed);
    int32_t offset = 0;
    while (offset < numFrames) {
        const int32_t chunk = std::min(numFrames - offset, kMaxScratchFrames);
        for (int32_t i = 0; i < chunk; ++i) {
            if (channels == 1) {
                const float s = std::clamp(data[offset + i] * gain, -1.0f, 1.0f);
                inputScratch_[i * 2] = s;
                inputScratch_[i * 2 + 1] = s;
            } else {
                const float l = std::clamp(data[(offset + i) * channels] * gain, -1.0f, 1.0f);
                const float r = std::clamp(data[(offset + i) * channels + 1] * gain, -1.0f, 1.0f);
                inputScratch_[i * 2] = l;
                inputScratch_[i * 2 + 1] = r;
            }
        }
        updateMeters(inputScratch_, chunk, 2, true);

        const size_t written = ringBuffer_.write(inputScratch_, static_cast<size_t>(chunk));
        if (written < static_cast<size_t>(chunk)) {
            xrunCount_.fetch_add(1, std::memory_order_relaxed);
        }
        offset += chunk;
    }

    const size_t maxAllowed = static_cast<size_t>(
        std::max(1024, targetBufferFrames_.load(std::memory_order_relaxed) * 4)
    );
    const size_t avail = ringBuffer_.availableReadFrames();
    if (avail > maxAllowed) {
        ringBuffer_.discardFrames(avail - (maxAllowed / 2));
    }
}

void AudioEngine::handleOutputFrames(
    float* data,
    int32_t numFrames,
    int32_t channels,
    int32_t sampleRate
) {
    if (numFrames <= 0 || !data || channels <= 0) return;
    outputSampleRate_.store(sampleRate, std::memory_order_relaxed);
    outputChannels_.store(channels, std::memory_order_relaxed);

    const int32_t inRate = std::max(8000, inputSampleRate_.load(std::memory_order_relaxed));
    const float gain = outputGain_.load(std::memory_order_relaxed);

    if (inRate == sampleRate) {
        int32_t offset = 0;
        bool hadUnderrun = false;
        while (offset < numFrames) {
            const int32_t chunk = std::min(numFrames - offset, kMaxScratchFrames);
            const size_t readCount = ringBuffer_.read(outputScratch_, static_cast<size_t>(chunk));
            if (readCount < static_cast<size_t>(chunk)) {
                std::memset(
                    outputScratch_ + readCount * 2,
                    0,
                    (static_cast<size_t>(chunk) - readCount) * 2 * sizeof(float)
                );
                if (readCount == 0) {
                    hadUnderrun = true;
                }
            }

            for (int32_t i = 0; i < chunk; ++i) {
                const float l = std::clamp(outputScratch_[i * 2] * gain, -1.0f, 1.0f);
                const float r = std::clamp(outputScratch_[i * 2 + 1] * gain, -1.0f, 1.0f);
                outputScratch_[i * 2] = l;
                outputScratch_[i * 2 + 1] = r;
                if (channels == 1) {
                    data[offset + i] = 0.5f * (l + r);
                } else {
                    data[(offset + i) * channels] = l;
                    data[(offset + i) * channels + 1] = r;
                    for (int32_t c = 2; c < channels; ++c) {
                        data[(offset + i) * channels + c] = 0.0f;
                    }
                }
            }
            updateMeters(outputScratch_, chunk, 2, false);
            offset += chunk;
        }
        if (hadUnderrun) {
            xrunCount_.fetch_add(1, std::memory_order_relaxed);
        }
    } else {
        // Linear interpolation resampler to avoid stair-step aliasing across differing sample rates
        if (!resamplerPrimed_) {
            float firstFrame[2] = {0.0f, 0.0f};
            float secondFrame[2] = {0.0f, 0.0f};
            if (ringBuffer_.read(firstFrame, 1) == 1) {
                currSampleL_ = firstFrame[0];
                currSampleR_ = firstFrame[1];
                if (ringBuffer_.read(secondFrame, 1) == 1) {
                    nextSampleL_ = secondFrame[0];
                    nextSampleR_ = secondFrame[1];
                } else {
                    nextSampleL_ = currSampleL_;
                    nextSampleR_ = currSampleR_;
                }
                resamplerPrimed_ = true;
            }
        }

        const double ratio = static_cast<double>(inRate) / static_cast<double>(sampleRate);
        int32_t offset = 0;
        bool hadUnderrun = false;
        while (offset < numFrames) {
            const int32_t chunk = std::min(numFrames - offset, kMaxScratchFrames);
            for (int32_t i = 0; i < chunk; ++i) {
                while (resamplePhase_ >= 1.0) {
                    currSampleL_ = nextSampleL_;
                    currSampleR_ = nextSampleR_;
                    float frame[2] = {0.0f, 0.0f};
                    if (ringBuffer_.read(frame, 1) == 1) {
                        nextSampleL_ = frame[0];
                        nextSampleR_ = frame[1];
                    } else {
                        nextSampleL_ = 0.0f;
                        nextSampleR_ = 0.0f;
                        hadUnderrun = true;
                    }
                    resamplePhase_ -= 1.0;
                }
                const float frac = static_cast<float>(std::clamp(resamplePhase_, 0.0, 1.0));
                const float interpL = currSampleL_ + frac * (nextSampleL_ - currSampleL_);
                const float interpR = currSampleR_ + frac * (nextSampleR_ - currSampleR_);
                const float l = std::clamp(interpL * gain, -1.0f, 1.0f);
                const float r = std::clamp(interpR * gain, -1.0f, 1.0f);
                outputScratch_[i * 2] = l;
                outputScratch_[i * 2 + 1] = r;

                if (channels == 1) {
                    data[offset + i] = 0.5f * (l + r);
                } else {
                    data[(offset + i) * channels] = l;
                    data[(offset + i) * channels + 1] = r;
                    for (int32_t c = 2; c < channels; ++c) {
                        data[(offset + i) * channels + c] = 0.0f;
                    }
                }
                resamplePhase_ += ratio;
            }
            updateMeters(outputScratch_, chunk, 2, false);
            offset += chunk;
        }
        if (hadUnderrun) {
            xrunCount_.fetch_add(1, std::memory_order_relaxed);
        }
    }

    updateLatencyMetrics();
}

void AudioEngine::updateMeters(
    const float* data,
    int32_t numFrames,
    int32_t channels,
    bool isInput
) noexcept {
    if (numFrames <= 0) return;
    double sumSq = 0.0;
    float peak = 0.0f;
    const int32_t totalSamples = numFrames * channels;
    for (int32_t i = 0; i < totalSamples; ++i) {
        const float s = std::fabs(data[i]);
        sumSq += static_cast<double>(s) * static_cast<double>(s);
        if (s > peak) peak = s;
    }
    const double rms = std::sqrt(sumSq / static_cast<double>(totalSamples));
    const double rmsDb = linearToDb(rms);
    const double peakDb = linearToDb(static_cast<double>(peak));

    if (isInput) {
        inputRmsDb_.store(rmsDb, std::memory_order_relaxed);
        inputPeakDb_.store(peakDb, std::memory_order_relaxed);
    } else {
        outputRmsDb_.store(rmsDb, std::memory_order_relaxed);
        outputPeakDb_.store(peakDb, std::memory_order_relaxed);
    }
}

void AudioEngine::updateLatencyMetrics() noexcept {
    const int32_t rate = std::max(8000, outputSampleRate_.load(std::memory_order_relaxed));
    const double ringMs =
        (static_cast<double>(ringBuffer_.availableReadFrames()) * 1000.0) / static_cast<double>(rate);

    if (topology_ == EngineTopology::HARDWARE_TO_HARDWARE && inputStream_ && outputStream_) {
        const auto inLat = inputStream_->calculateLatencyMillis();
        const auto outLat = outputStream_->calculateLatencyMillis();
        const bool bothAAudio =
            inputStream_->getAudioApi() == oboe::AudioApi::AAudio &&
            outputStream_->getAudioApi() == oboe::AudioApi::AAudio;

        if (bothAAudio && inLat && outLat && inLat.value() > 0.0 && outLat.value() > 0.0) {
            latencyMs_.store(inLat.value() + outLat.value() + ringMs, std::memory_order_relaxed);
            isLatencyMeasured_.store(true, std::memory_order_relaxed);
            return;
        }
    }

    double estHwMs = 0.0;
    if (outputStream_) {
        const auto outLat = outputStream_->calculateLatencyMillis();
        estHwMs += (outLat && outLat.value() > 0.0)
            ? outLat.value()
            : (static_cast<double>(targetBufferFrames_.load(std::memory_order_relaxed)) * 1000.0) / static_cast<double>(rate);
    }
    if (inputStream_) {
        const auto inLat = inputStream_->calculateLatencyMillis();
        estHwMs += (inLat && inLat.value() > 0.0)
            ? inLat.value()
            : (static_cast<double>(targetBufferFrames_.load(std::memory_order_relaxed)) * 1000.0) / static_cast<double>(rate);
    }
    if (topology_ != EngineTopology::HARDWARE_TO_HARDWARE) {
        // Conservative RFCOMM SPP packet + OS Bluetooth stack buffer estimate (~25 ms)
        estHwMs += 25.0;
    }

    latencyMs_.store(estHwMs + ringMs, std::memory_order_relaxed);
    isLatencyMeasured_.store(false, std::memory_order_relaxed);
}

int32_t AudioEngine::pushExternalInputPcm16(
    const int16_t* pcmData,
    int32_t frameCount,
    int32_t channels,
    int32_t sourceSampleRate
) {
    if (!isRunning_.load(std::memory_order_acquire) || !pcmData || frameCount <= 0 || channels <= 0) {
        return 0;
    }
    inputSampleRate_.store(sourceSampleRate, std::memory_order_relaxed);
    inputChannels_.store(channels, std::memory_order_relaxed);

    const float gain = inputGain_.load(std::memory_order_relaxed);
    constexpr float kInv32768 = 1.0f / 32768.0f;
    int32_t offset = 0;
    int32_t totalWritten = 0;

    while (offset < frameCount) {
        const int32_t chunk = std::min(frameCount - offset, kMaxScratchFrames);
        for (int32_t i = 0; i < chunk; ++i) {
            if (channels == 1) {
                const float s = std::clamp(pcmData[offset + i] * kInv32768 * gain, -1.0f, 1.0f);
                bridgeScratch_[i * 2] = s;
                bridgeScratch_[i * 2 + 1] = s;
            } else {
                const float l = std::clamp(pcmData[(offset + i) * channels] * kInv32768 * gain, -1.0f, 1.0f);
                const float r = std::clamp(pcmData[(offset + i) * channels + 1] * kInv32768 * gain, -1.0f, 1.0f);
                bridgeScratch_[i * 2] = l;
                bridgeScratch_[i * 2 + 1] = r;
            }
        }
        updateMeters(bridgeScratch_, chunk, 2, true);
        totalWritten += static_cast<int32_t>(ringBuffer_.write(bridgeScratch_, static_cast<size_t>(chunk)));
        offset += chunk;
    }

    const size_t maxAllowed = static_cast<size_t>(
        std::max(2048, targetBufferFrames_.load(std::memory_order_relaxed) * 6)
    );
    const size_t avail = ringBuffer_.availableReadFrames();
    if (avail > maxAllowed) {
        ringBuffer_.discardFrames(avail - (maxAllowed / 2));
    }

    updateLatencyMetrics();
    return totalWritten;
}

int32_t AudioEngine::pullExternalOutputPcm16(
    int16_t* outPcmData,
    int32_t maxFrames,
    int32_t targetChannels,
    int32_t targetSampleRate
) {
    if (!isRunning_.load(std::memory_order_acquire) || !outPcmData || maxFrames <= 0 || targetChannels <= 0) {
        return 0;
    }
    outputSampleRate_.store(targetSampleRate, std::memory_order_relaxed);
    outputChannels_.store(targetChannels, std::memory_order_relaxed);

    const float gain = outputGain_.load(std::memory_order_relaxed);
    const int32_t chunk = std::min(maxFrames, kMaxScratchFrames);
    const size_t readFrames = ringBuffer_.read(bridgeScratch_, static_cast<size_t>(chunk));
    if (readFrames == 0) {
        return 0;
    }

    for (size_t i = 0; i < readFrames; ++i) {
        const float l = std::clamp(bridgeScratch_[i * 2] * gain, -1.0f, 1.0f);
        const float r = std::clamp(bridgeScratch_[i * 2 + 1] * gain, -1.0f, 1.0f);
        bridgeScratch_[i * 2] = l;
        bridgeScratch_[i * 2 + 1] = r;
        if (targetChannels == 1) {
            const float mono = 0.5f * (l + r);
            outPcmData[i] = static_cast<int16_t>(std::clamp(mono * 32767.0f, -32768.0f, 32767.0f));
        } else {
            outPcmData[i * 2] = static_cast<int16_t>(std::clamp(l * 32767.0f, -32768.0f, 32767.0f));
            outPcmData[i * 2 + 1] = static_cast<int16_t>(std::clamp(r * 32767.0f, -32768.0f, 32767.0f));
        }
    }

    updateMeters(bridgeScratch_, static_cast<int32_t>(readFrames), 2, false);
    updateLatencyMetrics();
    return static_cast<int32_t>(readFrames);
}

TelemetrySnapshot AudioEngine::getTelemetry() {
    TelemetrySnapshot snap;
    snap.isRunning = isRunning_.load(std::memory_order_acquire);
    snap.streamError = streamError_.load(std::memory_order_acquire);
    snap.errorCode = errorCode_.load(std::memory_order_relaxed);
    snap.inputRmsDb = inputRmsDb_.load(std::memory_order_relaxed);
    snap.inputPeakDb = inputPeakDb_.load(std::memory_order_relaxed);
    snap.outputRmsDb = outputRmsDb_.load(std::memory_order_relaxed);
    snap.outputPeakDb = outputPeakDb_.load(std::memory_order_relaxed);
    snap.latencyMs = latencyMs_.load(std::memory_order_relaxed);
    snap.isLatencyMeasured = isLatencyMeasured_.load(std::memory_order_relaxed);
    snap.xrunCount = xrunCount_.load(std::memory_order_relaxed);
    snap.actualSampleRate = outputSampleRate_.load(std::memory_order_relaxed);
    snap.inputChannels = inputChannels_.load(std::memory_order_relaxed);
    snap.outputChannels = outputChannels_.load(std::memory_order_relaxed);
    snap.bufferFrames = targetBufferFrames_.load(std::memory_order_relaxed);
    snap.audioApiCode = audioApiCode_.load(std::memory_order_relaxed);
    return snap;
}

}  // namespace scambluetooth
