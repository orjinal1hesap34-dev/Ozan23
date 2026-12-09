package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MatchRadarEntity
import com.example.engine.MatchPeriod
import com.example.engine.WeatherType
import com.example.ui.theme.AmberDim
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CyanDim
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
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MatchDetailScreen(
    item: MatchRadarUiItem,
    onClose: () -> Unit,
    onUpdateMatchPeriod: (MatchPeriod) -> Unit,
    onUpdateSquadWeather: (
        homeAttacker: Int,
        homePlaymaker: Int,
        homeDefenseGk: Int,
        awayAttacker: Int,
        awayPlaymaker: Int,
        awayDefenseGk: Int,
        weather: WeatherType,
        homeRed: Boolean,
        awayRed: Boolean,
        homePressure: Boolean,
        awayPressure: Boolean,
    ) -> Unit,
) {
    BackHandler { onClose() }

    val entity = item.entity
    val report = item.report
    val currentWeather = WeatherType.fromCode(entity.weatherCondition)

    fun commitUpdate(
        homeAtt: Int = entity.homeMissingAttacker,
        homePlay: Int = entity.homeMissingPlaymaker,
        homeDef: Int = entity.homeMissingDefenseGk,
        awayAtt: Int = entity.awayMissingAttacker,
        awayPlay: Int = entity.awayMissingPlaymaker,
        awayDef: Int = entity.awayMissingDefenseGk,
        weather: WeatherType = currentWeather,
        homeRed: Boolean = entity.homeMissingOrRedCard,
        awayRed: Boolean = entity.awayMissingOrRedCard,
        homePress: Boolean = entity.homePressureAttack,
        awayPress: Boolean = entity.awayPressureAttack,
    ) {
        onUpdateSquadWeather(
            homeAtt, homePlay, homeDef,
            awayAtt, awayPlay, awayDef,
            weather,
            homeRed, awayRed,
            homePress, awayPress,
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ObsidianBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TacticalSlate,
                    titleContentColor = TextPrimary,
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("match_detail_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cancel),
                            tint = ElectricEmerald,
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "${entity.homeTeam} ${entity.homeScore}-${entity.awayScore} ${entity.awayTeam}",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.match_detail_title),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 0. Match Period Selector Card
            item(key = "detail_period") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = TacticalSlate),
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Maç Devre Durumu (1. Yarı / 2. Yarı Ayrımı)",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MatchPeriod.entries.forEach { period ->
                                val selected = report.period == period
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdateMatchPeriod(period) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("period_chip_${period.code.lowercase()}"),
                                    label = { Text(period.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ElevatedSlate,
                                        labelColor = TextSecondary,
                                        selectedContainerColor = EmeraldDim,
                                        selectedLabelColor = ElectricEmerald,
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = BorderSlate,
                                        selectedBorderColor = ElectricEmerald,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            // 1. Weather Selector Card
            item(key = "detail_weather") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = TacticalSlate),
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.weather_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            WeatherType.entries.forEach { cond ->
                                val selected = currentWeather == cond
                                val (icon, accent, bg) = weatherVisuals(cond)
                                FilterChip(
                                    selected = selected,
                                    onClick = { commitUpdate(weather = cond) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("weather_chip_${cond.code.lowercase()}"),
                                    leadingIcon = {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    },
                                    label = { Text(cond.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = ElevatedSlate,
                                        labelColor = TextSecondary,
                                        iconColor = TextMuted,
                                        selectedContainerColor = bg,
                                        selectedLabelColor = accent,
                                        selectedLeadingIconColor = accent,
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selected,
                                        borderColor = BorderSlate,
                                        selectedBorderColor = accent,
                                    ),
                                )
                            }
                        }
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = ElevatedSlate,
                        ) {
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "Etki Çarpanları · Ev Hücum %.2fx · Dep Hücum %.2fx · Taç %.2fx · Kart Riski +%d%%",
                                    report.squadWeatherAdjustment.homeAttackMult,
                                    report.squadWeatherAdjustment.awayAttackMult,
                                    report.squadWeatherAdjustment.throwInMult,
                                    report.squadWeatherAdjustment.cardRiskAddPct.toInt(),
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanTelemetry,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }

            // 2. Positional Squad Absences Card
            item(key = "detail_squad") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = TacticalSlate),
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MedicalServices,
                                contentDescription = null,
                                tint = SignalAmber,
                            )
                            Text(
                                text = stringResource(R.string.squad_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                        }

                        TeamSquadAbsencesBlock(
                            teamName = entity.homeTeam,
                            accentColor = ElectricEmerald,
                            attackerCount = entity.homeMissingAttacker,
                            playmakerCount = entity.homeMissingPlaymaker,
                            defenseGkCount = entity.homeMissingDefenseGk,
                            hasRedCard = entity.homeMissingOrRedCard,
                            hasPressure = entity.homePressureAttack,
                            onAttackerChange = { commitUpdate(homeAtt = it) },
                            onPlaymakerChange = { commitUpdate(homePlay = it) },
                            onDefenseGkChange = { commitUpdate(homeDef = it) },
                            onToggleRed = { commitUpdate(homeRed = !entity.homeMissingOrRedCard) },
                            onTogglePressure = { commitUpdate(homePress = !entity.homePressureAttack) },
                            testPrefix = "home",
                        )

                        TeamSquadAbsencesBlock(
                            teamName = entity.awayTeam,
                            accentColor = CyanTelemetry,
                            attackerCount = entity.awayMissingAttacker,
                            playmakerCount = entity.awayMissingPlaymaker,
                            defenseGkCount = entity.awayMissingDefenseGk,
                            hasRedCard = entity.awayMissingOrRedCard,
                            hasPressure = entity.awayPressureAttack,
                            onAttackerChange = { commitUpdate(awayAtt = it) },
                            onPlaymakerChange = { commitUpdate(awayPlay = it) },
                            onDefenseGkChange = { commitUpdate(awayDef = it) },
                            onToggleRed = { commitUpdate(awayRed = !entity.awayMissingOrRedCard) },
                            onTogglePressure = { commitUpdate(awayPress = !entity.awayPressureAttack) },
                            testPrefix = "away",
                        )
                    }
                }
            }

            // 3. History & H2H Card
            item(key = "detail_history") {
                HistoryDetailCard(entity = entity)
            }

            // 4. Hidden Realized Markets & Active Predictions
            if (report.hiddenRealizedMarkets.isNotEmpty()) {
                item(key = "detail_hidden_markets") {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = ElevatedSlate,
                        border = BorderStroke(1.dp, BorderSlate),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                tint = SignalAmber,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Gerçekleştiği İçin Gizlenenler: ${report.hiddenRealizedMarkets.joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }

            item(key = "detail_active_header") {
                Text(
                    text = "Aktif (Henüz Gerçekleşmemiş) Tahminler",
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricEmerald,
                )
            }

            items(
                items = report.allActivePicks,
                key = { "detail_${it.id}" },
            ) { prediction ->
                RankedPredictionRow(prediction = prediction)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeamSquadAbsencesBlock(
    teamName: String,
    accentColor: Color,
    attackerCount: Int,
    playmakerCount: Int,
    defenseGkCount: Int,
    hasRedCard: Boolean,
    hasPressure: Boolean,
    onAttackerChange: (Int) -> Unit,
    onPlaymakerChange: (Int) -> Unit,
    onDefenseGkChange: (Int) -> Unit,
    onToggleRed: () -> Unit,
    onTogglePressure: () -> Unit,
    testPrefix: String,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = ElevatedSlate,
        border = BorderStroke(1.dp, BorderSlate),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = teamName,
                style = MaterialTheme.typography.titleSmall,
                color = accentColor,
                fontWeight = FontWeight.Bold,
            )
            PositionStepperRow(
                label = "As Golcü / Forvet (Gol Gücü↓)",
                count = attackerCount,
                onChange = onAttackerChange,
                testTag = "${testPrefix}_attacker",
            )
            PositionStepperRow(
                label = "Oyun Kurucu / Orta Saha",
                count = playmakerCount,
                onChange = onPlaymakerChange,
                testTag = "${testPrefix}_playmaker",
            )
            PositionStepperRow(
                label = "As Kaleci / Stoper (KG↑)",
                count = defenseGkCount,
                onChange = onDefenseGkChange,
                testTag = "${testPrefix}_defense",
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = hasRedCard,
                    onClick = onToggleRed,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    label = { Text("Kırmızı Kart (-1)") },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = TacticalSlate,
                        labelColor = TextSecondary,
                        selectedContainerColor = CrimsonDim,
                        selectedLabelColor = CrimsonAlert,
                    ),
                )
                FilterChip(
                    selected = hasPressure,
                    onClick = onTogglePressure,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    label = { Text("Yoğun Baskı / Atak") },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = TacticalSlate,
                        labelColor = TextSecondary,
                        selectedContainerColor = EmeraldDim,
                        selectedLabelColor = ElectricEmerald,
                    ),
                )
            }
        }
    }
}

@Composable
private fun PositionStepperRow(
    label: String,
    count: Int,
    onChange: (Int) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            IconButton(
                onClick = { onChange((count - 1).coerceAtLeast(0)) },
                enabled = count > 0,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${testTag}_minus"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Azalt",
                    tint = if (count > 0) SignalAmber else TextMuted,
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (count > 0) AmberDim else TacticalSlate,
                border = BorderStroke(1.dp, if (count > 0) SignalAmber else BorderSlate),
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (count > 0) SignalAmber else TextSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            IconButton(
                onClick = { onChange((count + 1).coerceAtMost(3)) },
                enabled = count < 3,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("${testTag}_plus"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Artır",
                    tint = if (count < 3) ElectricEmerald else TextMuted,
                )
            }
        }
    }
}

@Composable
private fun HistoryDetailCard(entity: MatchRadarEntity) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = TacticalSlate),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = SignalAmber,
                )
                Text(
                    text = stringResource(R.string.history_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
            }
            if (!entity.hasHistoryData && entity.homeFormText.isNullOrBlank()) {
                Text(
                    text = "Henüz geçmiş/H2H taraması yapılmadı. Maçın form veya H2H sekmesini açıp kayan panelden [Geçmiş Tara] butonuna basın.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            } else {
                if (!entity.homeFormText.isNullOrBlank() || !entity.awayFormText.isNullOrBlank()) {
                    Text(
                        text = "${entity.homeTeam}: ${entity.homeFormText ?: "-"}  |  ${entity.awayTeam}: ${entity.awayFormText ?: "-"}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = ElectricEmerald,
                    )
                }
                if (entity.homeAvgGoalsScored != null || entity.awayAvgGoalsScored != null) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "Gol Ortalaması · Ev: %.2f (Yediği: %.2f) · Dep: %.2f (Yediği: %.2f)",
                            entity.homeAvgGoalsScored ?: 0.0,
                            entity.homeAvgGoalsConceded ?: 0.0,
                            entity.awayAvgGoalsScored ?: 0.0,
                            entity.awayAvgGoalsConceded ?: 0.0,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }
                if (entity.h2hMatchesCount > 0) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "Aralarında (%d maç): %dG - %dB - %dM · Ort %.2f Gol · KG %%%d",
                            entity.h2hMatchesCount,
                            entity.h2hHomeWins,
                            entity.h2hDraws,
                            entity.h2hAwayWins,
                            entity.h2hAvgTotalGoals ?: 0.0,
                            entity.h2hBttsRatePct ?: 0,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyanTelemetry,
                    )
                }
                if (entity.historySummaryText.isNotBlank()) {
                    Text(
                        text = entity.historySummaryText,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

private fun weatherVisuals(cond: WeatherType): Triple<ImageVector, Color, Color> = when (cond) {
    WeatherType.NORMAL -> Triple(Icons.Rounded.WbSunny, ElectricEmerald, EmeraldDim)
    WeatherType.RAINY_HEAVY -> Triple(Icons.Rounded.WaterDrop, CyanTelemetry, CyanDim)
    WeatherType.WINDY -> Triple(Icons.Rounded.Air, SignalAmber, AmberDim)
    WeatherType.SNOWY_COLD -> Triple(Icons.Rounded.AcUnit, CrimsonAlert, CrimsonDim)
}
