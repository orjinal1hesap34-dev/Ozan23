package com.example.engine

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
