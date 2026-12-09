package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import java.util.Locale

data class ScannedHistoryData(
    val homeTeam: String,
    val awayTeam: String,
    val minute: Int = 0,
    val homeScore: Int = 0,
    val awayScore: Int = 0,
    val isLive: Boolean = false,
    val matchPeriod: String = "PRE_MATCH",
    val homeFormText: String? = null,
    val awayFormText: String? = null,
    val homeRecentMatchesCount: Int = 0,
    val homeFormPoints: Int = 0,
    val awayRecentMatchesCount: Int = 0,
    val awayFormPoints: Int = 0,
    val homeAvgGoalsScored: Double? = null,
    val homeAvgGoalsConceded: Double? = null,
    val awayAvgGoalsScored: Double? = null,
    val awayAvgGoalsConceded: Double? = null,
    val homeAvgCorners: Double? = null,
    val awayAvgCorners: Double? = null,
    val h2hAvgCorners: Double? = null,
    val h2hMatchesCount: Int = 0,
    val h2hHomeWins: Int = 0,
    val h2hDraws: Int = 0,
    val h2hAwayWins: Int = 0,
    val h2hAvgTotalGoals: Double? = null,
    val h2hBttsRatePct: Int? = null,
    val detectedWeatherCode: String? = null,
    val homeAttackerMissingHint: Int = 0,
    val homePlaymakerMissingHint: Int = 0,
    val homeDefenseGkMissingHint: Int = 0,
    val awayAttackerMissingHint: Int = 0,
    val awayPlaymakerMissingHint: Int = 0,
    val awayDefenseGkMissingHint: Int = 0,
    val summaryText: String = "",
    val rawSnippet: String = "",
)

class HistoryFormRobot(
    private val ocrHelper: OcrRecognitionHelper = OcrRecognitionHelper(),
) {

    suspend fun scanBitmap(bitmap: Bitmap): Result<ScannedHistoryData> = runCatching {
        val orderedText = ocrHelper.recognizeTextFromBitmap(bitmap)
        parseHistoryText(orderedText)
            ?: throw IllegalStateException(
                "Ekranda geçmiş maç, form (G-B-M) veya gol ortalaması verisi bulunamadı.",
            )
    }

    suspend fun scanImageUri(context: Context, uri: Uri): Result<ScannedHistoryData> = runCatching {
        val orderedText = ocrHelper.recognizeTextFromUri(context, uri)
        parseHistoryText(orderedText)
            ?: throw IllegalStateException(
                "Görselde okunabilir geçmiş form veya H2H bilgisi bulunamadı.",
            )
    }

    companion object {
        // Pure ASCII, flag-free regexes for Android ICU PatternNative
        private val FORM_SEQUENCE_REGEX = Regex(
            """\b([gbmwdl](?:\s*[-, ]\s*[gbmwdl]){2,9})\b""",
        )
        private val GOAL_AVG_PAIR_REGEX = Regex(
            """(?:gol\s*ort(?:alamasi)?|ic\s*saha\s*gol|deplasman\s*gol|mac\s*basi\s*gol|avg\s*goals?)\s*(?:=|:)?\s*(\d\.\d{1,2})\s*(?:-|:|/|\s)\s*(\d\.\d{1,2})""",
        )
        private val HOME_SCORED_CONCEDED_REGEX = Regex(
            """(?:ev|ic\s*saha)\s*(?:attigi|gol\s*ort(?:alamasi)?)\s*(?:=|:)?\s*(\d\.\d{1,2})\s*(?:/|-|\s)\s*(?:yedigi\s*)?(\d\.\d{1,2})""",
        )
        private val AWAY_SCORED_CONCEDED_REGEX = Regex(
            """(?:dep(?:lasman)?|dis\s*saha)\s*(?:attigi|gol\s*ort(?:alamasi)?)\s*(?:=|:)?\s*(\d\.\d{1,2})\s*(?:/|-|\s)\s*(?:yedigi\s*)?(\d\.\d{1,2})""",
        )
        private val H2H_WINS_REGEX = Regex(
            """(?:h2h|aralarindaki(?:\s*maclar)?|gecmis\s*karsilasmalar)\s*(?:=|:)?\s*(\d{1,2})\s*(?:g|w)?\s*(?:-|/|,|\s)\s*(\d{1,2})\s*(?:b|d)?\s*(?:-|/|,|\s)\s*(\d{1,2})\s*(?:m|g|l)?""",
        )
        private val LINE_SCORE_REGEX = Regex(
            """\b([0-9]|1[0-2])\s*(?:-|:)\s*([0-9]|1[0-2])\b""",
        )
        private val STANDINGS_POINTS_REGEX = Regex(
            """(?:puan(?:\s*durumu)?|pts)\s*(?:=|:)?\s*(\d{1,3})\s*(?:-|/|\s)\s*(\d{1,3})""",
        )
        private val CORNER_AVG_PAIR_REGEX = Regex(
            """(?:korner\s*ort(?:alamasi)?|mac\s*basi\s*korner|avg\s*corners?)\s*(?:=|:)?\s*(\d{1,2}\.\d{1,2})\s*(?:-|:|/|\s)\s*(\d{1,2}\.\d{1,2})""",
        )
        private val H2H_CORNER_AVG_REGEX = Regex(
            """(?:h2h\s*korner(?:\s*ort(?:alamasi)?)?|toplam\s*korner\s*ort(?:alamasi)?)\s*(?:=|:)?\s*(\d{1,2}\.\d{1,2})""",
        )

        fun parseHistoryText(rawText: String): ScannedHistoryData? {
            val cleanedText = OcrTextParsers.cleanLines(rawText)
            if (cleanedText.isBlank()) return null

            val normalized = OcrTextParsers.foldForKeywords(cleanedText)
            val lines = normalized.lines()

            // 1. Extract form sequences (supports last 3-10 matches)
            val formSequences = FORM_SEQUENCE_REGEX.findAll(normalized)
                .map { formatFormToken(it.groupValues[1]) }
                .filter { it.isNotBlank() }
                .toList()
            val homeFormText = formSequences.getOrNull(0)
            val awayFormText = formSequences.getOrNull(1)

            val (homeFormCount, homeFormPts) = scoreForm(homeFormText)
            val (awayFormCount, awayFormPts) = scoreForm(awayFormText)

            // 2. Extract goal averages
            var homeAvgScored: Double? = null
            var homeAvgConceded: Double? = null
            var awayAvgScored: Double? = null
            var awayAvgConceded: Double? = null

            HOME_SCORED_CONCEDED_REGEX.find(normalized)?.let { m ->
                homeAvgScored = m.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.0..6.0 }
                homeAvgConceded = m.groupValues[2].toDoubleOrNull()?.takeIf { it in 0.0..6.0 }
            }
            AWAY_SCORED_CONCEDED_REGEX.find(normalized)?.let { m ->
                awayAvgScored = m.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.0..6.0 }
                awayAvgConceded = m.groupValues[2].toDoubleOrNull()?.takeIf { it in 0.0..6.0 }
            }
            if (homeAvgScored == null || awayAvgScored == null) {
                GOAL_AVG_PAIR_REGEX.find(normalized)?.let { m ->
                    val h = m.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.0..6.0 }
                    val a = m.groupValues[2].toDoubleOrNull()?.takeIf { it in 0.0..6.0 }
                    if (homeAvgScored == null) homeAvgScored = h
                    if (awayAvgScored == null) awayAvgScored = a
                }
            }

            var homeAvgCorners: Double? = null
            var awayAvgCorners: Double? = null
            var h2hAvgCorners: Double? = null
            CORNER_AVG_PAIR_REGEX.find(normalized)?.let { m ->
                homeAvgCorners = m.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.5..16.0 }
                awayAvgCorners = m.groupValues[2].toDoubleOrNull()?.takeIf { it in 0.5..16.0 }
            }
            H2H_CORNER_AVG_REGEX.find(normalized)?.let { m ->
                h2hAvgCorners = m.groupValues[1].toDoubleOrNull()?.takeIf { it in 2.0..20.0 }
            }

            // 3. Extract H2H summary or H2H match score lines
            val teams = OcrTextParsers.extractTeamPair(cleanedText) ?: ("Ev Sahibi" to "Deplasman")
            val normHome = normalizeSimple(teams.first)
            val normAway = normalizeSimple(teams.second)

            var h2hCount = 0
            var h2hHomeWins = 0
            var h2hDraws = 0
            var h2hAwayWins = 0
            var h2hAvgGoals: Double? = null
            var h2hBttsPct: Int? = null

            H2H_WINS_REGEX.find(normalized)?.let { m ->
                val hw = m.groupValues[1].toIntOrNull() ?: 0
                val dr = m.groupValues[2].toIntOrNull() ?: 0
                val aw = m.groupValues[3].toIntOrNull() ?: 0
                if (hw + dr + aw in 1..40) {
                    h2hCount = hw + dr + aw
                    h2hHomeWins = hw
                    h2hDraws = dr
                    h2hAwayWins = aw
                }
            }

            // Parse score lines in H2H / recent match lists
            val hasExplicitH2hMarker = normalized.contains("h2h") ||
                normalized.contains("aralarinda") ||
                normalized.contains("gecmis")
            val looksLikeLiveStatsScreen = normalized.contains("topla oynama") ||
                normalized.contains("isabetli sut") ||
                normalized.contains("tehlikeli atak")
            val h2hScoreLines = extractHistoricalScoreLines(lines)
            if (h2hScoreLines.isNotEmpty() &&
                (hasExplicitH2hMarker || (!looksLikeLiveStatsScreen && h2hScoreLines.size >= 2))
            ) {
                var totalGoalsSum = 0
                var bttsHits = 0
                var parsedH = 0
                var parsedD = 0
                var parsedA = 0
                var h2hSpecificMatches = 0

                for (entry in h2hScoreLines) {
                    totalGoalsSum += entry.leftScore + entry.rightScore
                    if (entry.leftScore >= 1 && entry.rightScore >= 1) bttsHits++

                    val lineNorm = normalizeSimple(entry.line)
                    val leftIsHomeFirst = normHome.length >= 3 && lineNorm.contains(normHome) &&
                        normAway.length >= 3 && lineNorm.contains(normAway) &&
                        lineNorm.indexOf(normHome) <= lineNorm.indexOf(normAway)
                    val rightIsHomeFirst = normHome.length >= 3 && lineNorm.contains(normHome) &&
                        normAway.length >= 3 && lineNorm.contains(normAway) &&
                        lineNorm.indexOf(normAway) < lineNorm.indexOf(normHome)

                    if (leftIsHomeFirst || rightIsHomeFirst) {
                        h2hSpecificMatches++
                        val hg = if (leftIsHomeFirst) entry.leftScore else entry.rightScore
                        val ag = if (leftIsHomeFirst) entry.rightScore else entry.leftScore
                        when {
                            hg > ag -> parsedH++
                            hg == ag -> parsedD++
                            else -> parsedA++
                        }
                    }
                }

                if (h2hCount == 0 && h2hSpecificMatches > 0) {
                    h2hCount = h2hSpecificMatches
                    h2hHomeWins = parsedH
                    h2hDraws = parsedD
                    h2hAwayWins = parsedA
                } else if (h2hCount == 0 && h2hScoreLines.size >= 2) {
                    h2hCount = h2hScoreLines.size
                    h2hScoreLines.forEach { e ->
                        when {
                            e.leftScore > e.rightScore -> parsedH++
                            e.leftScore == e.rightScore -> parsedD++
                            else -> parsedA++
                        }
                    }
                    h2hHomeWins = parsedH
                    h2hDraws = parsedD
                    h2hAwayWins = parsedA
                }

                val denom = h2hScoreLines.size.coerceAtLeast(1)
                h2hAvgGoals = totalGoalsSum.toDouble() / denom
                h2hBttsPct = ((bttsHits.toDouble() / denom) * 100.0).toInt().coerceIn(0, 100)
                if (homeAvgScored == null) {
                    homeAvgScored = (h2hAvgGoals / 2.0).coerceIn(0.4, 3.5)
                    awayAvgScored = (h2hAvgGoals / 2.0).coerceIn(0.4, 3.5)
                }
            }

            // Standings points boost when no explicit form text
            val pointsMatch = STANDINGS_POINTS_REGEX.find(normalized)
            val resolvedHomePts = if (homeFormPts > 0) homeFormPts else (pointsMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.div(4) ?: 0)
            val resolvedAwayPts = if (awayFormPts > 0) awayFormPts else (pointsMatch?.groupValues?.getOrNull(2)?.toIntOrNull()?.div(4) ?: 0)

            // 4. Weather & Squad hints on history/preview screens
            val weatherHint = detectWeatherHint(normalized)
            val squadHints = detectSquadAbsenceHints(lines, normHome, normAway)

            val hasHistorySignal = formSequences.isNotEmpty() ||
                homeAvgScored != null ||
                awayAvgScored != null ||
                homeAvgCorners != null ||
                awayAvgCorners != null ||
                h2hAvgCorners != null ||
                h2hCount > 0 ||
                pointsMatch != null ||
                normalized.contains("gecmis") ||
                normalized.contains("puan durumu") ||
                normalized.contains("h2h")

            if (!hasHistorySignal) return null

            val summaryParts = mutableListOf<String>()
            if (!homeFormText.isNullOrBlank() && !awayFormText.isNullOrBlank()) {
                summaryParts += "Form: $homeFormText vs $awayFormText"
            } else if (!homeFormText.isNullOrBlank()) {
                summaryParts += "Ev Form: $homeFormText"
            }
            if (homeAvgScored != null && awayAvgScored != null) {
                summaryParts += String.format(Locale.US, "Gol Ort: %.2f - %.2f", homeAvgScored, awayAvgScored)
            }
            if (homeAvgCorners != null && awayAvgCorners != null) {
                summaryParts += String.format(Locale.US, "Korner Ort: %.1f - %.1f", homeAvgCorners, awayAvgCorners)
            }
            if (h2hCount > 0) {
                val h2hPart = "H2H ($h2hCount maç): ${h2hHomeWins}G-${h2hDraws}B-${h2hAwayWins}M"
                summaryParts += if (h2hAvgGoals != null) {
                    String.format(Locale.US, "%s · Ort %.1f gol", h2hPart, h2hAvgGoals)
                } else {
                    h2hPart
                }
            }

            val minute = OcrTextParsers.extractMinute(normalized)
            val liveScore = OcrTextParsers.extractScore(normalized)
            val matchPeriod = OcrTextParsers.extractMatchPeriod(normalized, minute)

            return ScannedHistoryData(
                homeTeam = teams.first,
                awayTeam = teams.second,
                minute = minute,
                homeScore = liveScore?.first ?: 0,
                awayScore = liveScore?.second ?: 0,
                isLive = minute > 0 || matchPeriod != "PRE_MATCH" || OcrTextParsers.HALFTIME_REGEX.containsMatchIn(normalized),
                matchPeriod = matchPeriod,
                homeFormText = homeFormText,
                awayFormText = awayFormText,
                homeRecentMatchesCount = homeFormCount,
                homeFormPoints = resolvedHomePts,
                awayRecentMatchesCount = awayFormCount,
                awayFormPoints = resolvedAwayPts,
                homeAvgGoalsScored = homeAvgScored,
                homeAvgGoalsConceded = homeAvgConceded,
                awayAvgGoalsScored = awayAvgScored,
                awayAvgGoalsConceded = awayAvgConceded,
                homeAvgCorners = homeAvgCorners,
                awayAvgCorners = awayAvgCorners,
                h2hAvgCorners = h2hAvgCorners,
                h2hMatchesCount = h2hCount,
                h2hHomeWins = h2hHomeWins,
                h2hDraws = h2hDraws,
                h2hAwayWins = h2hAwayWins,
                h2hAvgTotalGoals = h2hAvgGoals,
                h2hBttsRatePct = h2hBttsPct,
                detectedWeatherCode = weatherHint,
                homeAttackerMissingHint = squadHints.homeAttacker,
                homePlaymakerMissingHint = squadHints.homePlaymaker,
                homeDefenseGkMissingHint = squadHints.homeDefenseGk,
                awayAttackerMissingHint = squadHints.awayAttacker,
                awayPlaymakerMissingHint = squadHints.awayPlaymaker,
                awayDefenseGkMissingHint = squadHints.awayDefenseGk,
                summaryText = summaryParts.joinToString(" · "),
                rawSnippet = cleanedText.take(260),
            )
        }

        private data class HistoricalScoreLine(
            val line: String,
            val leftScore: Int,
            val rightScore: Int,
        )

        private data class SquadHints(
            val homeAttacker: Int = 0,
            val homePlaymaker: Int = 0,
            val homeDefenseGk: Int = 0,
            val awayAttacker: Int = 0,
            val awayPlaymaker: Int = 0,
            val awayDefenseGk: Int = 0,
        )

        private fun extractHistoricalScoreLines(lines: List<String>): List<HistoricalScoreLine> {
            val results = mutableListOf<HistoricalScoreLine>()
            val ignoredStatWords = listOf(
                "topla oynama", "sut", "korner", "faul", "xg", "kart",
                "atak", "tac", "ofsayt", "gol ort", "puan", "ms1", "ms2", "ms0",
            )
            for (line in lines) {
                if (ignoredStatWords.any { line.contains(it) }) {
                    continue
                }
                val m = LINE_SCORE_REGEX.find(line) ?: continue
                val prev = line.getOrNull(m.range.first - 1)
                val next = line.getOrNull(m.range.last + 1)
                if (prev == '.' || next == '.' || prev == ':' || next == ':') continue
                val l = m.groupValues[1].toIntOrNull() ?: continue
                val r = m.groupValues[2].toIntOrNull() ?: continue
                if (l in 0..10 && r in 0..10) {
                    results += HistoricalScoreLine(line, l, r)
                }
            }
            return results.take(10)
        }

        private fun detectWeatherHint(normalized: String): String? = when {
            normalized.contains("yagmur") || normalized.contains("saganak") || normalized.contains("camur") || normalized.contains("islak") -> "RAINY_HEAVY"
            normalized.contains("ruzgar") || normalized.contains("firtina") -> "WINDY"
            normalized.contains("karli") || normalized.contains("kar yag") || normalized.contains("buz") || normalized.contains("soguk") -> "SNOWY_COLD"
            else -> null
        }

        private fun detectSquadAbsenceHints(
            lines: List<String>,
            normHome: String,
            normAway: String,
        ): SquadHints {
            var hAtt = 0
            var hPlay = 0
            var hDef = 0
            var aAtt = 0
            var aPlay = 0
            var aDef = 0

            for (line in lines) {
                val isAbsenceLine = line.contains("sakat") || line.contains("cezali") || line.contains("eksik") || line.contains("yok")
                if (!isAbsenceLine) continue
                val isAway = line.contains("deplasman") || (normAway.length >= 3 && normalizeSimple(line).contains(normAway))
                val isHome = line.contains("ev sahibi") || (normHome.length >= 3 && normalizeSimple(line).contains(normHome)) || !isAway

                val att = line.contains("forvet") || line.contains("golcu") || line.contains("santrafor")
                val play = line.contains("orta saha") || line.contains("oyun kurucu") || line.contains("10 numara")
                val def = line.contains("kaleci") || line.contains("stoper") || line.contains("defans")

                if (isHome && !isAway) {
                    if (att) hAtt++
                    if (play) hPlay++
                    if (def) hDef++
                    if (!att && !play && !def) hPlay++
                } else {
                    if (att) aAtt++
                    if (play) aPlay++
                    if (def) aDef++
                    if (!att && !play && !def) aPlay++
                }
            }
            return SquadHints(
                homeAttacker = hAtt.coerceAtMost(3),
                homePlaymaker = hPlay.coerceAtMost(3),
                homeDefenseGk = hDef.coerceAtMost(3),
                awayAttacker = aAtt.coerceAtMost(3),
                awayPlaymaker = aPlay.coerceAtMost(3),
                awayDefenseGk = aDef.coerceAtMost(3),
            )
        }

        private fun formatFormToken(raw: String): String =
            raw.uppercase()
                .filter { it in setOf('G', 'B', 'M', 'W', 'D', 'L') }
                .map {
                    when (it) {
                        'W' -> 'G'
                        'D' -> 'B'
                        'L' -> 'M'
                        else -> it
                    }
                }
                .take(10)
                .joinToString("-")

        private fun scoreForm(formText: String?): Pair<Int, Int> {
            if (formText.isNullOrBlank()) return 0 to 0
            var count = 0
            var pts = 0
            for (ch in formText) {
                when (ch) {
                    'G' -> {
                        count++
                        pts += 3
                    }
                    'B' -> {
                        count++
                        pts += 1
                    }
                    'M' -> {
                        count++
                    }
                }
            }
            return count to pts
        }

        private fun normalizeSimple(input: String): String =
            OcrTextParsers.foldForKeywords(input).replace(Regex("[^a-z0-9]"), "")
    }
}
