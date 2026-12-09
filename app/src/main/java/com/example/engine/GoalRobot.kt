package com.example.engine

import java.util.Locale
import kotlin.math.roundToInt

object GoalRobot {

    fun generatePicks(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        fusion: FusionResult,
        mode: AnalysisMode,
    ): GoalOutput {
        val lamH = fusion.lambdaHomeRemaining
        val lamA = fusion.lambdaAwayRemaining
        val hDist = FusionLambda.poissonGrid(lamH)
        val aDist = FusionLambda.poissonGrid(lamA)

        var over15Prob = 0.0
        var over25Prob = 0.0
        var over35Prob = 0.0
        var bttsProb = 0.0

        for (gH in 0..FusionLambda.MAX_GOAL_GRID) {
            for (gA in 0..FusionLambda.MAX_GOAL_GRID) {
                val p = hDist[gH] * aDist[gA]
                val fh = stats.homeGoals + gH
                val fa = stats.awayGoals + gA
                val ft = fh + fa
                if (ft >= 2) over15Prob += p
                if (ft >= 3) over25Prob += p
                if (ft >= 4) over35Prob += p
                if (fh >= 1 && fa >= 1) bttsProb += p
            }
        }

        val homeScoresPct = if (stats.homeGoals >= 1) 99 else ((1.0 - hDist[0]) * 100.0).roundToInt().coerceIn(1, 99)
        val awayScoresPct = if (stats.awayGoals >= 1) 99 else ((1.0 - aDist[0]) * 100.0).roundToInt().coerceIn(1, 99)

        val hNeed = (3 - stats.homeGoals).coerceAtLeast(0)
        val aNeed = (3 - stats.awayGoals).coerceAtLeast(0)
        val home3PlusPct = if (hNeed == 0) 99 else ((hNeed..FusionLambda.MAX_GOAL_GRID).sumOf { hDist[it] } * 100.0).roundToInt().coerceIn(1, 99)
        val away3PlusPct = if (aNeed == 0) 99 else ((aNeed..FusionLambda.MAX_GOAL_GRID).sumOf { aDist[it] } * 100.0).roundToInt().coerceIn(1, 99)

        val over15Pct = (over15Prob * 100.0).roundToInt().coerceIn(1, 99)
        val over25Pct = (over25Prob * 100.0).roundToInt().coerceIn(1, 99)
        val over35Pct = (over35Prob * 100.0).roundToInt().coerceIn(1, 99)
        val bttsYesPct = (bttsProb * 100.0).roundToInt().coerceIn(1, 99)

        val projectedTotal = stats.homeGoals + stats.awayGoals + lamH + lamA
        val dropBoost = if (odds.sharpDropAlert) 6 else 0
        val fusionBoost = if (mode == AnalysisMode.FUSION_COMBINED) 4 else 0
        val paceNote = if (stats.recentShotsDelta >= 3) {
            "Son dakikalardaki ${stats.recentShotsDelta} şutluk artış tempoyu hızlandırdı."
        } else {
            String.format(Locale.US, "Maç genelinde toplam %.1f gol temposu bekleniyor.", projectedTotal)
        }

        val picks = listOf(
            PredictionPick(
                id = "goal_ou15",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "Toplam Gol 1.5",
                pickLabel = if (over15Pct >= 52) "1.5 ÜST" else "1.5 ALT",
                probabilityPct = maxOf(over15Pct, 100 - over15Pct),
                confidenceScore = (maxOf(over15Pct, 100 - over15Pct) * 0.89 + 5 + dropBoost / 2 + fusionBoost)
                    .roundToInt().coerceIn(20, 96),
                plainReason = if (over15Pct >= 52) {
                    "İki takımın hücum üretkenliği maçta en az 2 gol çıkacağına işaret ediyor. $paceNote"
                } else {
                    "Takımlar kontrollü oynuyor ve pozisyon üretimi sınırlı kalıyor."
                },
            ),
            PredictionPick(
                id = "goal_ou25",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "Toplam Gol 2.5",
                pickLabel = if (over25Pct >= 52) "2.5 ÜST" else "2.5 ALT",
                probabilityPct = maxOf(over25Pct, 100 - over25Pct),
                confidenceScore = (maxOf(over25Pct, 100 - over25Pct) * 0.90 + 5 + dropBoost + fusionBoost)
                    .roundToInt().coerceIn(20, 96),
                plainReason = if (over25Pct >= 52) {
                    "Şut sıklığı ve takımların gol alışkanlıkları 3 veya daha fazla gol ihtimalini öne çıkarıyor. $paceNote"
                } else {
                    "Savunma disiplini ve düşük gol temposu 2.5 alt seçeneğini güçlendiriyor."
                },
            ),
            PredictionPick(
                id = "goal_ou35",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "Toplam Gol 3.5",
                pickLabel = if (over35Pct >= 52) "3.5 ÜST" else "3.5 ALT",
                probabilityPct = maxOf(over35Pct, 100 - over35Pct),
                confidenceScore = (maxOf(over35Pct, 100 - over35Pct) * 0.87 + 4 + fusionBoost)
                    .roundToInt().coerceIn(20, 95),
                plainReason = if (over35Pct >= 52) {
                    "Açık futbol ve yüksek pozisyon sayısı 4+ gollü bir maç sinyali veriyor."
                } else {
                    "Mevcut tempo 4 gole ulaşmak için biraz ağır görünüyor; 3.5 alt daha dengeli."
                },
            ),
            PredictionPick(
                id = "goal_btts",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "Karşılıklı Gol",
                pickLabel = if (bttsYesPct >= 52) "KG VAR" else "KG YOK",
                probabilityPct = maxOf(bttsYesPct, 100 - bttsYesPct),
                confidenceScore = (maxOf(bttsYesPct, 100 - bttsYesPct) * 0.88 + 4 + dropBoost / 2 + fusionBoost)
                    .roundToInt().coerceIn(20, 95),
                plainReason = if (bttsYesPct >= 52) {
                    "Her iki ekip de rakip kalede tehlike yaratıyor ve savunmada açıklar veriyor."
                } else {
                    "Taraflardan en az birinin gol bulmakta zorlanacağı bir oyun yapısı görünüyor."
                },
            ),
            PredictionPick(
                id = "goal_home_scores",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "${odds.homeTeam} Gol Atar",
                pickLabel = if (homeScoresPct >= 50) "${odds.homeTeam} Gol Atar" else "${odds.homeTeam} Gol Atamaz",
                probabilityPct = maxOf(homeScoresPct, 100 - homeScoresPct),
                confidenceScore = (maxOf(homeScoresPct, 100 - homeScoresPct) * 0.86 + 5 + fusionBoost / 2)
                    .roundToInt().coerceIn(18, 94),
                plainReason = if (homeScoresPct >= 50) {
                    "${odds.homeTeam} hücum hattı pozisyon bulmakta zorlanmıyor ve fileleri havalandırması bekleniyor."
                } else {
                    "${odds.homeTeam} hücumda üretkenlik sorunu yaşıyor."
                },
            ),
            PredictionPick(
                id = "goal_away_scores",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "${odds.awayTeam} Gol Atar",
                pickLabel = if (awayScoresPct >= 50) "${odds.awayTeam} Gol Atar" else "${odds.awayTeam} Gol Atamaz",
                probabilityPct = maxOf(awayScoresPct, 100 - awayScoresPct),
                confidenceScore = (maxOf(awayScoresPct, 100 - awayScoresPct) * 0.86 + 5 + fusionBoost / 2)
                    .roundToInt().coerceIn(18, 94),
                plainReason = if (awayScoresPct >= 50) {
                    "${odds.awayTeam} deplasman ataklarıyla gol bulmaya yakın görünüyor."
                } else {
                    "${odds.awayTeam} deplasmanda pozisyon üretmekte güçlük çekiyor."
                },
            ),
            PredictionPick(
                id = "goal_home_3plus",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "${odds.homeTeam} 3 Gol ve Üzeri Atar",
                pickLabel = if (home3PlusPct >= 45) "${odds.homeTeam} 3+ Gol Atar (%$home3PlusPct)" else "${odds.homeTeam} 3+ Gol Zor (%$home3PlusPct)",
                probabilityPct = maxOf(home3PlusPct, 100 - home3PlusPct),
                confidenceScore = (maxOf(home3PlusPct, 100 - home3PlusPct) * 0.84 + 4).roundToInt().coerceIn(18, 94),
                plainReason = if (home3PlusPct >= 45) {
                    "${odds.homeTeam} şu an ${stats.homeGoals} golde ve güçlü hücum baskısıyla 3 gole ulaşma şansı yüksek."
                } else {
                    "${odds.homeTeam} için 3 gol barajına ulaşmak kalan sürede zor görünüyor."
                },
            ),
            PredictionPick(
                id = "goal_away_3plus",
                category = PickCategory.GOALS,
                robotName = "Gol Robotu",
                marketTitle = "${odds.awayTeam} 3 Gol ve Üzeri Atar",
                pickLabel = if (away3PlusPct >= 45) "${odds.awayTeam} 3+ Gol Atar (%$away3PlusPct)" else "${odds.awayTeam} 3+ Gol Zor (%$away3PlusPct)",
                probabilityPct = maxOf(away3PlusPct, 100 - away3PlusPct),
                confidenceScore = (maxOf(away3PlusPct, 100 - away3PlusPct) * 0.84 + 4).roundToInt().coerceIn(18, 94),
                plainReason = if (away3PlusPct >= 45) {
                    "${odds.awayTeam} şu an ${stats.awayGoals} golde ve yakaladığı yüksek tempo ile 3 golü görebilir."
                } else {
                    "${odds.awayTeam} için deplasmanda 3 gole ulaşmak düşük ihtimal görünüyor."
                },
            ),
        )

        return GoalOutput(
            projectedTotalGoals = projectedTotal,
            statsOver25Pct = fusion.statsOver25Pct,
            homeThreePlusPct = home3PlusPct,
            awayThreePlusPct = away3PlusPct,
            picks = picks,
        )
    }
}
