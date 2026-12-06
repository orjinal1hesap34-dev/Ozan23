package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.LocalHospital
import androidx.compose.material.icons.rounded.PersonOff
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MatchRadarEntity
import com.example.data.local.OddsHistoryEntity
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MatchRadarCard(
    item: MatchRadarUiItem,
    onToggleHomeRed: () -> Unit,
    onToggleAwayRed: () -> Unit,
    onToggleInjury: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entity = item.entity
    val pred = item.prediction
    val borderColor by animateColorAsState(
        targetValue = if (entity.hasSharpDropAlert) CrimsonAlert.copy(alpha = 0.7f) else BorderSlate,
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
            // Top Status Row: Live Minute / Pre-match + Sharp Drop Alert + Delete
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

            // Matchup Header & Score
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

            Spacer(modifier = Modifier.height(14.dp))

            // 1X2 Odds Comparison Strip (Opening vs Current + Drop %)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OddTile(
                    label = "MS 1",
                    openingOdd = entity.openingHomeOdd,
                    currentOdd = entity.currentHomeOdd,
                    dropPct = entity.homeDropPercent,
                    impliedPct = pred.impliedHomePct,
                    modifier = Modifier.weight(1f),
                )
                OddTile(
                    label = "MS 0",
                    openingOdd = entity.openingDrawOdd,
                    currentOdd = entity.currentDrawOdd,
                    dropPct = entity.drawDropPercent,
                    impliedPct = pred.impliedDrawPct,
                    modifier = Modifier.weight(1f),
                )
                OddTile(
                    label = "MS 2",
                    openingOdd = entity.openingAwayOdd,
                    currentOdd = entity.currentAwayOdd,
                    dropPct = entity.awayDropPercent,
                    impliedPct = pred.impliedAwayPct,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // One-Tap Tactical Impacts (Red Card / Missing / Key Injury)
            Text(
                text = stringResource(R.string.impact_toggles_label),
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ImpactChip(
                    selected = entity.homeMissingOrRedCard,
                    label = stringResource(R.string.impact_home_missing),
                    icon = Icons.Rounded.PersonOff,
                    activeColor = CrimsonAlert,
                    activeContainer = CrimsonDim,
                    onClick = onToggleHomeRed,
                    testTag = "toggle_home_red_${entity.matchKey}",
                )
                ImpactChip(
                    selected = entity.awayMissingOrRedCard,
                    label = stringResource(R.string.impact_away_missing),
                    icon = Icons.Rounded.PersonOff,
                    activeColor = CrimsonAlert,
                    activeContainer = CrimsonDim,
                    onClick = onToggleAwayRed,
                    testTag = "toggle_away_red_${entity.matchKey}",
                )
                ImpactChip(
                    selected = entity.keyInjuryImpact,
                    label = stringResource(R.string.impact_injury),
                    icon = Icons.Rounded.LocalHospital,
                    activeColor = SignalAmber,
                    activeContainer = AmberDim,
                    onClick = onToggleInjury,
                    testTag = "toggle_injury_${entity.matchKey}",
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = BorderSlate)
            Spacer(modifier = Modifier.height(14.dp))

            // Poisson Engine Predictions + Confidence Gauge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ConfidenceGauge(
                    score = pred.confidenceScore,
                    modifier = Modifier.size(76.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PredictionRow(
                        label = stringResource(R.string.who_scores_label),
                        value = pred.whoScoresLabel,
                        accentColor = ElectricEmerald,
                    )
                    PredictionRow(
                        label = stringResource(R.string.over_under_label),
                        value = "${pred.overUnder25Label} (%${pred.over25Pct})",
                        accentColor = CyanTelemetry,
                    )
                    PredictionRow(
                        label = stringResource(R.string.btts_label),
                        value = "${pred.bttsLabel} (%${pred.bttsYesPct})",
                        accentColor = SignalAmber,
                    )
                    PredictionRow(
                        label = stringResource(R.string.expected_goals_label),
                        value = String.format(
                            Locale.US,
                            "%.2f - %.2f (Top: %.2f)",
                            pred.expectedRemainingHomeGoals,
                            pred.expectedRemainingAwayGoals,
                            pred.projectedTotalGoals,
                        ),
                        accentColor = TextPrimary,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Next Goal Distribution Bar
            NextGoalDistributionBar(
                homePct = pred.nextGoalHomePct,
                awayPct = pred.nextGoalAwayPct,
                noGoalPct = pred.noMoreGoalsPct,
            )

            Spacer(modifier = Modifier.height(10.dp))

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
                        text = pred.tacticalSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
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
    impliedPct: Int,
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
                text = "$label · %$impliedPct",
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
private fun ImpactChip(
    selected: Boolean,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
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
private fun PredictionRow(
    label: String,
    value: String,
    accentColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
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
        score >= 55 -> CyanTelemetry
        else -> SignalAmber
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokeWidth = 7.dp.toPx()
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
private fun NextGoalDistributionBar(
    homePct: Int,
    awayPct: Int,
    noGoalPct: Int,
) {
    val total = (homePct + awayPct + noGoalPct).coerceAtLeast(1).toFloat()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Ev Gol %$homePct",
                style = MaterialTheme.typography.labelSmall,
                color = ElectricEmerald,
            )
            Text(
                text = "Gol Yok %$noGoalPct",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Text(
                text = "Dep Gol %$awayPct",
                style = MaterialTheme.typography.labelSmall,
                color = CyanTelemetry,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(ElevatedSlate),
        ) {
            if (homePct > 0) {
                Box(
                    modifier = Modifier
                        .weight(homePct / total)
                        .height(6.dp)
                        .background(ElectricEmerald),
                )
            }
            if (noGoalPct > 0) {
                Box(
                    modifier = Modifier
                        .weight(noGoalPct / total)
                        .height(6.dp)
                        .background(BorderSlate),
                )
            }
            if (awayPct > 0) {
                Box(
                    modifier = Modifier
                        .weight(awayPct / total)
                        .height(6.dp)
                        .background(CyanTelemetry),
                )
            }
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
