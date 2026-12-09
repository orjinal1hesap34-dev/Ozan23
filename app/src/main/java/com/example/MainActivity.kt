package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.service.FloatingRadarService
import com.example.ui.RadarScreen
import com.example.ui.RadarViewModel
import com.example.ui.theme.OranRadarTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            OranRadarTheme {
                val viewModel: RadarViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val isServiceRunning by FloatingRadarService.isRunning.collectAsStateWithLifecycle()

                var hasOverlayPermission by remember {
                    mutableStateOf(Settings.canDrawOverlays(this))
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            hasOverlayPermission = Settings.canDrawOverlays(this@MainActivity)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                val overlaySettingsLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult(),
                ) {
                    hasOverlayPermission = Settings.canDrawOverlays(this)
                }

                val projectionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult(),
                ) { result ->
                    val data = result.data
                    if (result.resultCode == RESULT_OK && data != null) {
                        FloatingRadarService.startWithProjection(
                            context = this,
                            resultCode = result.resultCode,
                            data = data,
                        )
                    }
                }

                val requestMediaProjection: () -> Unit = {
                    val manager =
                        getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    projectionLauncher.launch(manager.createScreenCaptureIntent())
                }

                val notificationPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission(),
                ) {
                    requestMediaProjection()
                }

                val photoPickerLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.PickVisualMedia(),
                ) { uri ->
                    if (uri != null) {
                        viewModel.scanImageUri(uri)
                    }
                }

                RadarScreen(
                    uiState = uiState,
                    isFloatingServiceRunning = isServiceRunning,
                    hasOverlayPermission = hasOverlayPermission,
                    onRequestOverlayPermission = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName"),
                        )
                        overlaySettingsLauncher.launch(intent)
                    },
                    onOpenAccessibilitySettings = {
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    },
                    onToggleFloatingRadar = {
                        if (isServiceRunning) {
                            FloatingRadarService.stop(this)
                        } else if (!hasOverlayPermission) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName"),
                            )
                            overlaySettingsLauncher.launch(intent)
                        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            ContextCompat.checkSelfPermission(
                                this,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(
                                Manifest.permission.POST_NOTIFICATIONS,
                            )
                        } else {
                            requestMediaProjection()
                        }
                    },
                    onSelectScanMode = viewModel::selectScanMode,
                    onPickScreenshotScan = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.ImageOnly,
                            ),
                        )
                    },
                    onSubmitTextScan = { rawText, mode ->
                        viewModel.scanRawText(rawText, mode)
                    },
                    onSelectTab = viewModel::selectTab,
                    onToggleFlag = viewModel::toggleTacticalFlag,
                    onOpenDetail = viewModel::openMatchDetail,
                    onCloseDetail = viewModel::closeMatchDetail,
                    onUpdateSquadWeather = { entity, hAtt, hPlay, hDef, aAtt, aPlay, aDef, weather, hRed, aRed, hPress, aPress ->
                        viewModel.updateSquadAndWeather(
                            entity = entity,
                            homeAttacker = hAtt,
                            homePlaymaker = hPlay,
                            homeDefenseGk = hDef,
                            awayAttacker = aAtt,
                            awayPlaymaker = aPlay,
                            awayDefenseGk = aDef,
                            weather = weather,
                            homeRed = hRed,
                            awayRed = aRed,
                            homePressure = hPress,
                            awayPressure = aPress,
                        )
                    },
                    onUpdateMatchPeriod = viewModel::updateMatchPeriod,
                    onDeleteMatch = viewModel::deleteMatch,
                    onSetAutoScanEnabled = viewModel::setAutoScanEnabled,
                    onSetAutoScanInterval = viewModel::setAutoScanInterval,
                    onSetSignalThreshold = viewModel::setSignalConfidenceThreshold,
                    onSetVibrationEnabled = viewModel::setVibrationEnabled,
                    onSetSoundEnabled = viewModel::setSoundEnabled,
                    onSetPreferAccessibility = viewModel::setPreferAccessibility,
                    onTestAlerts = viewModel::testAlerts,
                    onDismissBanner = viewModel::dismissBanner,
                )
            }
        }
    }
}
