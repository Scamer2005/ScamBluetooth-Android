package com.scambluetooth.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.scambluetooth.app.audio.NativeAudioEngine
import com.scambluetooth.app.model.OsProfileSupportState
import com.scambluetooth.app.model.SppBridgeState
import com.scambluetooth.app.model.VirtualIdentityStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

class VirtualIdentitySppManager(
    private val context: Context,
    private val audioEngine: NativeAudioEngine
) {
    companion object {
        val SPEAKER_UUID: UUID = UUID.fromString("8e7c4001-5b9a-4f3d-9a1e-77c0ffee0001")
        val MICROPHONE_UUID: UUID = UUID.fromString("8e7c4002-5b9a-4f3d-9a1e-77c0ffee0002")
        private const val PACKET_MAGIC = 0x53425031
        private const val MAX_PACKET_FRAMES = 2048
        private const val STREAM_SAMPLE_RATE = 48000
        private const val STREAM_CHANNELS = 2
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _speakerStatus = MutableStateFlow(
        VirtualIdentityStatus(
            isSpeakerIdentity = true,
            title = "ScamBluetooth Speaker",
            roleDescription = "Empfängt Audio von gekoppeltem Gerät (SPP RFCOMM Bridge)"
        )
    )
    val speakerStatus: StateFlow<VirtualIdentityStatus> = _speakerStatus.asStateFlow()

    private val _microphoneStatus = MutableStateFlow(
        VirtualIdentityStatus(
            isSpeakerIdentity = false,
            title = "ScamBluetooth Microphone",
            roleDescription = "Überträgt Audio an gekoppeltes Gerät (SPP RFCOMM Bridge)"
        )
    )
    val microphoneStatus: StateFlow<VirtualIdentityStatus> = _microphoneStatus.asStateFlow()

    private var speakerServerJob: Job? = null
    private var speakerServerSocket: BluetoothServerSocket? = null
    private var speakerClientSocket: BluetoothSocket? = null

    private var micServerJob: Job? = null
    private var micServerSocket: BluetoothServerSocket? = null
    private var micClientSocket: BluetoothSocket? = null

    fun updateOsSupportStates(
        a2dpSinkSupport: OsProfileSupportState,
        hfpClientSupport: OsProfileSupportState
    ) {
        _speakerStatus.value = _speakerStatus.value.copy(
            osNativeSupport = a2dpSinkSupport,
            osSupportDetails = when (a2dpSinkSupport) {
                OsProfileSupportState.SUPPORTED -> "System-A2DP-Sink verfügbar."
                OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE ->
                    "A2DP Sink ist auf Standard-Android ohne Root gesperrt. SPP-Audio-Bridge aktivierbar."
                OsProfileSupportState.ADAPTER_DISABLED -> "Bluetooth-Adapter ist ausgeschaltet."
                OsProfileSupportState.UNKNOWN -> "Systemprofil-Prüfung läuft..."
            }
        )
        _microphoneStatus.value = _microphoneStatus.value.copy(
            osNativeSupport = hfpClientSupport,
            osSupportDetails = when (hfpClientSupport) {
                OsProfileSupportState.SUPPORTED -> "System-HFP-Client verfügbar."
                OsProfileSupportState.BLOCKED_NO_SYSTEM_PRIVILEGE ->
                    "HFP Client ist auf Standard-Android ohne Root gesperrt. SPP-Audio-Bridge aktivierbar."
                OsProfileSupportState.ADAPTER_DISABLED -> "Bluetooth-Adapter ist ausgeschaltet."
                OsProfileSupportState.UNKNOWN -> "Systemprofil-Prüfung läuft..."
            }
        )
    }

    @SuppressLint("MissingPermission")
    fun setSpeakerEnabled(enabled: Boolean) {
        if (!enabled) {
            stopSpeaker()
            return
        }
        if (!BluetoothPermissionHelper.hasBluetoothConnect(context)) {
            _speakerStatus.value = _speakerStatus.value.copy(
                enabled = false,
                sppState = SppBridgeState.ERROR,
                lastError = "Fehlende Bluetooth-Connect-Berechtigung."
            )
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _speakerStatus.value = _speakerStatus.value.copy(
                enabled = false,
                sppState = SppBridgeState.ERROR,
                lastError = "Bluetooth ist deaktiviert."
            )
            return
        }

        if (speakerServerJob?.isActive == true) return
        _speakerStatus.value = _speakerStatus.value.copy(
            enabled = true,
            sppState = SppBridgeState.LISTENING,
            lastError = null
        )

        speakerServerJob = scope.launch {
            while (isActive && _speakerStatus.value.enabled) {
                try {
                    val server = btAdapter.listenUsingRfcommWithServiceRecord(
                        "ScamBluetooth Speaker",
                        SPEAKER_UUID
                    )
                    speakerServerSocket = server
                    _speakerStatus.value = _speakerStatus.value.copy(
                        sppState = SppBridgeState.LISTENING,
                        connectedPeerName = null,
                        connectedPeerAddress = null,
                        lastError = null
                    )
                    val socket = server.accept()
                    runCatching { server.close() }
                    speakerServerSocket = null
                    handleSpeakerSocket(socket)
                } catch (e: IOException) {
                    if (_speakerStatus.value.enabled && isActive) {
                        _speakerStatus.value = _speakerStatus.value.copy(
                            sppState = SppBridgeState.ERROR,
                            lastError = "SPP Speaker Listener beendet: ${e.message ?: "Verbindungsfehler"}"
                        )
                        delay(1500)
                    } else {
                        break
                    }
                } catch (se: SecurityException) {
                    _speakerStatus.value = _speakerStatus.value.copy(
                        enabled = false,
                        sppState = SppBridgeState.ERROR,
                        lastError = "Bluetooth-Berechtigung verweigert: ${se.message}"
                    )
                    break
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectSpeakerToPeer(device: BluetoothDevice) {
        if (!BluetoothPermissionHelper.hasBluetoothConnect(context)) return
        stopSpeaker()
        _speakerStatus.value = _speakerStatus.value.copy(
            enabled = true,
            sppState = SppBridgeState.CONNECTING,
            lastError = null
        )
        speakerServerJob = scope.launch {
            try {
                val socket = device.createRfcommSocketToServiceRecord(MICROPHONE_UUID)
                socket.connect()
                handleSpeakerSocket(socket)
            } catch (e: IOException) {
                _speakerStatus.value = _speakerStatus.value.copy(
                    sppState = SppBridgeState.ERROR,
                    connectedPeerName = null,
                    connectedPeerAddress = null,
                    lastError = "Verbindung zu ${device.name ?: device.address} fehlgeschlagen: ${e.message}"
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun handleSpeakerSocket(socket: BluetoothSocket) {
        speakerClientSocket = socket
        val peerName = runCatching { socket.remoteDevice?.name }.getOrNull() ?: socket.remoteDevice?.address
        val peerAddr = socket.remoteDevice?.address
        _speakerStatus.value = _speakerStatus.value.copy(
            sppState = SppBridgeState.CONNECTED,
            connectedPeerName = peerName,
            connectedPeerAddress = peerAddr,
            lastError = null
        )

        val input = DataInputStream(socket.inputStream)
        val headerBuf = ByteArray(12)
        var payloadBuf = ByteArray(MAX_PACKET_FRAMES * 2 * 2)
        var shortBuf = ShortArray(MAX_PACKET_FRAMES * 2)

        try {
            while (socket.isConnected && _speakerStatus.value.enabled) {
                input.readFully(headerBuf)
                val hdr = ByteBuffer.wrap(headerBuf).order(ByteOrder.LITTLE_ENDIAN)
                val magic = hdr.int
                val sampleRate = hdr.int
                val channels = hdr.short.toInt().coerceIn(1, 2)
                val frameCount = hdr.short.toInt().coerceIn(1, MAX_PACKET_FRAMES)

                if (magic != PACKET_MAGIC) {
                    throw IOException("Ungültiger ScamBluetooth-Audio-Header")
                }

                val byteCount = frameCount * channels * 2
                if (payloadBuf.size < byteCount) {
                    payloadBuf = ByteArray(byteCount)
                }
                if (shortBuf.size < frameCount * channels) {
                    shortBuf = ShortArray(frameCount * channels)
                }

                input.readFully(payloadBuf, 0, byteCount)
                ByteBuffer.wrap(payloadBuf, 0, byteCount)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .asShortBuffer()
                    .get(shortBuf, 0, frameCount * channels)

                audioEngine.pushExternalInputPcm16(
                    pcmData = shortBuf,
                    frameCount = frameCount,
                    channels = channels,
                    sampleRate = sampleRate.coerceIn(8000, 96000)
                )
            }
        } catch (e: IOException) {
            if (_speakerStatus.value.enabled) {
                _speakerStatus.value = _speakerStatus.value.copy(
                    sppState = SppBridgeState.LISTENING,
                    connectedPeerName = null,
                    connectedPeerAddress = null,
                    lastError = "Gegenstelle getrennt: ${e.message ?: "Verbindung beendet"}"
                )
            }
        } finally {
            runCatching { socket.close() }
            speakerClientSocket = null
        }
    }

    @SuppressLint("MissingPermission")
    fun setMicrophoneEnabled(enabled: Boolean) {
        if (!enabled) {
            stopMicrophone()
            return
        }
        if (!BluetoothPermissionHelper.hasBluetoothConnect(context)) {
            _microphoneStatus.value = _microphoneStatus.value.copy(
                enabled = false,
                sppState = SppBridgeState.ERROR,
                lastError = "Fehlende Bluetooth-Connect-Berechtigung."
            )
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _microphoneStatus.value = _microphoneStatus.value.copy(
                enabled = false,
                sppState = SppBridgeState.ERROR,
                lastError = "Bluetooth ist deaktiviert."
            )
            return
        }

        if (micServerJob?.isActive == true) return
        _microphoneStatus.value = _microphoneStatus.value.copy(
            enabled = true,
            sppState = SppBridgeState.LISTENING,
            lastError = null
        )

        micServerJob = scope.launch {
            while (isActive && _microphoneStatus.value.enabled) {
                try {
                    val server = btAdapter.listenUsingRfcommWithServiceRecord(
                        "ScamBluetooth Microphone",
                        MICROPHONE_UUID
                    )
                    micServerSocket = server
                    _microphoneStatus.value = _microphoneStatus.value.copy(
                        sppState = SppBridgeState.LISTENING,
                        connectedPeerName = null,
                        connectedPeerAddress = null,
                        lastError = null
                    )
                    val socket = server.accept()
                    runCatching { server.close() }
                    micServerSocket = null
                    handleMicrophoneSocket(socket)
                } catch (e: IOException) {
                    if (_microphoneStatus.value.enabled && isActive) {
                        _microphoneStatus.value = _microphoneStatus.value.copy(
                            sppState = SppBridgeState.ERROR,
                            lastError = "SPP Microphone Listener beendet: ${e.message ?: "Verbindungsfehler"}"
                        )
                        delay(1500)
                    } else {
                        break
                    }
                } catch (se: SecurityException) {
                    _microphoneStatus.value = _microphoneStatus.value.copy(
                        enabled = false,
                        sppState = SppBridgeState.ERROR,
                        lastError = "Bluetooth-Berechtigung verweigert: ${se.message}"
                    )
                    break
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectMicrophoneToPeer(device: BluetoothDevice) {
        if (!BluetoothPermissionHelper.hasBluetoothConnect(context)) return
        stopMicrophone()
        _microphoneStatus.value = _microphoneStatus.value.copy(
            enabled = true,
            sppState = SppBridgeState.CONNECTING,
            lastError = null
        )
        micServerJob = scope.launch {
            try {
                val socket = device.createRfcommSocketToServiceRecord(SPEAKER_UUID)
                socket.connect()
                handleMicrophoneSocket(socket)
            } catch (e: IOException) {
                _microphoneStatus.value = _microphoneStatus.value.copy(
                    sppState = SppBridgeState.ERROR,
                    connectedPeerName = null,
                    connectedPeerAddress = null,
                    lastError = "Verbindung zu ${device.name ?: device.address} fehlgeschlagen: ${e.message}"
                )
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun handleMicrophoneSocket(socket: BluetoothSocket) {
        micClientSocket = socket
        val peerName = runCatching { socket.remoteDevice?.name }.getOrNull() ?: socket.remoteDevice?.address
        val peerAddr = socket.remoteDevice?.address
        _microphoneStatus.value = _microphoneStatus.value.copy(
            sppState = SppBridgeState.CONNECTED,
            connectedPeerName = peerName,
            connectedPeerAddress = peerAddr,
            lastError = null
        )

        val output = DataOutputStream(socket.outputStream)
        val framesPerChunk = 960
        val shortBuf = ShortArray(framesPerChunk * STREAM_CHANNELS)
        val byteBuf = ByteArray(12 + framesPerChunk * STREAM_CHANNELS * 2)

        try {
            while (socket.isConnected && _microphoneStatus.value.enabled) {
                val pulledFrames = audioEngine.pullExternalOutputPcm16(
                    outArray = shortBuf,
                    maxFrames = framesPerChunk,
                    channels = STREAM_CHANNELS,
                    sampleRate = STREAM_SAMPLE_RATE
                )
                if (pulledFrames > 0) {
                    val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                    bb.putInt(PACKET_MAGIC)
                    bb.putInt(STREAM_SAMPLE_RATE)
                    bb.putShort(STREAM_CHANNELS.toShort())
                    bb.putShort(pulledFrames.toShort())
                    val sampleCount = pulledFrames * STREAM_CHANNELS
                    for (i in 0 until sampleCount) {
                        bb.putShort(shortBuf[i])
                    }
                    output.write(byteBuf, 0, 12 + sampleCount * 2)
                } else {
                    delay(5)
                }
            }
        } catch (e: IOException) {
            if (_microphoneStatus.value.enabled) {
                _microphoneStatus.value = _microphoneStatus.value.copy(
                    sppState = SppBridgeState.LISTENING,
                    connectedPeerName = null,
                    connectedPeerAddress = null,
                    lastError = "Empfänger getrennt: ${e.message ?: "Verbindung beendet"}"
                )
            }
        } finally {
            runCatching { socket.close() }
            micClientSocket = null
        }
    }

    fun stopSpeaker() {
        _speakerStatus.value = _speakerStatus.value.copy(
            enabled = false,
            sppState = SppBridgeState.INACTIVE,
            connectedPeerName = null,
            connectedPeerAddress = null
        )
        speakerServerJob?.cancel()
        speakerServerJob = null
        runCatching { speakerServerSocket?.close() }
        runCatching { speakerClientSocket?.close() }
        speakerServerSocket = null
        speakerClientSocket = null
    }

    fun stopMicrophone() {
        _microphoneStatus.value = _microphoneStatus.value.copy(
            enabled = false,
            sppState = SppBridgeState.INACTIVE,
            connectedPeerName = null,
            connectedPeerAddress = null
        )
        micServerJob?.cancel()
        micServerJob = null
        runCatching { micServerSocket?.close() }
        runCatching { micClientSocket?.close() }
        micServerSocket = null
        micClientSocket = null
    }

    fun shutdownAll() {
        stopSpeaker()
        stopMicrophone()
    }
}
