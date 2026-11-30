package com.scambluetooth.app

import android.app.Application
import com.scambluetooth.app.service.ScamBluetoothCoordinator

class ScamBluetoothApplication : Application() {

    lateinit var coordinator: ScamBluetoothCoordinator
        private set

    override fun onCreate() {
        super.onCreate()
        coordinator = ScamBluetoothCoordinator(applicationContext)
    }
}
