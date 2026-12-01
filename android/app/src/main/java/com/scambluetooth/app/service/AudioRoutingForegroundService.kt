package com.scambluetooth.app.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.scambluetooth.app.MainActivity
import com.scambluetooth.app.R
import com.scambluetooth.app.ScamBluetoothApplication
import com.scambluetooth.app.bluetooth.BluetoothPermissionHelper
import com.scambluetooth.app.model.ServiceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class AudioRoutingForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "scambluetooth_routing_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START_MONITORING = "com.scambluetooth.app.action.START_MONITORING"
        const val ACTION_START_ROUTING = "com.scambluetooth.app.action.START_ROUTING"
        const val ACTION_STOP_ROUTING = "com.scambluetooth.app.action.STOP_ROUTING"
        const val ACTION_STOP_SERVICE = "com.scambluetooth.app.action.STOP_SERVICE"
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateObserverJob: Job? = null
    private lateinit var coordinator: ScamBluetoothCoordinator
    private lateinit var notificationManager: NotificationManager
    private var routingWakeLock: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        coordinator = (application as ScamBluetoothApplication).coordinator
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        routingWakeLock = pm?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "ScamBluetooth::AudioRoutingWakeLock"
        )?.apply {
            setReferenceCounted(false)
        }
        createNotificationChannel()
        coordinator.deviceMonitor.start()
        coordinator.onServiceStartedStateChanged(true)
        observeCoordinatorForNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_ROUTING -> {
                releaseWakeLock()
                coordinator.stopRouting(userInitiated = true)
                if (!coordinator.state.value.settings.backgroundMonitoringEnabled) {
                    shutdownSelf()
                    return START_NOT_STICKY
                }
            }

            ACTION_STOP_SERVICE -> {
                releaseWakeLock()
                coordinator.stopRouting(userInitiated = true)
                shutdownSelf()
                return START_NOT_STICKY
            }

            else -> {
                promoteToForeground(coordinator.state.value)
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        releaseWakeLock()
        stateObserverJob?.cancel()
        serviceScope.cancel()
        coordinator.onServiceStartedStateChanged(false)
        super.onDestroy()
    }

    private fun shutdownSelf() {
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        coordinator.onServiceStartedStateChanged(false)
        stopSelf()
    }

    private fun observeCoordinatorForNotification() {
        stateObserverJob?.cancel()
        stateObserverJob = serviceScope.launch {
            var lastNotifyMs = 0L
            coordinator.state.collect { st ->
                if (st.serviceStatus == ServiceStatus.ROUTING_ACTIVE) {
                    acquireWakeLock()
                } else {
                    releaseWakeLock()
                }
                val now = System.currentTimeMillis()
                if (now - lastNotifyMs >= 900L || st.serviceStatus != ServiceStatus.ROUTING_ACTIVE) {
                    lastNotifyMs = now
                    promoteToForeground(st)
                }
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        runCatching {
            if (routingWakeLock?.isHeld == false) {
                routingWakeLock?.acquire()
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (routingWakeLock?.isHeld == true) {
                routingWakeLock?.release()
            }
        }
    }

    private fun promoteToForeground(state: ScamBluetoothState) {
        val notification = buildNotification(state)
        val fgType = computeForegroundServiceType(state)
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
        }.onFailure {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val safeType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                } else {
                    0
                }
                runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, safeType) }
            }
        }
    }

    private fun computeForegroundServiceType(state: ScamBluetoothState): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var type = 0
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            BluetoothPermissionHelper.hasBluetoothConnect(this)
        ) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        }
        if (state.serviceStatus == ServiceStatus.ROUTING_ACTIVE) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                BluetoothPermissionHelper.hasRecordAudio(this)
            ) {
                type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
        }
        return type
    }

    private fun buildNotification(state: ScamBluetoothState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopRoutingIntent = Intent(this, AudioRoutingForegroundService::class.java).apply {
            action = ACTION_STOP_ROUTING
        }
        val stopRoutingPendingIntent = PendingIntent.getService(
            this,
            1,
            stopRoutingIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopServiceIntent = Intent(this, AudioRoutingForegroundService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopServicePendingIntent = PendingIntent.getService(
            this,
            2,
            stopServiceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (state.serviceStatus) {
            ServiceStatus.ROUTING_ACTIVE -> "ScamBluetooth • ${state.selectedMode.shortTitle}"
            ServiceStatus.RECONNECTING -> "ScamBluetooth • Wiederverbindung..."
            ServiceStatus.ERROR -> "ScamBluetooth • Verbindungsproblem"
            else -> "ScamBluetooth • Bluetooth-Überwachung"
        }

        val contentText = when (state.serviceStatus) {
            ServiceStatus.ROUTING_ACTIVE -> {
                val inName = state.selectedInput?.name ?: "Input"
                val outName = state.selectedOutput?.name ?: "Output"
                if (state.settings.showTelemetryInNotification && state.telemetry.isRunning) {
                    val latLabel = if (state.telemetry.isLatencyMeasured) "gemessen" else "geschätzt"
                    val latStr = String.format(Locale.GERMANY, "%.1f ms (%s)", state.telemetry.latencyMs, latLabel)
                    "$inName → $outName • $latStr"
                } else {
                    "$inName → $outName"
                }
            }
            ServiceStatus.RECONNECTING -> state.statusBanner ?: "Warte auf Bluetooth-Gerät..."
            ServiceStatus.ERROR -> state.errorMessage ?: "Audio-Routing gestoppt"
            else -> {
                val btCount = (state.inventory.externalBluetoothSources + state.inventory.externalBluetoothOutputs)
                    .distinctBy { it.bluetoothAddress ?: it.id }.size
                "Überwachte externe BT-Geräte: $btCount"
            }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

        if (state.serviceStatus == ServiceStatus.ROUTING_ACTIVE ||
            state.serviceStatus == ServiceStatus.RECONNECTING
        ) {
            builder.addAction(0, "Übertragung stoppen", stopRoutingPendingIntent)
        } else {
            builder.addAction(0, "Dienst beenden", stopServicePendingIntent)
        }

        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }
}
