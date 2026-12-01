package com.scambluetooth.app.audio

import com.scambluetooth.app.model.AudioTelemetry

enum class EngineTopology(val ordinalValue: Int) {
    HARDWARE_TO_HARDWARE(0),
    BRIDGE_TO_HARDWARE(1),
    HARDWARE_TO_BRIDGE(2),
    BRIDGE_TO_BRIDGE(3)
}

data class NativeTelemetrySnapshot(
    val isRunning: Boolean = false,
    val streamError: Boolean = false,
    val errorCode: Int = 0,
    val inputRmsDb: Double = -90.0,
    val inputPeakDb: Double = -90.0,
    val outputRmsDb: Double = -90.0,
    val outputPeakDb: Double = -90.0,
    val latencyMs: Double = 0.0,
    val isLatencyMeasured: Boolean = false,
    val xrunCount: Long = 0L,
    val actualSampleRate: Int = 48000,
    val inputChannels: Int = 1,
    val outputChannels: Int = 2,
    val bufferFrames: Int = 0,
    val audioApiCode: Int = 0
) {
    fun toDomain(): AudioTelemetry {
        val apiLabel = when (audioApiCode) {
            1 -> "AAudio (Oboe)"
            2 -> "OpenSL ES (Oboe)"
            3 -> "RFCOMM App-Bridge + Oboe"
            else -> "Inaktiv"
        }
        return AudioTelemetry(
            isRunning = isRunning,
            streamError = streamError,
            errorCode = errorCode,
            inputRmsDb = inputRmsDb,
            inputPeakDb = inputPeakDb,
            outputRmsDb = outputRmsDb,
            outputPeakDb = outputPeakDb,
            latencyMs = latencyMs,
            isLatencyMeasured = isLatencyMeasured,
            xrunCount = xrunCount,
            actualSampleRate = actualSampleRate,
            inputChannels = inputChannels,
            outputChannels = outputChannels,
            bufferFrames = bufferFrames,
            audioApiLabel = apiLabel
        )
    }
}

class NativeAudioEngine {

    init {
        System.loadLibrary("scambluetooth_audio")
        nativeInit()
    }

    fun start(
        topology: EngineTopology,
        inputDeviceId: Int,
        outputDeviceId: Int,
        requestedSampleRate: Int,
        burstMultiplier: Int,
        preferExclusive: Boolean,
        useVoiceCommunication: Boolean = false
    ): Boolean {
        return nativeStart(
            topology.ordinalValue,
            inputDeviceId,
            outputDeviceId,
            requestedSampleRate,
            burstMultiplier,
            preferExclusive,
            useVoiceCommunication
        )
    }

    fun stop() {
        nativeStop()
    }

    fun setGains(inputGain: Float, outputGain: Float) {
        nativeSetGains(inputGain, outputGain)
    }

    fun pushExternalInputPcm16(
        pcmData: ShortArray,
        frameCount: Int,
        channels: Int,
        sampleRate: Int
    ): Int {
        return nativePushExternalPcm16(pcmData, frameCount, channels, sampleRate)
    }

    fun pullExternalOutputPcm16(
        outArray: ShortArray,
        maxFrames: Int,
        channels: Int,
        sampleRate: Int
    ): Int {
        return nativePullExternalPcm16(outArray, maxFrames, channels, sampleRate)
    }

    fun getTelemetry(): AudioTelemetry {
        return nativeGetTelemetry().toDomain()
    }

    private external fun nativeInit()

    private external fun nativeStart(
        topologyOrdinal: Int,
        inputDeviceId: Int,
        outputDeviceId: Int,
        requestedSampleRate: Int,
        burstMultiplier: Int,
        preferExclusive: Boolean,
        useVoiceCommunication: Boolean
    ): Boolean

    private external fun nativeStop()

    private external fun nativeSetGains(inputGain: Float, outputGain: Float)

    private external fun nativePushExternalPcm16(
        pcmArray: ShortArray,
        frameCount: Int,
        channels: Int,
        sampleRate: Int
    ): Int

    private external fun nativePullExternalPcm16(
        outArray: ShortArray,
        maxFrames: Int,
        channels: Int,
        sampleRate: Int
    ): Int

    private external fun nativeGetTelemetry(): NativeTelemetrySnapshot
}
