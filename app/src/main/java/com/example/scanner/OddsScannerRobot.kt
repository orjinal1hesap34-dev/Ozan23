package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri

data class ScannedOddsData(
    val homeTeam: String,
    val awayTeam: String,
    val minute: Int,
    val homeScore: Int,
    val awayScore: Int,
    val isLive: Boolean,
    val matchPeriod: String = "PRE_MATCH",
    val homeOdd: Double,
    val drawOdd: Double,
    val awayOdd: Double,
    val over25Odd: Double? = null,
    val under25Odd: Double? = null,
    val bttsYesOdd: Double? = null,
    val bttsNoOdd: Double? = null,
    val cornerLine: Double? = null,
    val cornerOverOdd: Double? = null,
    val throwInLine: Double? = null,
    val throwInOverOdd: Double? = null,
    val redCardYesOdd: Double? = null,
    val rawSnippet: String = "",
)

class OddsScannerRobot(
    private val ocrHelper: OcrRecognitionHelper = OcrRecognitionHelper(),
) {

    suspend fun scanBitmap(bitmap: Bitmap): Result<ScannedOddsData> = runCatching {
        val orderedText = ocrHelper.recognizeTextFromBitmap(bitmap)
        parseOddsText(orderedText)
            ?: throw IllegalStateException(
                "Ekranda okunabilir bahis oranları (MS 1-X-2) bulunamadı. Oranlar sekmesinin görünür olduğundan emin olun.",
            )
    }

    suspend fun scanImageUri(context: Context, uri: Uri): Result<ScannedOddsData> = runCatching {
        val orderedText = ocrHelper.recognizeTextFromUri(context, uri)
        parseOddsText(orderedText)
            ?: throw IllegalStateException(
                "Görselde geçerli takım ve 1-X-2 oran üçlüsü bulunamadı.",
            )
    }

    companion object {
        // Pure ASCII, flag-free regexes for Android ICU PatternNative
        private val LABELED_1X2_REGEX = Regex(
            """(?:ms\s*1|1)\s*(?:=|:)?\s*(\d{1,2}\.\d{2}).*?(?:ms\s*0|ms\s*x|0|x)\s*(?:=|:)?\s*(\d{1,2}\.\d{2}).*?(?:ms\s*2|2)\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val OVER_25_REGEX = Regex(
            """(?:2\.5\s*(?:ust|over)|(?:ust|over)\s*2\.5)\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val UNDER_25_REGEX = Regex(
            """(?:2\.5\s*(?:alt|under)|(?:alt|under)\s*2\.5)\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val BTTS_YES_REGEX = Regex(
            """(?:kg\s*var|karsilikli\s*gol\s*var|btts\s*yes)\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val BTTS_NO_REGEX = Regex(
            """(?:kg\s*yok|karsilikli\s*gol\s*yok|btts\s*no)\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val CORNER_LINE_ODD_REGEX = Regex(
            """korner\s*(?:toplam)?\s*(\d{1,2}\.5)?\s*(?:ust|over)?\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val THROWIN_LINE_ODD_REGEX = Regex(
            """tac\s*(?:toplam)?\s*(\d{2}\.5)?\s*(?:ust|over)?\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val RED_CARD_ODD_REGEX = Regex(
            """kirmizi\s*kart\s*(?:var|olur)?\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )

        fun parseOddsText(rawText: String): ScannedOddsData? {
            val cleanedText = OcrTextParsers.cleanLines(rawText)
            if (cleanedText.isBlank()) return null

            val normalized = OcrTextParsers.foldForKeywords(cleanedText)
            val minute = OcrTextParsers.extractMinute(normalized)
            val scorePair = OcrTextParsers.extractScore(normalized)
            val matchPeriod = OcrTextParsers.extractMatchPeriod(normalized, minute)
            val isLive = minute > 0 ||
                matchPeriod != "PRE_MATCH" ||
                OcrTextParsers.HALFTIME_REGEX.containsMatchIn(normalized) ||
                scorePair != null

            val oddsTriple = extractThreeWayOdds(normalized) ?: return null
            val teams = OcrTextParsers.extractTeamPair(cleanedText) ?: ("Ev Sahibi" to "Deplasman")

            val over25Odd = OVER_25_REGEX.find(normalized)
                ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 1.05..20.0 }
            val under25Odd = UNDER_25_REGEX.find(normalized)
                ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 1.05..20.0 }
            val bttsYesOdd = BTTS_YES_REGEX.find(normalized)
                ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 1.05..15.0 }
            val bttsNoOdd = BTTS_NO_REGEX.find(normalized)
                ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 1.05..15.0 }

            val cornerMatch = CORNER_LINE_ODD_REGEX.find(normalized)
            val cornerLine = cornerMatch?.groupValues?.getOrNull(1)
                ?.takeIf { it.isNotBlank() }?.toDoubleOrNull()
            val cornerOverOdd = cornerMatch?.groupValues?.getOrNull(2)
                ?.toDoubleOrNull()?.takeIf { it in 1.10..15.0 }

            val throwInMatch = THROWIN_LINE_ODD_REGEX.find(normalized)
            val throwInLine = throwInMatch?.groupValues?.getOrNull(1)
                ?.takeIf { it.isNotBlank() }?.toDoubleOrNull()
            val throwInOverOdd = throwInMatch?.groupValues?.getOrNull(2)
                ?.toDoubleOrNull()?.takeIf { it in 1.10..15.0 }

            val redCardOdd = RED_CARD_ODD_REGEX.find(normalized)
                ?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.takeIf { it in 1.20..25.0 }

            return ScannedOddsData(
                homeTeam = teams.first,
                awayTeam = teams.second,
                minute = minute,
                homeScore = scorePair?.first ?: 0,
                awayScore = scorePair?.second ?: 0,
                isLive = isLive,
                matchPeriod = matchPeriod,
                homeOdd = oddsTriple.first,
                drawOdd = oddsTriple.second,
                awayOdd = oddsTriple.third,
                over25Odd = over25Odd,
                under25Odd = under25Odd,
                bttsYesOdd = bttsYesOdd,
                bttsNoOdd = bttsNoOdd,
                cornerLine = cornerLine,
                cornerOverOdd = cornerOverOdd,
                throwInLine = throwInLine,
                throwInOverOdd = throwInOverOdd,
                redCardYesOdd = redCardOdd,
                rawSnippet = cleanedText.take(260),
            )
        }

        private fun extractThreeWayOdds(normalizedText: String): Triple<Double, Double, Double>? {
            val singleLine = normalizedText.replace('\n', ' ')
            LABELED_1X2_REGEX.find(singleLine)?.let { match ->
                val o1 = match.groupValues[1].toDoubleOrNull()
                val oX = match.groupValues[2].toDoubleOrNull()
                val o2 = match.groupValues[3].toDoubleOrNull()
                if (isValidOdd(o1) && isValidOdd(oX) && isValidOdd(o2)) {
                    return Triple(o1!!, oX!!, o2!!)
                }
            }

            // Ignore lines that look like xG decimal pairs when falling back to bare decimal odds
            val nonStatsText = normalizedText.lines()
                .filterNot { it.contains("xg") || it.contains("beklenen gol") }
                .joinToString(" ")

            val validOdds = OcrTextParsers.DECIMAL_ODD_REGEX.findAll(nonStatsText)
                .mapNotNull { it.groupValues[1].toDoubleOrNull() }
                .filter { isValidOdd(it) && it != 2.50 && it != 1.50 && it != 3.50 && it != 9.50 }
                .toList()

            if (validOdds.size >= 3) {
                for (i in 0..validOdds.size - 3) {
                    val o1 = validOdds[i]
                    val oX = validOdds[i + 1]
                    val o2 = validOdds[i + 2]
                    val impliedSum = (1.0 / o1) + (1.0 / oX) + (1.0 / o2)
                    if (impliedSum in 0.92..1.38) {
                        return Triple(o1, oX, o2)
                    }
                }
                return Triple(validOdds[0], validOdds[1], validOdds[2])
            }
            return null
        }

        private fun isValidOdd(odd: Double?): Boolean = odd != null && odd in 1.02..45.0
    }
}
