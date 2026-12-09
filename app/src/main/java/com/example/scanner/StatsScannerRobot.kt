package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri

data class ScannedStatsData(
    val homeTeam: String,
    val awayTeam: String,
    val minute: Int,
    val homeScore: Int,
    val awayScore: Int,
    val isLive: Boolean,
    val matchPeriod: String = "PRE_MATCH",
    val homePossessionPct: Int? = null,
    val awayPossessionPct: Int? = null,
    val homeShots: Int? = null,
    val awayShots: Int? = null,
    val homeShotsOnTarget: Int? = null,
    val awayShotsOnTarget: Int? = null,
    val homeDangerousAttacks: Int? = null,
    val awayDangerousAttacks: Int? = null,
    val liveHomeCorners: Int? = null,
    val liveAwayCorners: Int? = null,
    val homeFouls: Int? = null,
    val awayFouls: Int? = null,
    val homeYellowCards: Int = 0,
    val awayYellowCards: Int = 0,
    val homeRedCards: Int = 0,
    val awayRedCards: Int = 0,
    val homeXg: Double? = null,
    val awayXg: Double? = null,
    val homeFormText: String? = null,
    val awayFormText: String? = null,
    val rawSnippet: String = "",
)

class StatsScannerRobot(
    private val ocrHelper: OcrRecognitionHelper = OcrRecognitionHelper(),
) {

    suspend fun scanBitmap(bitmap: Bitmap): Result<ScannedStatsData> = runCatching {
        val orderedText = ocrHelper.recognizeTextFromBitmap(bitmap)
        parseStatsText(orderedText)
            ?: throw IllegalStateException(
                "Ekranda maç istatistikleri bulunamadı. İstatistikler sekmesini (Topla Oynama, Şut, Atak, Korner vb.) açıp tekrar deneyin.",
            )
    }

    suspend fun scanImageUri(context: Context, uri: Uri): Result<ScannedStatsData> = runCatching {
        val orderedText = ocrHelper.recognizeTextFromUri(context, uri)
        parseStatsText(orderedText)
            ?: throw IllegalStateException(
                "Görselde okunabilir maç istatistiği bulunamadı.",
            )
    }

    companion object {
        // Pure ASCII, flag-free regexes for Android ICU PatternNative
        // Supports both "Label: 14 - 5" and center-aligned "14 Label 5" formats
        private val POSSESSION_AFTER_REGEX = Regex(
            """(?:topla\s*oynama|topa\s*sahip\s*olma|possession)\s*(?:=|:)?\s*%?\s*(\d{1,2})\s*%?\s*(?:-|:|/|\s)\s*%?\s*(\d{1,2})\s*%?""",
        )
        private val POSSESSION_AROUND_REGEX = Regex(
            """%?\s*(\d{1,2})\s*%?\s+(?:topla\s*oynama|topa\s*sahip\s*olma|possession)\s+%?\s*(\d{1,2})\s*%?""",
        )

        private val SHOTS_ON_TARGET_AFTER_REGEX = Regex(
            """(?:isabetli\s*sut|kaleyi\s*bulan\s*sut|shots?\s*on\s*target)\s*(?:=|:)?\s*(\d{1,2})\s*(?:-|:|/|\s)\s*(\d{1,2})""",
        )
        private val SHOTS_ON_TARGET_AROUND_REGEX = Regex(
            """(\d{1,2})\s+(?:isabetli\s*sut|kaleyi\s*bulan\s*sut|shots?\s*on\s*target)\s+(\d{1,2})""",
        )

        private val TOTAL_SHOTS_AFTER_REGEX = Regex(
            """(?:toplam\s*sut|sutlar|sut|total\s*shots)\s*(?:=|:)?\s*(\d{1,2})\s*(?:-|:|/|\s)\s*(\d{1,2})""",
        )
        private val TOTAL_SHOTS_AROUND_REGEX = Regex(
            """(\d{1,2})\s+(?:toplam\s*sut|sutlar|sut|total\s*shots)\s+(\d{1,2})""",
        )

        private val DANGEROUS_ATTACKS_AFTER_REGEX = Regex(
            """(?:tehlikeli\s*atak(?:lar)?|dangerous\s*attacks?)\s*(?:=|:)?\s*(\d{1,3})\s*(?:-|:|/|\s)\s*(\d{1,3})""",
        )
        private val DANGEROUS_ATTACKS_AROUND_REGEX = Regex(
            """(\d{1,3})\s+(?:tehlikeli\s*atak(?:lar)?|dangerous\s*attacks?)\s+(\d{1,3})""",
        )

        private val CORNERS_AFTER_REGEX = Regex(
            """korner(?:ler|sayisi|\s*sayisi)?\s*(?:=|:)?\s*(\d{1,2})\s*(?:-|:|/|\s)\s*(\d{1,2})""",
        )
        private val CORNERS_AROUND_REGEX = Regex(
            """(\d{1,2})\s+korner(?:ler|sayisi|\s*sayisi)?\s+(\d{1,2})""",
        )

        private val FOULS_AFTER_REGEX = Regex(
            """(?:faul(?:ler)?|fouls?)\s*(?:=|:)?\s*(\d{1,2})\s*(?:-|:|/|\s)\s*(\d{1,2})""",
        )
        private val FOULS_AROUND_REGEX = Regex(
            """(\d{1,2})\s+(?:faul(?:ler)?|fouls?)\s+(\d{1,2})""",
        )

        private val YELLOW_CARDS_AFTER_REGEX = Regex(
            """(?:sari\s*kart(?:lar)?|yellow\s*cards?)\s*(?:=|:)?\s*(\d{1,2})\s*(?:-|:|/|\s)\s*(\d{1,2})""",
        )
        private val YELLOW_CARDS_AROUND_REGEX = Regex(
            """(\d{1,2})\s+(?:sari\s*kart(?:lar)?|yellow\s*cards?)\s+(\d{1,2})""",
        )

        private val RED_CARDS_AFTER_REGEX = Regex(
            """(?:kirmizi\s*kart(?:lar)?|red\s*cards?)\s*(?:=|:)?\s*(\d{1,2})\s*(?:-|:|/|\s)\s*(\d{1,2})""",
        )
        private val RED_CARDS_AROUND_REGEX = Regex(
            """(\d{1,2})\s+(?:kirmizi\s*kart(?:lar)?|red\s*cards?)\s+(\d{1,2})""",
        )

        private val XG_AFTER_REGEX = Regex(
            """(?:beklenen\s*gol\s*\(?xg\)?|xg)\s*(?:=|:)?\s*(\d\.\d{1,2})\s*(?:-|:|/|\s)\s*(\d\.\d{1,2})""",
        )
        private val XG_AROUND_REGEX = Regex(
            """(\d\.\d{1,2})\s+(?:beklenen\s*gol|xg)\s+(\d\.\d{1,2})""",
        )

        private val FORM_PAIR_REGEX = Regex(
            """(?:son\s*5\s*(?:mac)?|form)\s*(?:=|:)?\s*([gbmwdl](?:\s*[-,\s]?\s*[gbmwdl]){2,4})\s*(?:/|\||vs|-)\s*([gbmwdl](?:\s*[-,\s]?\s*[gbmwdl]){2,4})""",
        )
        private val FORM_SINGLE_REGEX = Regex(
            """\b([gbmwdl](?:\s*[- ]\s*[gbmwdl]){3,4})\b""",
        )

        fun parseStatsText(rawText: String): ScannedStatsData? {
            val cleanedText = OcrTextParsers.cleanLines(rawText)
            if (cleanedText.isBlank()) return null

            val normalized = OcrTextParsers.foldForKeywords(cleanedText)
            val lines = normalized.lines()

            val possession = findIntPair(lines, POSSESSION_AFTER_REGEX, POSSESSION_AROUND_REGEX)
                ?.takeIf { it.first in 5..95 && it.second in 5..95 && (it.first + it.second) in 95..105 }

            val shotsOnTarget = findIntPair(lines, SHOTS_ON_TARGET_AFTER_REGEX, SHOTS_ON_TARGET_AROUND_REGEX)
                ?.takeIf { it.first in 0..40 && it.second in 0..40 }

            // Avoid matching "isabetli sut" lines as total shots
            val nonOnTargetLines = lines.filterNot { it.contains("isabetli") || it.contains("on target") || it.contains("kaleyi bulan") }
            val totalShots = findIntPair(nonOnTargetLines, TOTAL_SHOTS_AFTER_REGEX, TOTAL_SHOTS_AROUND_REGEX)
                ?.takeIf { it.first in 0..60 && it.second in 0..60 }

            val dangerousAttacks = findIntPair(lines, DANGEROUS_ATTACKS_AFTER_REGEX, DANGEROUS_ATTACKS_AROUND_REGEX)
                ?.takeIf { it.first in 0..250 && it.second in 0..250 }

            // Avoid matching betting odds lines like "Korner 9.5 Üst 1.85"
            val nonOddCornerLines = lines.filterNot { it.contains(".5") || it.contains("ust") || it.contains("alt") }
            val corners = findIntPair(nonOddCornerLines, CORNERS_AFTER_REGEX, CORNERS_AROUND_REGEX)
                ?.takeIf { it.first in 0..30 && it.second in 0..30 }

            val fouls = findIntPair(lines, FOULS_AFTER_REGEX, FOULS_AROUND_REGEX)
                ?.takeIf { it.first in 0..45 && it.second in 0..45 }

            val yellowCards = findIntPair(lines, YELLOW_CARDS_AFTER_REGEX, YELLOW_CARDS_AROUND_REGEX)
                ?.takeIf { it.first in 0..15 && it.second in 0..15 }

            val nonOddRedLines = lines.filterNot { it.contains("var") || it.contains("olur") || OcrTextParsers.DECIMAL_ODD_REGEX.containsMatchIn(it) }
            val redCards = findIntPair(nonOddRedLines, RED_CARDS_AFTER_REGEX, RED_CARDS_AROUND_REGEX)
                ?.takeIf { it.first in 0..6 && it.second in 0..6 }

            val xgPair = findDoublePair(lines, XG_AFTER_REGEX, XG_AROUND_REGEX)
                ?.takeIf { it.first in 0.0..8.0 && it.second in 0.0..8.0 }

            val formPair = extractFormPair(normalized)

            val hasAnyStat = possession != null ||
                shotsOnTarget != null ||
                totalShots != null ||
                dangerousAttacks != null ||
                corners != null ||
                fouls != null ||
                yellowCards != null ||
                redCards != null ||
                xgPair != null ||
                formPair != null

            if (!hasAnyStat) return null

            val minute = OcrTextParsers.extractMinute(normalized)
            val scorePair = OcrTextParsers.extractScore(normalized)
            val matchPeriod = OcrTextParsers.extractMatchPeriod(normalized, minute)
            val isLive = minute > 0 ||
                matchPeriod != "PRE_MATCH" ||
                OcrTextParsers.HALFTIME_REGEX.containsMatchIn(normalized) ||
                scorePair != null

            val teams = OcrTextParsers.extractTeamPair(cleanedText) ?: ("Ev Sahibi" to "Deplasman")

            return ScannedStatsData(
                homeTeam = teams.first,
                awayTeam = teams.second,
                minute = minute,
                homeScore = scorePair?.first ?: 0,
                awayScore = scorePair?.second ?: 0,
                isLive = isLive,
                matchPeriod = matchPeriod,
                homePossessionPct = possession?.first,
                awayPossessionPct = possession?.second,
                homeShots = totalShots?.first,
                awayShots = totalShots?.second,
                homeShotsOnTarget = shotsOnTarget?.first,
                awayShotsOnTarget = shotsOnTarget?.second,
                homeDangerousAttacks = dangerousAttacks?.first,
                awayDangerousAttacks = dangerousAttacks?.second,
                liveHomeCorners = corners?.first,
                liveAwayCorners = corners?.second,
                homeFouls = fouls?.first,
                awayFouls = fouls?.second,
                homeYellowCards = yellowCards?.first ?: 0,
                awayYellowCards = yellowCards?.second ?: 0,
                homeRedCards = redCards?.first ?: 0,
                awayRedCards = redCards?.second ?: 0,
                homeXg = xgPair?.first,
                awayXg = xgPair?.second,
                homeFormText = formPair?.first,
                awayFormText = formPair?.second,
                rawSnippet = cleanedText.take(260),
            )
        }

        private fun findIntPair(
            lines: List<String>,
            afterRegex: Regex,
            aroundRegex: Regex,
        ): Pair<Int, Int>? {
            for (line in lines) {
                aroundRegex.find(line)?.let { m ->
                    val a = m.groupValues[1].toIntOrNull()
                    val b = m.groupValues[2].toIntOrNull()
                    if (a != null && b != null) return a to b
                }
                afterRegex.find(line)?.let { m ->
                    val a = m.groupValues[1].toIntOrNull()
                    val b = m.groupValues[2].toIntOrNull()
                    if (a != null && b != null) return a to b
                }
            }
            return null
        }

        private fun findDoublePair(
            lines: List<String>,
            afterRegex: Regex,
            aroundRegex: Regex,
        ): Pair<Double, Double>? {
            for (line in lines) {
                aroundRegex.find(line)?.let { m ->
                    val a = m.groupValues[1].toDoubleOrNull()
                    val b = m.groupValues[2].toDoubleOrNull()
                    if (a != null && b != null) return a to b
                }
                afterRegex.find(line)?.let { m ->
                    val a = m.groupValues[1].toDoubleOrNull()
                    val b = m.groupValues[2].toDoubleOrNull()
                    if (a != null && b != null) return a to b
                }
            }
            return null
        }

        private fun extractFormPair(normalizedText: String): Pair<String, String>? {
            FORM_PAIR_REGEX.find(normalizedText)?.let { match ->
                val f1 = formatFormToken(match.groupValues[1])
                val f2 = formatFormToken(match.groupValues[2])
                if (f1.isNotBlank() && f2.isNotBlank()) return f1 to f2
            }
            val singles = FORM_SINGLE_REGEX.findAll(normalizedText)
                .map { formatFormToken(it.groupValues[1]) }
                .filter { it.isNotBlank() }
                .toList()
            if (singles.size >= 2) {
                return singles[0] to singles[1]
            }
            return null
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
                .joinToString("-")
    }
}
