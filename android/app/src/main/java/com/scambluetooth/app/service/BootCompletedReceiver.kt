package com.scambluetooth.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.scambluetooth.app.bluetooth.BluetoothPermissionHelper
import com.scambluetooth.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = SettingsRepository(context).settingsFlow.first()
                if (settings.autoStartOnBoot &&
                    settings.backgroundMonitoringEnabled &&
                    BluetoothPermissionHelper.hasBluetoothConnect(context)
                ) {
                    val serviceIntent = Intent(context, AudioRoutingForegroundService::class.java).apply {
                        this.action = AudioRoutingForegroundService.ACTION_START_MONITORING
                    }
                    // Android 14/15 may restrict background FGS starts from BOOT_COMPLETED depending on OEM/battery state.
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            context.startForegroundService(serviceIntent)
                        } else {
                            context.startService(serviceIntent)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
