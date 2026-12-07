package com.example.engine

enum class AnalysisMode(val displayName: String) {
    ODDS_ONLY("Sadece Oran"),
    STATS_ONLY("Sadece İstatistik"),
    FUSION_COMBINED("Oran + İstatistik Birleşik"),
}

enum class RobotCategory(val displayName: String) {
    MATCH_RESULT("Maç Sonucu"),
    GOALS("Gol & 3+ Gol"),
    CORNER("Korner"),
    THROW_IN("Taç"),
    CARD("Kırmızı Kart"),
}

data class RankedPrediction(
    val id: String,
    val robotName: String,
    val category: RobotCategory,
    val marketTitle: String,
    val pickLabel: String,
    val probabilityPct: Int,
    val confidenceScore: Int,
    val valueNote: String,
)

data class FusionValueAlert(
    val predictionId: String,
    val title: String,
    val detail: String,
    val edgePercent: Int,
)

data class FusionAnalysisResult(
    val mode: AnalysisMode,
    val matchResult: MatchResultAnalysis,
    val goals: GoalAnalysis,
    val corners: CornerAnalysis,
    val throwIns: ThrowInAnalysis,
    val cards: CardAnalysis,
    val topFeaturedPick: RankedPrediction,
    val valueAlerts: List<FusionValueAlert>,
    val allRankedPredictions: List<RankedPrediction>,
    val tacticalSummary: String,
)
