#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <oboe/Oboe.h>
#include "LockFreeRingBuffer.h"

namespace scambluetooth {

enum class EngineTopology : int32_t {
    HARDWARE_TO_HARDWARE = 0,
    BRIDGE_TO_HARDWARE = 1,
    HARDWARE_TO_BRIDGE = 2,
    BRIDGE_TO_BRIDGE = 3
};

struct TelemetrySnapshot {
    bool isRunning = false;
    bool streamError = false;
    int32_t errorCode = 0;
    double inputRmsDb = -90.0;
    double inputPeakDb = -90.0;
    double outputRmsDb = -90.0;
    double outputPeakDb = -90.0;
    double latencyMs = 0.0;
    bool isLatencyMeasured = false;
    int64_t xrunCount = 0;
    int32_t actualSampleRate = 48000;
    int32_t inputChannels = 1;
    int32_t outputChannels = 2;
    int32_t bufferFrames = 0;
    int32_t audioApiCode = 0;
};

class AudioEngine {
public:
    AudioEngine() = default;
    ~AudioEngine();

    bool start(
        int32_t topologyOrdinal,
        int32_t inputDeviceId,
        int32_t outputDeviceId,
        int32_t requestedSampleRate,
        int32_t burstMultiplier,
        bool preferExclusive,
        bool useVoiceCommunication
    );

    void stop();

    int32_t pushExternalInputPcm16(
        const int16_t* pcmData,
        int32_t frameCount,
        int32_t channels,
        int32_t sourceSampleRate
    );

    int32_t pullExternalOutputPcm16(
        int16_t* outPcmData,
        int32_t maxFrames,
        int32_t targetChannels,
        int32_t targetSampleRate
    );

    TelemetrySnapshot getTelemetry();

    void setInputGain(float gainLinear) noexcept;
    void setOutputGain(float gainLinear) noexcept;

private:
    class InputCallback : public oboe::AudioStreamDataCallback {
    public:
        explicit InputCallback(AudioEngine* owner) : owner_(owner) {}
        oboe::DataCallbackResult onAudioReady(
            oboe::AudioStream* stream,
            void* audioData,
            int32_t numFrames
        ) override;
    private:
        AudioEngine* owner_;
    };

    class OutputCallback : public oboe::AudioStreamDataCallback {
    public:
        explicit OutputCallback(AudioEngine* owner) : owner_(owner) {}
        oboe::DataCallbackResult onAudioReady(
            oboe::AudioStream* stream,
            void* audioData,
            int32_t numFrames
        ) override;
    private:
        AudioEngine* owner_;
    };

    class ErrorCallback : public oboe::AudioStreamErrorCallback {
    public:
        explicit ErrorCallback(AudioEngine* owner, bool isInput)
            : owner_(owner), isInput_(isInput) {}
        bool onError(oboe::AudioStream* stream, oboe::Result error) override;
        void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;
    private:
        AudioEngine* owner_;
        bool isInput_;
    };

    void stopInternal();
    void handleInputFrames(const float* data, int32_t numFrames, int32_t channels, int32_t sampleRate);
    void handleOutputFrames(float* data, int32_t numFrames, int32_t channels, int32_t sampleRate);
    void updateMeters(const float* data, int32_t numFrames, int32_t channels, bool isInput) noexcept;
    void updateLatencyMetrics() noexcept;
    void resetResamplerState() noexcept;

    std::mutex lifecycleMutex_;
    std::shared_ptr<oboe::AudioStream> inputStream_;
    std::shared_ptr<oboe::AudioStream> outputStream_;
    std::shared_ptr<InputCallback> inputCallback_;
    std::shared_ptr<OutputCallback> outputCallback_;
    std::shared_ptr<ErrorCallback> inputErrorCallback_;
    std::shared_ptr<ErrorCallback> outputErrorCallback_;

    static constexpr int32_t kMaxScratchFrames = 4096;
    float inputScratch_[kMaxScratchFrames * 2]{};
    float outputScratch_[kMaxScratchFrames * 2]{};
    float bridgeScratch_[kMaxScratchFrames * 2]{};

    LockFreeRingBuffer ringBuffer_{32768, 2};

    std::atomic<bool> isRunning_{false};
    std::atomic<bool> streamError_{false};
    std::atomic<int32_t> errorCode_{0};

    EngineTopology topology_ = EngineTopology::HARDWARE_TO_HARDWARE;
    std::atomic<int32_t> inputSampleRate_{48000};
    std::atomic<int32_t> outputSampleRate_{48000};
    std::atomic<int32_t> inputChannels_{1};
    std::atomic<int32_t> outputChannels_{2};
    std::atomic<int32_t> targetBufferFrames_{256};
    std::atomic<int32_t> burstMultiplier_{4};
    std::atomic<int32_t> audioApiCode_{0};

    std::atomic<float> inputGain_{1.0f};
    std::atomic<float> outputGain_{1.0f};

    std::atomic<double> inputRmsDb_{-90.0};
    std::atomic<double> inputPeakDb_{-90.0};
    std::atomic<double> outputRmsDb_{-90.0};
    std::atomic<double> outputPeakDb_{-90.0};
    std::atomic<double> latencyMs_{0.0};
    std::atomic<bool> isLatencyMeasured_{false};
    std::atomic<int64_t> xrunCount_{0};

    double resamplePhase_ = 0.0;
    float currSampleL_ = 0.0f;
    float currSampleR_ = 0.0f;
    float nextSampleL_ = 0.0f;
    float nextSampleR_ = 0.0f;
    bool resamplerPrimed_ = false;
};

}  // namespace scambluetooth
