package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AmberDim
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.ElectricEmerald
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun RadarScreen(
    uiState: RadarUiState,
    isFloatingServiceRunning: Boolean,
    hasOverlayPermission: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onToggleFloatingRadar: () -> Unit,
    onPickScreenshotScan: () -> Unit,
    onSubmitTextScan: (String) -> Unit,
    onSelectTab: (RadarTab) -> Unit,
    onToggleHomeRed: (com.example.data.local.MatchRadarEntity) -> Unit,
    onToggleAwayRed: (com.example.data.local.MatchRadarEntity) -> Unit,
    onToggleInjury: (com.example.data.local.MatchRadarEntity) -> Unit,
    onDeleteMatch: (String) -> Unit,
    onDismissBanner: () -> Unit,
) {
    var showTextScanDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = uiState.selectedTab != RadarTab.LIVE_RADAR) {
        onSelectTab(RadarTab.LIVE_RADAR)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                containerColor = TacticalSlate,
                tonalElevation = 0.dp,
            ) {
                NavigationBarItem(
                    selected = uiState.selectedTab == RadarTab.LIVE_RADAR,
                    onClick = { onSelectTab(RadarTab.LIVE_RADAR) },
                    modifier = Modifier.testTag("tab_live_radar"),
                    icon = {
                        Icon(
                            imageVector = if (uiState.selectedTab == RadarTab.LIVE_RADAR) {
                                Icons.Rounded.Radar
                            } else {
                                Icons.Outlined.Radar
                            },
                            contentDescription = stringResource(R.string.tab_live_radar),
                        )
                    },
                    label = { Text(stringResource(R.string.tab_live_radar)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = ElectricEmerald,
                        selectedTextColor = ElectricEmerald,
                        indicatorColor = EmeraldDim,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary,
                    ),
                )
                NavigationBarItem(
                    selected = uiState.selectedTab == RadarTab.ODDS_CHANGES,
                    onClick = { onSelectTab(RadarTab.ODDS_CHANGES) },
                    modifier = Modifier.testTag("tab_odds_changes"),
                    icon = {
                        BadgedBox(
                            badge = {
                                if (uiState.sharpDropAlertCount > 0) {
                                    Badge(containerColor = CrimsonAlert) {
                                        Text(
                                            text = uiState.sharpDropAlertCount.toString(),
                                            color = TextPrimary,
                                        )
                                    }
                                }
                            },
                        ) {
                            Icon(
                                imageVector = if (uiState.selectedTab == RadarTab.ODDS_CHANGES) {
                                    Icons.Rounded.TrendingDown
                                } else {
                                    Icons.Outlined.TrendingDown
                                },
                                contentDescription = stringResource(R.string.tab_odds_changes),
                            )
                        }
                    },
                    label = { Text(stringResource(R.string.tab_odds_changes)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SignalAmber,
                        selectedTextColor = SignalAmber,
                        indicatorColor = AmberDim,
                        unselectedIconColor = TextSecondary,
                        unselectedTextColor = TextSecondary,
                    ),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "command_header") {
                    RadarCommandHeader(
                        isFloatingRunning = isFloatingServiceRunning,
                        hasOverlayPermission = hasOverlayPermission,
                        isScanning = uiState.isScanning,
                        onRequestOverlayPermission = onRequestOverlayPermission,
                        onToggleFloatingRadar = onToggleFloatingRadar,
                        onPickScreenshotScan = onPickScreenshotScan,
                        onOpenTextScan = { showTextScanDialog = true },
                    )
                }

                if (uiState.statusBanner != null) {
                    item(key = "status_banner") {
                        StatusBannerCard(
                            message = uiState.statusBanner,
                            isError = uiState.isErrorBanner,
                            onDismiss = onDismissBanner,
                        )
                    }
                }

                when (uiState.selectedTab) {
                    RadarTab.LIVE_RADAR -> {
                        if (uiState.matches.isEmpty()) {
                            item(key = "empty_radar") {
                                EmptyRadarCard(
                                    title = stringResource(R.string.empty_radar_title),
                                    description = stringResource(R.string.empty_radar_desc),
                                )
                            }
                        } else {
                            items(
                                items = uiState.matches,
                                key = { it.entity.matchKey },
                            ) { item ->
                                MatchRadarCard(
                                    item = item,
                                    onToggleHomeRed = { onToggleHomeRed(item.entity) },
                                    onToggleAwayRed = { onToggleAwayRed(item.entity) },
                                    onToggleInjury = { onToggleInjury(item.entity) },
                                    onDelete = { onDeleteMatch(item.entity.matchKey) },
                                )
                            }
                        }
                    }

                    RadarTab.ODDS_CHANGES -> {
                        item(key = "odds_summary_strip") {
                            OddsSummaryStrip(
                                trackedCount = uiState.matches.size,
                                sharpDropCount = uiState.sharpDropAlertCount,
                                totalScans = uiState.history.size,
                            )
                        }
                        if (uiState.history.isEmpty()) {
                            item(key = "empty_changes") {
                                EmptyRadarCard(
                                    title = stringResource(R.string.empty_changes_title),
                                    description = stringResource(R.string.empty_changes_desc),
                                )
                            }
                        } else {
                            items(
                                items = uiState.history,
                                key = { it.id },
                            ) { entry ->
                                OddsHistoryCard(entry = entry)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showTextScanDialog) {
        TextScannerDialog(
            onDismiss = { showTextScanDialog = false },
            onSubmit = { rawText ->
                showTextScanDialog = false
                onSubmitTextScan(rawText)
            },
        )
    }
}

@Composable
private fun RadarCommandHeader(
    isFloatingRunning: Boolean,
    hasOverlayPermission: Boolean,
    isScanning: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onToggleFloatingRadar: () -> Unit,
    onPickScreenshotScan: () -> Unit,
    onOpenTextScan: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = TacticalSlate),
        border = BorderStroke(1.dp, if (isFloatingRunning) ElectricEmerald else BorderSlate),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_radar_hero),
                contentDescription = stringResource(R.string.cd_radar_hero),
                contentScale = ContentScale.Crop,
                alpha = 0.25f,
                modifier = Modifier.matchParentSize(),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                TacticalSlate.copy(alpha = 0.7f),
                                TacticalSlate.copy(alpha = 0.95f),
                            ),
                        ),
                    ),
            )
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = stringResource(R.string.subtitle_offline_engine),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (isFloatingRunning) EmeraldDim else ElevatedSlate,
                        border = BorderStroke(
                            1.dp,
                            if (isFloatingRunning) ElectricEmerald else BorderSlate,
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isFloatingRunning) ElectricEmerald else TextMuted),
                            )
                            Text(
                                text = stringResource(
                                    if (isFloatingRunning) R.string.radar_active_badge
                                    else R.string.radar_standby_badge,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isFloatingRunning) ElectricEmerald else TextSecondary,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (!hasOverlayPermission) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = AmberDim,
                        border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = null,
                                    tint = SignalAmber,
                                )
                                Text(
                                    text = stringResource(R.string.overlay_permission_needed),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SignalAmber,
                                )
                            }
                            TextButton(
                                onClick = onRequestOverlayPermission,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("grant_overlay_permission_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.overlay_permission_grant),
                                    color = SignalAmber,
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }

                Button(
                    onClick = onToggleFloatingRadar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("toggle_floating_radar_button"),
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isFloatingRunning) CrimsonAlert else ElectricEmerald,
                        contentColor = if (isFloatingRunning) TextPrimary else ObsidianBg,
                    ),
                ) {
                    Icon(
                        imageVector = if (isFloatingRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(R.string.cd_scan_button),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isFloatingRunning) R.string.radar_stop_button
                            else R.string.radar_start_button,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onPickScreenshotScan,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("scan_image_button"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ImageSearch,
                            contentDescription = null,
                            tint = CyanTelemetry,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.scan_from_image_button),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 1,
                        )
                    }
                    OutlinedButton(
                        onClick = onOpenTextScan,
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("scan_text_button"),
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = ElectricEmerald,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.scan_from_text_button),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 1,
                        )
                    }
                }

                AnimatedVisibility(visible = isScanning) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = ElectricEmerald,
                            trackColor = BorderSlate,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBannerCard(
    message: String,
    isError: Boolean,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = if (isError) CrimsonDim else EmeraldDim,
        border = BorderStroke(1.dp, if (isError) CrimsonAlert else ElectricEmerald),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) CrimsonAlert else ElectricEmerald,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.cancel),
                    tint = if (isError) CrimsonAlert else ElectricEmerald,
                )
            }
        }
    }
}

@Composable
private fun OddsSummaryStrip(
    trackedCount: Int,
    sharpDropCount: Int,
    totalScans: Int,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SummaryMetricTile(
            title = "Takip",
            value = trackedCount.toString(),
            accent = CyanTelemetry,
            modifier = Modifier.weight(1f),
        )
        SummaryMetricTile(
            title = "%8+ Alarm",
            value = sharpDropCount.toString(),
            accent = if (sharpDropCount > 0) CrimsonAlert else TextSecondary,
            modifier = Modifier.weight(1f),
        )
        SummaryMetricTile(
            title = "Tarama",
            value = totalScans.toString(),
            accent = ElectricEmerald,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SummaryMetricTile(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = TacticalSlate,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                ),
                color = accent,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
private fun EmptyRadarCard(
    title: String,
    description: String,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = TacticalSlate),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Radar,
                contentDescription = null,
                tint = ElectricEmerald,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TextScannerDialog(
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var inputText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = TacticalSlate,
        title = {
            Text(
                text = stringResource(R.string.text_scanner_dialog_title),
                color = TextPrimary,
            )
        },
        text = {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.text_scanner_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                    )
                },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("raw_text_scan_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(inputText) },
                enabled = inputText.isNotBlank(),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_text_scan_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricEmerald,
                    contentColor = ObsidianBg,
                ),
            ) {
                Text(stringResource(R.string.scan_and_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize(),
            ) {
                Text(stringResource(R.string.cancel), color = TextSecondary)
            }
        },
    )
}
