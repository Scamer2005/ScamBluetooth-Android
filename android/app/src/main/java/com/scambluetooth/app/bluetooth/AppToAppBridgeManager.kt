package com.scambluetooth.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.Context
import com.scambluetooth.app.audio.NativeAudioEngine
import com.scambluetooth.app.model.AppBridgeState
import com.scambluetooth.app.model.AppBridgeStatus
import com.scambluetooth.app.model.AudioEndpoint
import com.scambluetooth.app.model.BluetoothProfileType
import com.scambluetooth.app.model.BridgeDirection
import com.scambluetooth.app.model.EndpointDirection
import com.scambluetooth.app.model.EndpointKind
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

class AppToAppBridgeManager(
    private val context: Context,
    private val audioEngine: NativeAudioEngine
) {
    companion object {
        val BRIDGE_SERVICE_UUID: UUID = UUID.fromString("8e7c4010-5b9a-4f3d-9a1e-77c0ffee0010")
        const val BRIDGE_INPUT_ID = "app_bridge_peer_input"
        const val BRIDGE_OUTPUT_ID = "app_bridge_peer_output"

        private const val PACKET_MAGIC = 0x53425232 // "SBR2"
        private const val HEADER_BYTES = 16
        private const val MAX_PACKET_FRAMES = 2048
        private const val STREAM_SAMPLE_RATE = 48000
        private const val STREAM_CHANNELS = 2
        private const val KEEPALIVE_INTERVAL_MS = 1000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private val _status = MutableStateFlow(AppBridgeStatus())
    val status: StateFlow<AppBridgeStatus> = _status.asStateFlow()

    private var activeJob: Job? = null
    private var serverSocket: BluetoothServerSocket? = null
    private var clientSocket: BluetoothSocket? = null
    private var autoReconnectEnabled: Boolean = true
    private var rememberedPeerAddress: String? = null

    fun configurePreferences(direction: BridgeDirection, autoReconnect: Boolean, lastPeerAddress: String?) {
        autoReconnectEnabled = autoReconnect
        rememberedPeerAddress = lastPeerAddress
        val changedDirection = _status.value.direction != direction
        _status.value = _status.value.copy(
            direction = direction,
            lastPeerAddress = lastPeerAddress
        )
        if (changedDirection && _status.value.enabled) {
            val currentDirection = direction
            stopBridge()
            startListening(currentDirection)
        }
    }

    @SuppressLint("MissingPermission")
    fun startListening(direction: BridgeDirection = _status.value.direction) {
        if (!BluetoothPermissionHelper.hasBluetoothConnect(context)) {
            _status.value = _status.value.copy(
                direction = direction,
                enabled = false,
                state = AppBridgeState.ERROR,
                lastError = "Fehlende Bluetooth-Connect-Berechtigung für die App-to-App-Bridge."
            )
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _status.value = _status.value.copy(
                direction = direction,
                enabled = false,
                state = AppBridgeState.ERROR,
                lastError = "Bluetooth ist ausgeschaltet."
            )
            return
        }

        if (activeJob?.isActive == true && _status.value.direction == direction && _status.value.enabled) {
            return
        }

        stopSocketsAndJob()
        _status.value = _status.value.copy(
            direction = direction,
            enabled = true,
            state = AppBridgeState.LISTENING,
            connectedPeerName = null,
            connectedPeerAddress = null,
            packetsTransferred = 0L,
            lastError = null
        )

        activeJob = scope.launch {
            while (isActive && _status.value.enabled) {
                try {
                    val server = btAdapter.listenUsingRfcommWithServiceRecord(
                        "ScamBluetooth App-Bridge",
                        BRIDGE_SERVICE_UUID
                    )
                    serverSocket = server
                    _status.value = _status.value.copy(
                        state = AppBridgeState.LISTENING,
                        connectedPeerName = null,
                        connectedPeerAddress = null,
                        lastError = null
                    )
                    val socket = server.accept()
                    runCatching { server.close() }
                    serverSocket = null
                    handleConnectedSocket(socket)
                } catch (e: IOException) {
                    if (_status.value.enabled && isActive) {
                        _status.value = _status.value.copy(
                            state = AppBridgeState.ERROR,
                            connectedPeerName = null,
                            connectedPeerAddress = null,
                            lastError = "Bridge-Listener beendet: ${e.message ?: "RFCOMM-Fehler"}"
                        )
                        delay(1500)
                    } else {
                        break
                    }
                } catch (se: SecurityException) {
                    _status.value = _status.value.copy(
                        enabled = false,
                        state = AppBridgeState.ERROR,
                        lastError = "Bluetooth-Berechtigung verweigert: ${se.message}"
                    )
                    break
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(device: BluetoothDevice, direction: BridgeDirection = _status.value.direction) {
        if (!BluetoothPermissionHelper.hasBluetoothConnect(context)) {
            _status.value = _status.value.copy(
                state = AppBridgeState.ERROR,
                lastError = "Fehlende Bluetooth-Connect-Berechtigung."
            )
            return
        }
        val btAdapter = adapter
        if (btAdapter == null || !btAdapter.isEnabled) {
            _status.value = _status.value.copy(
                state = AppBridgeState.ERROR,
                lastError = "Bluetooth ist ausgeschaltet."
            )
            return
        }

        stopSocketsAndJob()
        rememberedPeerAddress = device.address
        _status.value = _status.value.copy(
            direction = direction,
            enabled = true,
            state = AppBridgeState.CONNECTING,
            lastPeerAddress = device.address,
            packetsTransferred = 0L,
            lastError = null
        )

        activeJob = scope.launch {
            var attempt = 0
            while (isActive && _status.value.enabled) {
                try {
                    runCatching { btAdapter.cancelDiscovery() }
                    val socket = device.createRfcommSocketToServiceRecord(BRIDGE_SERVICE_UUID)
                    _status.value = _status.value.copy(
                        state = if (attempt == 0) AppBridgeState.CONNECTING else AppBridgeState.RECONNECTING,
                        lastError = null
                    )
                    socket.connect()
                    attempt = 0
                    handleConnectedSocket(socket)
                    if (!autoReconnectEnabled || !_status.value.enabled) break
                } catch (e: IOException) {
                    val peerLabel = runCatching { device.name }.getOrNull() ?: device.address
                    if (!autoReconnectEnabled || attempt >= 4 || !_status.value.enabled) {
                        _status.value = _status.value.copy(
                            state = AppBridgeState.ERROR,
                            connectedPeerName = null,
                            connectedPeerAddress = null,
                            lastError = "Verbindung zu $peerLabel fehlgeschlagen (läuft ScamBluetooth dort?): ${e.message ?: "Timeout"}"
                        )
                        break
                    }
                    attempt++
                    _status.value = _status.value.copy(
                        state = AppBridgeState.RECONNECTING,
                        connectedPeerName = null,
                        connectedPeerAddress = null,
                        lastError = "Warte auf Gegenstelle $peerLabel (Versuch $attempt)..."
                    )
                    delay(2000L * attempt)
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun tryAutoReconnectLastPeer() {
        if (!autoReconnectEnabled) return
        val addr = rememberedPeerAddress ?: _status.value.lastPeerAddress ?: return
        if (!BluetoothPermissionHelper.hasBluetoothConnect(context)) return
        val dev = adapter?.bondedDevices?.firstOrNull { it.address == addr } ?: return
        if (_status.value.state == AppBridgeState.CONNECTED || _status.value.state == AppBridgeState.CONNECTING) return
        connectToPeer(dev, _status.value.direction)
    }

    @SuppressLint("MissingPermission")
    private suspend fun handleConnectedSocket(socket: BluetoothSocket) {
        clientSocket = socket
        val peerName = runCatching { socket.remoteDevice?.name }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: socket.remoteDevice?.address
        val peerAddr = socket.remoteDevice?.address

        _status.value = _status.value.copy(
            state = AppBridgeState.CONNECTED,
            connectedPeerName = peerName,
            connectedPeerAddress = peerAddr,
            lastPeerAddress = peerAddr ?: _status.value.lastPeerAddress,
            lastError = null
        )

        if (_status.value.direction == BridgeDirection.RECEIVE_FROM_PEER) {
            runReceiveLoop(socket)
        } else {
            runSendLoop(socket)
        }
    }

    private fun runReceiveLoop(socket: BluetoothSocket) {
        val input = DataInputStream(socket.inputStream)
        val headerBuf = ByteArray(HEADER_BYTES)
        var payloadBuf = ByteArray(MAX_PACKET_FRAMES * STREAM_CHANNELS * 2)
        var shortBuf = ShortArray(MAX_PACKET_FRAMES * STREAM_CHANNELS)

        try {
            while (socket.isConnected && _status.value.enabled) {
                input.readFully(headerBuf)
                val hdr = ByteBuffer.wrap(headerBuf).order(ByteOrder.LITTLE_ENDIAN)
                val magic = hdr.int
                val _seq = hdr.int
                val sampleRate = hdr.int
                val channels = hdr.short.toInt().coerceIn(1, 2)
                val frameCount = hdr.short.toInt()

                if (magic != PACKET_MAGIC) {
                    throw IOException("Ungültiger ScamBluetooth-Bridge-Header")
                }

                // Keepalive heartbeat packet
                if (frameCount == 0) {
                    continue
                }
                if (frameCount < 0 || frameCount > MAX_PACKET_FRAMES) {
                    throw IOException("Ungültige Paketgröße ($frameCount Frames)")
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

                val count = _status.value.packetsTransferred + 1L
                _status.value = _status.value.copy(packetsTransferred = count)
            }
        } catch (e: IOException) {
            if (_status.value.enabled) {
                _status.value = _status.value.copy(
                    state = if (autoReconnectEnabled) AppBridgeState.RECONNECTING else AppBridgeState.LISTENING,
                    connectedPeerName = null,
                    connectedPeerAddress = null,
                    lastError = "Bridge-Gegenstelle getrennt: ${e.message ?: "Verbindung beendet"}"
                )
            }
        } finally {
            runCatching { socket.close() }
            clientSocket = null
        }
    }

    private suspend fun runSendLoop(socket: BluetoothSocket) {
        val output = DataOutputStream(socket.outputStream)
        val framesPerChunk = 960
        val shortBuf = ShortArray(framesPerChunk * STREAM_CHANNELS)
        val byteBuf = ByteArray(HEADER_BYTES + framesPerChunk * STREAM_CHANNELS * 2)
        var seq = 0
        var lastTxMs = System.currentTimeMillis()

        try {
            while (socket.isConnected && _status.value.enabled) {
                val pulledFrames = audioEngine.pullExternalOutputPcm16(
                    outArray = shortBuf,
                    maxFrames = framesPerChunk,
                    channels = STREAM_CHANNELS,
                    sampleRate = STREAM_SAMPLE_RATE
                )
                val now = System.currentTimeMillis()
                if (pulledFrames > 0) {
                    val bb = ByteBuffer.wrap(byteBuf).order(ByteOrder.LITTLE_ENDIAN)
                    bb.putInt(PACKET_MAGIC)
                    bb.putInt(seq++)
                    bb.putInt(STREAM_SAMPLE_RATE)
                    bb.putShort(STREAM_CHANNELS.toShort())
                    bb.putShort(pulledFrames.toShort())
                    val sampleCount = pulledFrames * STREAM_CHANNELS
                    for (i in 0 until sampleCount) {
                        bb.putShort(shortBuf[i])
                    }
                    output.write(byteBuf, 0, HEADER_BYTES + sampleCount * 2)
                    lastTxMs = now
                    val count = _status.value.packetsTransferred + 1L
                    _status.value = _status.value.copy(packetsTransferred = count)
                } else {
                    if (now - lastTxMs >= KEEPALIVE_INTERVAL_MS) {
                        val bb = ByteBuffer.wrap(byteBuf, 0, HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
                        bb.putInt(PACKET_MAGIC)
                        bb.putInt(seq++)
                        bb.putInt(STREAM_SAMPLE_RATE)
                        bb.putShort(STREAM_CHANNELS.toShort())
                        bb.putShort(0.toShort())
                        output.write(byteBuf, 0, HEADER_BYTES)
                        lastTxMs = now
                    }
                    delay(5)
                }
            }
        } catch (e: IOException) {
            if (_status.value.enabled) {
                _status.value = _status.value.copy(
                    state = if (autoReconnectEnabled) AppBridgeState.RECONNECTING else AppBridgeState.LISTENING,
                    connectedPeerName = null,
                    connectedPeerAddress = null,
                    lastError = "Bridge-Empfänger getrennt: ${e.message ?: "Verbindung beendet"}"
                )
            }
        } finally {
            runCatching { socket.close() }
            clientSocket = null
        }
    }

    fun buildBridgeInputEndpoint(): AudioEndpoint {
        val st = _status.value
        val connected = st.enabled && st.state == AppBridgeState.CONNECTED
        val reason = when {
            !st.enabled -> "Aktiviere zuerst die App-to-App-Bridge im Bridge-Panel."
            st.state != AppBridgeState.CONNECTED -> "Warte auf verbundene ScamBluetooth-Gegenstelle via RFCOMM."
            else -> null
        }
        return AudioEndpoint(
            id = BRIDGE_INPUT_ID,
            name = st.connectedPeerName?.let { "Bridge-Input von $it" } ?: "App-Bridge Eingang (RFCOMM)",
            kind = EndpointKind.BRIDGE_PEER_INPUT,
            direction = EndpointDirection.INPUT,
            bluetoothAddress = st.connectedPeerAddress,
            supportedProfiles = setOf(BluetoothProfileType.APP_BRIDGE_RFCOMM),
            channelCounts = listOf(2, 1),
            sampleRates = listOf(48000),
            isConnected = connected,
            isAppBridge = true,
            transportDescription = if (connected) {
                "RFCOMM App-Bridge mit ${st.connectedPeerName ?: "Gegenstelle"}"
            } else {
                "RFCOMM App-to-App-Bridge (kein A2DP/HFP)"
            },
            unavailabilityReason = reason
        )
    }

    fun buildBridgeOutputEndpoint(): AudioEndpoint {
        val st = _status.value
        val connected = st.enabled && st.state == AppBridgeState.CONNECTED
        val reason = when {
            !st.enabled -> "Aktiviere zuerst die App-to-App-Bridge im Bridge-Panel."
            st.state != AppBridgeState.CONNECTED -> "Warte auf verbundene ScamBluetooth-Gegenstelle via RFCOMM."
            else -> null
        }
        return AudioEndpoint(
            id = BRIDGE_OUTPUT_ID,
            name = st.connectedPeerName?.let { "Bridge-Output an $it" } ?: "App-Bridge Ausgang (RFCOMM)",
            kind = EndpointKind.BRIDGE_PEER_OUTPUT,
            direction = EndpointDirection.OUTPUT,
            bluetoothAddress = st.connectedPeerAddress,
            supportedProfiles = setOf(BluetoothProfileType.APP_BRIDGE_RFCOMM),
            channelCounts = listOf(2, 1),
            sampleRates = listOf(48000),
            isConnected = connected,
            isAppBridge = true,
            transportDescription = if (connected) {
                "RFCOMM App-Bridge an ${st.connectedPeerName ?: "Gegenstelle"}"
            } else {
                "RFCOMM App-to-App-Bridge (kein A2DP/HFP)"
            },
            unavailabilityReason = reason
        )
    }

    fun stopBridge() {
        _status.value = _status.value.copy(
            enabled = false,
            state = AppBridgeState.INACTIVE,
            connectedPeerName = null,
            connectedPeerAddress = null
        )
        stopSocketsAndJob()
    }

    private fun stopSocketsAndJob() {
        activeJob?.cancel()
        activeJob = null
        runCatching { serverSocket?.close() }
        runCatching { clientSocket?.close() }
        serverSocket = null
        clientSocket = null
    }
}
