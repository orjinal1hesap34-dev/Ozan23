package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MatchRadarEntity
import com.example.data.local.OddsHistoryEntity
import com.example.engine.AnalysisMode
import com.example.engine.MasterDecisionReport
import com.example.engine.MatchPeriod
import com.example.engine.PickCategory
import com.example.engine.PredictionPick
import com.example.engine.ValueOpportunity
import com.example.ui.theme.AmberDim
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.CyanDim
import com.example.ui.theme.CyanTelemetry
import com.example.ui.theme.ElectricEmerald
import com.example.ui.theme.ElevatedSlate
import com.example.ui.theme.EmeraldDim
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CardMarketFilter(val label: String, val category: PickCategory?) {
    ALL("Tümü", null),
    MS("MS 1/X/2", PickCategory.MATCH_RESULT),
    NEXT_GOAL("Devre / Gol", PickCategory.HALF_TIME_NEXT_GOAL),
    GOALS("Gol & 3+", PickCategory.GOALS),
    CORNER("Korner", PickCategory.CORNER),
    THROWIN("Taç", PickCategory.THROW_IN),
    CARD("Kırmızı Kart", PickCategory.CARD),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchRadarCard(
    item: MatchRadarUiItem,
    onToggleFlag: (TacticalFlagType) -> Unit,
    onOpenDetail: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entity = item.entity
    val report: MasterDecisionReport = item.report
    var activeFilter by remember(entity.matchKey) { mutableStateOf(CardMarketFilter.ALL) }

    val hasContradiction = report.valueOpportunities.isNotEmpty()
    val borderColor by animateColorAsState(
        targetValue = when {
            report.sharpDropAlert -> CrimsonAlert.copy(alpha = 0.8f)
            hasContradiction -> SignalAmber.copy(alpha = 0.85f)
            report.analysisMode == AnalysisMode.FUSION_COMBINED -> ElectricEmerald.copy(alpha = 0.65f)
            else -> BorderSlate
        },
        animationSpec = spring(),
        label = "card_border",
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("match_card_${entity.matchKey}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = TacticalSlate),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header row: Period / Minute + Analysis Mode Badge + %8+ sharp drop alert + delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val periodBadgeText = when {
                        report.period == MatchPeriod.HALF_TIME -> "DEVRE ARASI"
                        report.period != MatchPeriod.PRE_MATCH && entity.minute > 0 -> "${entity.minute}' · ${report.period.label.uppercase(Locale.getDefault())}"
                        else -> report.period.label.uppercase(Locale.getDefault())
                    }
                    StatusBadge(
                        text = periodBadgeText,
                        containerColor = if (report.period != MatchPeriod.PRE_MATCH) EmeraldDim else ElevatedSlate,
                        contentColor = if (report.period != MatchPeriod.PRE_MATCH) ElectricEmerald else TextSecondary,
                    )
                    AnalysisModeBadge(mode = report.analysisMode)
                    if (entity.lastScanSource.isNotBlank()) {
                        StatusBadge(
                            text = entity.lastScanSource,
                            containerColor = ElevatedSlate,
                            contentColor = CyanTelemetry,
                        )
                    }
                    if (report.sharpDropAlert) {
                        StatusBadge(
                            text = stringResource(R.string.alert_drop_eight_percent),
                            containerColor = CrimsonDim,
                            contentColor = CrimsonAlert,
                            leadingIcon = Icons.AutoMirrored.Rounded.TrendingDown,
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_match_button_${entity.matchKey}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.delete_match_desc),
                        tint = TextMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Team names & Score
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entity.homeTeam,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entity.awayTeam,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = ElevatedSlate,
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Text(
                        text = "${entity.homeScore} - ${entity.awayScore}",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                        ),
                        color = ElectricEmerald,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 1X2 Odds Tiles (when odds scanned) OR Stats-only 1X2 dominance tiles
            val homeOdd = entity.currentHomeOdd
            val drawOdd = entity.currentDrawOdd
            val awayOdd = entity.currentAwayOdd
            if (entity.hasOddsData && homeOdd != null && drawOdd != null && awayOdd != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OddTile(
                        label = "MS 1",
                        openingOdd = entity.openingHomeOdd ?: homeOdd,
                        currentOdd = homeOdd,
                        dropPct = entity.homeDropPercent,
                        truePct = report.trueHomePct,
                        modifier = Modifier.weight(1f),
                    )
                    OddTile(
                        label = "MS X",
                        openingOdd = entity.openingDrawOdd ?: drawOdd,
                        currentOdd = drawOdd,
                        dropPct = entity.drawDropPercent,
                        truePct = report.trueDrawPct,
                        modifier = Modifier.weight(1f),
                    )
                    OddTile(
                        label = "MS 2",
                        openingOdd = entity.openingAwayOdd ?: awayOdd,
                        currentOdd = awayOdd,
                        dropPct = entity.awayDropPercent,
                        truePct = report.trueAwayPct,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                StatsOnlyProbabilityStrip(
                    trueHomePct = report.trueHomePct,
                    trueDrawPct = report.trueDrawPct,
                    trueAwayPct = report.trueAwayPct,
                )
            }

            // Scanned Match Stats Summary (when stats scanned)
            if (entity.hasStatsData) {
                Spacer(modifier = Modifier.height(10.dp))
                ScannedStatsSummaryGrid(entity = entity)
            }

            // History & Squad/Weather Summary strip
            if (entity.hasHistoryData && entity.historySummaryText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = AmberDim.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = entity.historySummaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                        )
                    }
                }
            }

            if (report.squadWeatherAdjustment.plainNotes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = ElevatedSlate,
                    border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.4f)),
                ) {
                    Text(
                        text = "Kadro & Hava: ${report.squadWeatherAdjustment.summaryText}",
                        style = MaterialTheme.typography.labelSmall,
                        color = SignalAmber,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }

            // Auto-Scan Momentum / Trend strip (last 3-5 scans)
            if (entity.momentumSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("momentum_summary_${entity.matchKey}"),
                    shape = MaterialTheme.shapes.small,
                    color = CyanDim.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, CyanTelemetry.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = CyanTelemetry,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Trend İvmesi: ${entity.momentumSummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextPrimary,
                        )
                    }
                }
            }

            // Value Opportunities
            if (report.valueOpportunities.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    report.valueOpportunities.forEach { alert ->
                        FusionValueAlertBanner(alert = alert)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // TOP FEATURED PICK ("En Yüksek Güvenli Tahmin")
            TopFeaturedPickBanner(topPick = report.topRecommendation)

            Spacer(modifier = Modifier.height(14.dp))

            // One-tap Tactical Selectors: Sakatlık / Kırmızı Kart / Baskı-Atak
            Text(
                text = stringResource(R.string.tactical_selectors_label),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TacticalChip(
                    selected = entity.homeInjuryImpact,
                    label = stringResource(R.string.flag_home_injury),
                    icon = Icons.Rounded.LocalHospital,
                    activeColor = SignalAmber,
                    activeContainer = AmberDim,
                    onClick = { onToggleFlag(TacticalFlagType.HOME_INJURY) },
                    testTag = "flag_home_injury_${entity.matchKey}",
                )
                TacticalChip(
                    selected = entity.awayInjuryImpact,
                    label = stringResource(R.string.flag_away_injury),
                    icon = Icons.Rounded.LocalHospital,
                    activeColor = SignalAmber,
                    activeContainer = AmberDim,
                    onClick = { onToggleFlag(TacticalFlagType.AWAY_INJURY) },
                    testTag = "flag_away_injury_${entity.matchKey}",
                )
                TacticalChip(
                    selected = entity.homeMissingOrRedCard,
                    label = stringResource(R.string.flag_home_red),
                    icon = Icons.Rounded.PersonOff,
                    activeColor = CrimsonAlert,
                    activeContainer = CrimsonDim,
                    onClick = { onToggleFlag(TacticalFlagType.HOME_RED) },
                    testTag = "flag_home_red_${entity.matchKey}",
                )
                TacticalChip(
                    selected = entity.awayMissingOrRedCard,
                    label = stringResource(R.string.flag_away_red),
                    icon = Icons.Rounded.PersonOff,
                    activeColor = CrimsonAlert,
                    activeContainer = CrimsonDim,
                    onClick = { onToggleFlag(TacticalFlagType.AWAY_RED) },
                    testTag = "flag_away_red_${entity.matchKey}",
                )
                TacticalChip(
                    selected = entity.homePressureAttack,
                    label = stringResource(R.string.flag_home_pressure),
                    icon = Icons.Rounded.Speed,
                    activeColor = ElectricEmerald,
                    activeContainer = EmeraldDim,
                    onClick = { onToggleFlag(TacticalFlagType.HOME_PRESSURE) },
                    testTag = "flag_home_pressure_${entity.matchKey}",
                )
                TacticalChip(
                    selected = entity.awayPressureAttack,
                    label = stringResource(R.string.flag_away_pressure),
                    icon = Icons.Rounded.Speed,
                    activeColor = CyanTelemetry,
                    activeContainer = CyanDim,
                    onClick = { onToggleFlag(TacticalFlagType.AWAY_PRESSURE) },
                    testTag = "flag_away_pressure_${entity.matchKey}",
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onOpenDetail,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("open_detail_${entity.matchKey}"),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, CyanTelemetry.copy(alpha = 0.55f)),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = CyanTelemetry,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.match_detail_button),
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanTelemetry,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = BorderSlate)
            Spacer(modifier = Modifier.height(12.dp))

            // Robot Category Filter Strip inside the match card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CardMarketFilter.entries.forEach { filter ->
                    val selected = activeFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { activeFilter = filter },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("filter_${filter.name.lowercase()}_${entity.matchKey}"),
                        label = {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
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

            Spacer(modifier = Modifier.height(10.dp))

            if ((activeFilter == CardMarketFilter.GOALS || activeFilter == CardMarketFilter.ALL) &&
                (report.showHomeThreePlus || report.showAwayThreePlus)
            ) {
                IndividualThreePlusGoalsStrip(
                    homeTeam = entity.homeTeam,
                    awayTeam = entity.awayTeam,
                    showHome = report.showHomeThreePlus,
                    showAway = report.showAwayThreePlus,
                    homeThreePlusPct = report.homeThreePlusPct,
                    awayThreePlusPct = report.awayThreePlusPct,
                    expectedHomeRemaining = report.expectedRemainingHomeGoals,
                    expectedAwayRemaining = report.expectedRemainingAwayGoals,
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            if (report.hiddenRealizedMarkets.isNotEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = ElevatedSlate.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, BorderSlate),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Gerçekleşen / kapanan gizlendi: ${report.hiddenRealizedMarkets.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            val filteredPredictions = if (activeFilter.category == null) {
                report.allActivePicks
            } else {
                report.allActivePicks.filter { it.category == activeFilter.category }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filteredPredictions.forEach { prediction ->
                    RankedPredictionRow(prediction = prediction)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Plain Turkish Summary Footer
            Surface(
                shape = MaterialTheme.shapes.small,
                color = ElevatedSlate.copy(alpha = 0.7f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = ElectricEmerald,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = report.plainSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnalysisModeBadge(mode: AnalysisMode) {
    val (bg, fg, icon) = when (mode) {
        AnalysisMode.FUSION_COMBINED -> Triple(EmeraldDim, ElectricEmerald, Icons.Rounded.AutoAwesome)
        AnalysisMode.STATS_ONLY -> Triple(CyanDim, CyanTelemetry, Icons.Rounded.BarChart)
        AnalysisMode.HISTORY_ONLY -> Triple(AmberDim, SignalAmber, Icons.Rounded.History)
        AnalysisMode.ODDS_ONLY -> Triple(ElevatedSlate, TextSecondary, null)
    }
    StatusBadge(
        text = mode.displayName,
        containerColor = bg,
        contentColor = fg,
        leadingIcon = icon,
    )
}

@Composable
private fun StatsOnlyProbabilityStrip(
    trueHomePct: Int,
    trueDrawPct: Int,
    trueAwayPct: Int,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = ElevatedSlate,
        border = BorderStroke(1.dp, CyanTelemetry.copy(alpha = 0.4f)),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("MS 1 Gücü: %$trueHomePct", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                Text("MS X: %$trueDrawPct", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                Text("MS 2 Gücü: %$trueAwayPct", style = MaterialTheme.typography.labelMedium, color = CyanTelemetry)
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "İpucu: Oranlar sekmesini de taratarak birleşik analiz ve fırsat uyarılarını açın.",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScannedStatsSummaryGrid(entity: MatchRadarEntity) {
    val items = buildList {
        if (entity.homePossessionPct != null && entity.awayPossessionPct != null) {
            add("Oynama" to "%${entity.homePossessionPct} - %${entity.awayPossessionPct}")
        }
        if (entity.homeShots != null && entity.awayShots != null) {
            add("Şut" to "${entity.homeShots} - ${entity.awayShots}")
        }
        if (entity.homeShotsOnTarget != null && entity.awayShotsOnTarget != null) {
            add("İsabetli" to "${entity.homeShotsOnTarget} - ${entity.awayShotsOnTarget}")
        }
        if (entity.homeDangerousAttacks != null && entity.awayDangerousAttacks != null) {
            add("Teh. Atak" to "${entity.homeDangerousAttacks} - ${entity.awayDangerousAttacks}")
        }
        if (entity.liveHomeCorners != null && entity.liveAwayCorners != null) {
            add("Korner" to "${entity.liveHomeCorners} - ${entity.liveAwayCorners}")
        }
        if (entity.homeFouls != null && entity.awayFouls != null) {
            add("Faul" to "${entity.homeFouls} - ${entity.awayFouls}")
        }
        if (entity.homeXg != null && entity.awayXg != null) {
            add("Gol Beklentisi" to String.format(Locale.US, "%.2f - %.2f", entity.homeXg, entity.awayXg))
        }
        if (entity.homeYellowCards > 0 || entity.awayYellowCards > 0) {
            add("Sarı" to "${entity.homeYellowCards} - ${entity.awayYellowCards}")
        }
        if (!entity.homeFormText.isNullOrBlank() && !entity.awayFormText.isNullOrBlank()) {
            add("Form" to "${entity.homeFormText} / ${entity.awayFormText}")
        }
    }
    if (items.isEmpty()) return

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scanned_stats_grid_${entity.matchKey}"),
        shape = MaterialTheme.shapes.small,
        color = ElevatedSlate.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, CyanTelemetry.copy(alpha = 0.35f)),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.BarChart,
                    contentDescription = null,
                    tint = CyanTelemetry,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = "TARANAN MAÇ İSTATİSTİKLERİ",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanTelemetry,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.forEach { (label, value) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = TacticalSlate,
                        border = BorderStroke(1.dp, BorderSlate),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                            Text(
                                text = value,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FusionValueAlertBanner(alert: ValueOpportunity) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("fusion_value_alert_${alert.predictionId}"),
        shape = MaterialTheme.shapes.small,
        color = AmberDim.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, SignalAmber),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = SignalAmber,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.fusion_value_title),
                    style = MaterialTheme.typography.labelSmall,
                    color = SignalAmber,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = alert.plainDetail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun TopFeaturedPickBanner(topPick: PredictionPick) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("top_featured_pick_${topPick.id}"),
        shape = MaterialTheme.shapes.medium,
        color = EmeraldDim.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, ElectricEmerald),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ConfidenceGauge(
                score = topPick.confidenceScore,
                modifier = Modifier.size(68.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = ElectricEmerald,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = stringResource(R.string.top_pick_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricEmerald,
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = topPick.pickLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = topPick.plainReason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun IndividualThreePlusGoalsStrip(
    homeTeam: String,
    awayTeam: String,
    showHome: Boolean,
    showAway: Boolean,
    homeThreePlusPct: Int,
    awayThreePlusPct: Int,
    expectedHomeRemaining: Double,
    expectedAwayRemaining: Double,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = ElevatedSlate,
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showHome) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$homeTeam 3+ Gol",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = String.format(Locale.US, "%%%d · Kalan beklenti %.1f", homeThreePlusPct, expectedHomeRemaining),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (homeThreePlusPct >= 45) ElectricEmerald else TextPrimary,
                    )
                }
            }
            if (showAway) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$awayTeam 3+ Gol",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = String.format(Locale.US, "%%%d · Kalan beklenti %.1f", awayThreePlusPct, expectedAwayRemaining),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (awayThreePlusPct >= 45) CyanTelemetry else TextPrimary,
                    )
                }
            }
        }
    }
}

@Composable
fun RankedPredictionRow(prediction: PredictionPick) {
    val badgeColor = when {
        prediction.confidenceScore >= 75 -> ElectricEmerald
        prediction.confidenceScore >= 58 -> CyanTelemetry
        else -> SignalAmber
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = ElevatedSlate.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${prediction.category.displayName} · ${prediction.marketTitle}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
                Text(
                    text = prediction.pickLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = prediction.plainReason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = obsidianDarkChip(badgeColor),
                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.65f)),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "%${prediction.confidenceScore}",
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                    )
                    Text(
                        text = "GÜVEN",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}

private fun obsidianDarkChip(accent: Color): Color = when (accent) {
    ElectricEmerald -> EmeraldDim
    CyanTelemetry -> CyanDim
    else -> AmberDim
}

@Composable
private fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    leadingIcon: ImageVector? = null,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(13.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun OddTile(
    label: String,
    openingOdd: Double,
    currentOdd: Double,
    dropPct: Double,
    truePct: Int,
    modifier: Modifier = Modifier,
) {
    val isSharpDrop = dropPct >= 8.0
    val isMinorDrop = dropPct >= 3.0 && !isSharpDrop
    val borderColor = when {
        isSharpDrop -> CrimsonAlert.copy(alpha = 0.8f)
        isMinorDrop -> SignalAmber.copy(alpha = 0.6f)
        else -> BorderSlate
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = ElevatedSlate,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "$label · %$truePct",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = String.format(Locale.US, "%.2f", currentOdd),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                ),
                color = when {
                    isSharpDrop -> CrimsonAlert
                    isMinorDrop -> SignalAmber
                    else -> TextPrimary
                },
            )
            Text(
                text = if (dropPct >= 0.5) {
                    String.format(Locale.US, "Açılış %.2f (-%.1f%%)", openingOdd, dropPct)
                } else {
                    String.format(Locale.US, "Açılış %.2f", openingOdd)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (isSharpDrop) CrimsonAlert else TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TacticalChip(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    activeColor: Color,
    activeContainer: Color,
    onClick: () -> Unit,
    testTag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag),
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = ElevatedSlate,
            labelColor = TextSecondary,
            iconColor = TextMuted,
            selectedContainerColor = activeContainer,
            selectedLabelColor = activeColor,
            selectedLeadingIconColor = activeColor,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = BorderSlate,
            selectedBorderColor = activeColor,
        ),
    )
}

@Composable
private fun ConfidenceGauge(
    score: Int,
    modifier: Modifier = Modifier,
) {
    val sweepFraction by animateFloatAsState(
        targetValue = (score / 100f).coerceIn(0f, 1f),
        animationSpec = spring(),
        label = "confidence_sweep",
    )
    val gaugeColor = when {
        score >= 75 -> ElectricEmerald
        score >= 58 -> CyanTelemetry
        else -> SignalAmber
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokeWidth = 6.dp.toPx()
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

            drawArc(
                color = BorderSlate,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
            drawArc(
                color = gaugeColor,
                startAngle = 135f,
                sweepAngle = 270f * sweepFraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "%$score",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MaterialTheme.typography.labelMedium.fontFamily,
                ),
                color = gaugeColor,
            )
            Text(
                text = "GÜVEN",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
        }
    }
}

@Composable
fun OddsHistoryCard(
    entry: OddsHistoryEntity,
    modifier: Modifier = Modifier,
) {
    val timeLabel = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.recordedAt))
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("odds_history_card_${entry.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = TacticalSlate),
        border = BorderStroke(
            width = 1.dp,
            color = if (entry.isSharpDrop) CrimsonAlert.copy(alpha = 0.75f) else BorderSlate,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                    )
                    Text(
                        text = if (entry.minute > 0) "${entry.minute}' (${entry.homeScore}-${entry.awayScore})" else "Maç Öncesi",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanTelemetry,
                    )
                    if (entry.isSharpDrop) {
                        StatusBadge(
                            text = String.format(Locale.US, "-%.1f%%", entry.maxDropPercent),
                            containerColor = CrimsonDim,
                            contentColor = CrimsonAlert,
                            leadingIcon = Icons.Rounded.WarningAmber,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${entry.homeTeam} - ${entry.awayTeam}",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "1: %.2f   X: %.2f   2: %.2f",
                        entry.homeOdd,
                        entry.drawOdd,
                        entry.awayOdd,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (entry.isSharpDrop) SignalAmber else TextSecondary,
                )
            }
        }
    }
}
