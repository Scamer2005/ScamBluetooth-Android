package com.scambluetooth.app

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.scambluetooth.app.bluetooth.BluetoothPermissionHelper
import com.scambluetooth.app.ui.MainViewModel
import com.scambluetooth.app.ui.screens.DashboardScreen
import com.scambluetooth.app.ui.screens.DevicesScreen
import com.scambluetooth.app.ui.screens.SettingsScreen
import com.scambluetooth.app.ui.theme.ScamBluetoothTheme
import com.scambluetooth.app.ui.theme.ScamColors

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val windowSizeClass = calculateWindowSizeClass(this)
            val isTabletExpanded = windowSizeClass.widthSizeClass >= WindowWidthSizeClass.Medium

            var selectedTab by rememberSaveable { mutableIntStateOf(0) }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                viewModel.onPermissionsUpdated()
            }

            val discoverableLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) {
                viewModel.refreshDevices()
            }

            val discoverablePermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions()
            ) {
                viewModel.onPermissionsUpdated()
                if (BluetoothPermissionHelper.hasBluetoothAdvertise(this)) {
                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
                    }
                    runCatching { discoverableLauncher.launch(intent) }
                }
            }

            LaunchedEffect(Unit) {
                viewModel.onPermissionsUpdated()
            }

            DisposableEffect(state.settings.keepScreenOn, selectedTab) {
                if (state.settings.keepScreenOn && selectedTab == 0) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                onDispose {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            val requestPermissionsAction = {
                permissionLauncher.launch(BluetoothPermissionHelper.requiredRuntimePermissions())
            }

            val openBatterySettingsAction = {
                openBatteryOptimizationSettings()
            }

            @SuppressLint("MissingPermission")
            val requestDiscoverableAction = {
                if (!BluetoothPermissionHelper.hasBluetoothAdvertise(this)) {
                    val optional = BluetoothPermissionHelper.optionalDiscoverablePermissions()
                    if (optional.isNotEmpty()) {
                        discoverablePermLauncher.launch(optional)
                    }
                } else {
                    val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                        putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
                    }
                    runCatching { discoverableLauncher.launch(intent) }
                    Unit
                }
            }

            ScamBluetoothTheme {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ScamColors.BackgroundAnthracite)
                        .safeDrawingPadding(),
                    containerColor = ScamColors.BackgroundAnthracite,
                    bottomBar = {
                        if (!isTabletExpanded) {
                            NavigationBar(
                                containerColor = ScamColors.SurfaceGraphite,
                                contentColor = ScamColors.TextPrimary
                            ) {
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Icon(Icons.Rounded.Dashboard, contentDescription = null) },
                                    label = { Text("Dashboard") },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = ScamColors.ElectricBlue,
                                        indicatorColor = ScamColors.ElectricBlue,
                                        unselectedIconColor = ScamColors.TextSecondary,
                                        unselectedTextColor = ScamColors.TextSecondary
                                    )
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Icon(Icons.Rounded.Bluetooth, contentDescription = null) },
                                    label = { Text("Geräte") },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = ScamColors.ElectricBlue,
                                        indicatorColor = ScamColors.ElectricBlue,
                                        unselectedIconColor = ScamColors.TextSecondary,
                                        unselectedTextColor = ScamColors.TextSecondary
                                    )
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                    label = { Text("Einstellungen") },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = ScamColors.ElectricBlue,
                                        indicatorColor = ScamColors.ElectricBlue,
                                        unselectedIconColor = ScamColors.TextSecondary,
                                        unselectedTextColor = ScamColors.TextSecondary
                                    )
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (isTabletExpanded) {
                            NavigationRail(
                                containerColor = ScamColors.SurfaceGraphite,
                                contentColor = ScamColors.TextPrimary
                            ) {
                                NavigationRailItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Icon(Icons.Rounded.Dashboard, contentDescription = null) },
                                    label = { Text("Dashboard") },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = ScamColors.ElectricBlue,
                                        indicatorColor = ScamColors.ElectricBlue,
                                        unselectedIconColor = ScamColors.TextSecondary,
                                        unselectedTextColor = ScamColors.TextSecondary
                                    )
                                )
                                NavigationRailItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Icon(Icons.Rounded.Bluetooth, contentDescription = null) },
                                    label = { Text("Geräte") },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = ScamColors.ElectricBlue,
                                        indicatorColor = ScamColors.ElectricBlue,
                                        unselectedIconColor = ScamColors.TextSecondary,
                                        unselectedTextColor = ScamColors.TextSecondary
                                    )
                                )
                                NavigationRailItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                    label = { Text("Einstellungen") },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = Color.White,
                                        selectedTextColor = ScamColors.ElectricBlue,
                                        indicatorColor = ScamColors.ElectricBlue,
                                        unselectedIconColor = ScamColors.TextSecondary,
                                        unselectedTextColor = ScamColors.TextSecondary
                                    )
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            when (selectedTab) {
                                0 -> DashboardScreen(
                                    state = state,
                                    isTabletExpanded = isTabletExpanded,
                                    onSelectMode = viewModel::selectMode,
                                    onSelectInput = viewModel::selectInput,
                                    onSelectOutput = viewModel::selectOutput,
                                    onToggleRouting = viewModel::toggleRouting,
                                    onBridgeDirectionChanged = viewModel::setBridgeDirection,
                                    onToggleBridgeListening = viewModel::toggleBridgeListening,
                                    onConnectBridgePeer = viewModel::connectBridgeToPeer,
                                    onGainChanged = viewModel::setGains,
                                    onRequestPermissions = requestPermissionsAction,
                                    onOpenBatterySettings = openBatterySettingsAction,
                                    onRequestDiscoverable = requestDiscoverableAction,
                                    onDismissOnboarding = viewModel::dismissOnboarding,
                                    onDismissError = viewModel::clearError
                                )
                                1 -> DevicesScreen(
                                    state = state,
                                    onRefreshDevices = viewModel::refreshDevices
                                )
                                else -> SettingsScreen(
                                    state = state,
                                    onSampleRateChanged = viewModel::setSampleRate,
                                    onBufferPresetChanged = viewModel::setBufferPreset,
                                    onPreferExclusiveChanged = viewModel::setPreferExclusiveAudio,
                                    onDisconnectBehaviorChanged = viewModel::setDisconnectBehavior,
                                    onBridgeAutoReconnectChanged = viewModel::setBridgeAutoReconnect,
                                    onBackgroundMonitoringChanged = viewModel::setBackgroundMonitoring,
                                    onAutoStartOnBootChanged = viewModel::setAutoStartOnBoot,
                                    onShowTelemetryInNotifChanged = viewModel::setShowTelemetryInNotification,
                                    onKeepScreenOnChanged = viewModel::setKeepScreenOn,
                                    onCompactMetersChanged = viewModel::setCompactMeters,
                                    onShowDiagnosticsChanged = viewModel::setShowTechnicalDiagnostics,
                                    onOpenBatterySettings = openBatterySettingsAction,
                                    onStopBackgroundService = viewModel::stopBackgroundService
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onPermissionsUpdated()
    }

    @SuppressLint("BatteryLife")
    private fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }
    }
}
