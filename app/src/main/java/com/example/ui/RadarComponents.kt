package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.example.data.local.OddsHistoryEntity
import com.example.engine.RankedPrediction
import com.example.engine.RobotCategory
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

private enum class CardMarketFilter(val label: String, val category: RobotCategory?) {
    ALL("Tümü", null),
    MS("MS 1/X/2", RobotCategory.MATCH_RESULT),
    GOALS("Gol & 3+", RobotCategory.GOALS),
    CORNER("Korner", RobotCategory.CORNER),
    THROWIN("Taç", RobotCategory.THROW_IN),
    CARD("Kırmızı Kart", RobotCategory.CARD),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchRadarCard(
    item: MatchRadarUiItem,
    onToggleFlag: (TacticalFlagType) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entity = item.entity
    val analysis = item.analysis
    var activeFilter by remember(entity.matchKey) { mutableStateOf(CardMarketFilter.ALL) }

    val borderColor by animateColorAsState(
        targetValue = if (entity.hasSharpDropAlert) CrimsonAlert.copy(alpha = 0.75f) else BorderSlate,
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
            // Header row: Live/Pre-match + %8+ sharp drop alert + delete
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusBadge(
                        text = if (entity.isLive) "${entity.minute}' CANLI" else "MAÇ ÖNCESİ",
                        containerColor = if (entity.isLive) EmeraldDim else ElevatedSlate,
                        contentColor = if (entity.isLive) ElectricEmerald else TextSecondary,
                    )
                    if (entity.hasSharpDropAlert) {
                        StatusBadge(
                            text = stringResource(R.string.alert_drop_eight_percent),
                            containerColor = CrimsonDim,
                            contentColor = CrimsonAlert,
                            leadingIcon = Icons.Rounded.TrendingDown,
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

            // Opening vs Current 1X2 Odds + Margin-removed true %
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OddTile(
                    label = "MS 1",
                    openingOdd = entity.openingHomeOdd,
                    currentOdd = entity.currentHomeOdd,
                    dropPct = entity.homeDropPercent,
                    truePct = analysis.matchResult.trueHomePct,
                    modifier = Modifier.weight(1f),
                )
                OddTile(
                    label = "MS X",
                    openingOdd = entity.openingDrawOdd,
                    currentOdd = entity.currentDrawOdd,
                    dropPct = entity.drawDropPercent,
                    truePct = analysis.matchResult.trueDrawPct,
                    modifier = Modifier.weight(1f),
                )
                OddTile(
                    label = "MS 2",
                    openingOdd = entity.openingAwayOdd,
                    currentOdd = entity.currentAwayOdd,
                    dropPct = entity.awayDropPercent,
                    truePct = analysis.matchResult.trueAwayPct,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // TOP FEATURED PICK ("En Yüksek Güvenli Öneri")
            TopFeaturedPickBanner(topPick = analysis.topFeaturedPick)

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

            // Key Metrics Panel based on selected robot category
            if (activeFilter == CardMarketFilter.GOALS || activeFilter == CardMarketFilter.ALL) {
                IndividualThreePlusGoalsStrip(
                    homeTeam = entity.homeTeam,
                    awayTeam = entity.awayTeam,
                    homeThreePlusPct = analysis.goals.homeThreePlusPct,
                    awayThreePlusPct = analysis.goals.awayThreePlusPct,
                    lambdaH = analysis.goals.lambdaHomeRemaining,
                    lambdaA = analysis.goals.lambdaAwayRemaining,
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Ranked Robot Predictions List
            val filteredPredictions = if (activeFilter.category == null) {
                analysis.allRankedPredictions
            } else {
                analysis.allRankedPredictions.filter { it.category == activeFilter.category }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                filteredPredictions.forEach { prediction ->
                    RankedPredictionRow(prediction = prediction)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Tactical Summary Footer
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
                        text = analysis.tacticalSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopFeaturedPickBanner(topPick: RankedPrediction) {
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
                    text = "${topPick.robotName} · Olasılık %${topPick.probabilityPct} · ${topPick.valueNote}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    maxLines = 2,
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
    homeThreePlusPct: Int,
    awayThreePlusPct: Int,
    lambdaH: Double,
    lambdaA: Double,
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$homeTeam 3+ Gol",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "%$homeThreePlusPct · λ=${String.format(Locale.US, "%.2f", lambdaH)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (homeThreePlusPct >= 45) ElectricEmerald else TextPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$awayTeam 3+ Gol",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "%$awayThreePlusPct · λ=${String.format(Locale.US, "%.2f", lambdaA)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (awayThreePlusPct >= 45) CyanTelemetry else TextPrimary,
                )
            }
        }
    }
}

@Composable
private fun RankedPredictionRow(prediction: RankedPrediction) {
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
                    text = prediction.valueNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ObsidianDarkChip(badgeColor),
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

private fun ObsidianDarkChip(accent: Color): Color = when (accent) {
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
