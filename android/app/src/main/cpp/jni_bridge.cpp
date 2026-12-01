#include <jni.h>
#include <memory>
#include "AudioEngine.h"

namespace {
std::unique_ptr<scambluetooth::AudioEngine> gEngine;
}

extern "C" {

JNIEXPORT void JNICALL
Java_com_scambluetooth_app_audio_NativeAudioEngine_nativeInit(JNIEnv*, jobject) {
    if (!gEngine) {
        gEngine = std::make_unique<scambluetooth::AudioEngine>();
    }
}

JNIEXPORT jboolean JNICALL
Java_com_scambluetooth_app_audio_NativeAudioEngine_nativeStart(
    JNIEnv*,
    jobject,
    jint topologyOrdinal,
    jint inputDeviceId,
    jint outputDeviceId,
    jint requestedSampleRate,
    jint burstMultiplier,
    jboolean preferExclusive,
    jboolean useVoiceCommunication
) {
    if (!gEngine) {
        gEngine = std::make_unique<scambluetooth::AudioEngine>();
    }
    return static_cast<jboolean>(gEngine->start(
        topologyOrdinal,
        inputDeviceId,
        outputDeviceId,
        requestedSampleRate,
        burstMultiplier,
        static_cast<bool>(preferExclusive),
        static_cast<bool>(useVoiceCommunication)
    ));
}

JNIEXPORT void JNICALL
Java_com_scambluetooth_app_audio_NativeAudioEngine_nativeStop(JNIEnv*, jobject) {
    if (gEngine) {
        gEngine->stop();
    }
}

JNIEXPORT void JNICALL
Java_com_scambluetooth_app_audio_NativeAudioEngine_nativeSetGains(
    JNIEnv*,
    jobject,
    jfloat inputGain,
    jfloat outputGain
) {
    if (gEngine) {
        gEngine->setInputGain(inputGain);
        gEngine->setOutputGain(outputGain);
    }
}

JNIEXPORT jint JNICALL
Java_com_scambluetooth_app_audio_NativeAudioEngine_nativePushExternalPcm16(
    JNIEnv* env,
    jobject,
    jshortArray pcmArray,
    jint frameCount,
    jint channels,
    jint sampleRate
) {
    if (!gEngine || !pcmArray || frameCount <= 0) {
        return 0;
    }
    jshort* elems = env->GetShortArrayElements(pcmArray, nullptr);
    if (!elems) return 0;
    const int32_t written = gEngine->pushExternalInputPcm16(
        reinterpret_cast<const int16_t*>(elems),
        frameCount,
        channels,
        sampleRate
    );
    env->ReleaseShortArrayElements(pcmArray, elems, JNI_ABORT);
    return written;
}

JNIEXPORT jint JNICALL
Java_com_scambluetooth_app_audio_NativeAudioEngine_nativePullExternalPcm16(
    JNIEnv* env,
    jobject,
    jshortArray outArray,
    jint maxFrames,
    jint channels,
    jint sampleRate
) {
    if (!gEngine || !outArray || maxFrames <= 0) {
        return 0;
    }
    jshort* elems = env->GetShortArrayElements(outArray, nullptr);
    if (!elems) return 0;
    const int32_t read = gEngine->pullExternalOutputPcm16(
        reinterpret_cast<int16_t*>(elems),
        maxFrames,
        channels,
        sampleRate
    );
    env->ReleaseShortArrayElements(outArray, elems, 0);
    return read;
}

JNIEXPORT jobject JNICALL
Java_com_scambluetooth_app_audio_NativeAudioEngine_nativeGetTelemetry(
    JNIEnv* env,
    jobject
) {
    jclass cls = env->FindClass("com/scambluetooth/app/audio/NativeTelemetrySnapshot");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "(ZZIDDDDDZJIIIII)V");

    scambluetooth::TelemetrySnapshot snap;
    if (gEngine) {
        snap = gEngine->getTelemetry();
    }

    return env->NewObject(
        cls,
        ctor,
        static_cast<jboolean>(snap.isRunning),
        static_cast<jboolean>(snap.streamError),
        static_cast<jint>(snap.errorCode),
        static_cast<jdouble>(snap.inputRmsDb),
        static_cast<jdouble>(snap.inputPeakDb),
        static_cast<jdouble>(snap.outputRmsDb),
        static_cast<jdouble>(snap.outputPeakDb),
        static_cast<jdouble>(snap.latencyMs),
        static_cast<jboolean>(snap.isLatencyMeasured),
        static_cast<jlong>(snap.xrunCount),
        static_cast<jint>(snap.actualSampleRate),
        static_cast<jint>(snap.inputChannels),
        static_cast<jint>(snap.outputChannels),
        static_cast<jint>(snap.bufferFrames),
        static_cast<jint>(snap.audioApiCode)
    );
}

}  // extern "C"
