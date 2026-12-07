package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ScannedMatchData(
    val homeTeam: String,
    val awayTeam: String,
    val minute: Int,
    val homeScore: Int,
    val awayScore: Int,
    val isLive: Boolean,
    val homeOdd: Double,
    val drawOdd: Double,
    val awayOdd: Double,
    val over25Odd: Double? = null,
    val cornerLine: Double? = null,
    val cornerOverOdd: Double? = null,
    val liveHomeCorners: Int? = null,
    val liveAwayCorners: Int? = null,
    val throwInLine: Double? = null,
    val throwInOverOdd: Double? = null,
    val redCardYesOdd: Double? = null,
    val liveYellowCards: Int = 0,
    val rawSnippet: String = "",
)

class ScreenScanner {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun scanBitmap(bitmap: Bitmap): Result<ScannedMatchData> = runCatching {
        val image = InputImage.fromBitmap(bitmap, 0)
        val visionText = recognizeText(image)
        val orderedText = extractOrderedText(visionText)
        parseScreenText(orderedText)
            ?: throw IllegalStateException(
                "Ekranda okunabilir maç ve oran formatı bulunamadı. Takım adları ve 1-X-2 oranları görünür olmalıdır.",
            )
    }

    suspend fun scanImageUri(context: Context, uri: Uri): Result<ScannedMatchData> = runCatching {
        val bitmap = decodeBitmapFromUri(context, uri)
        scanBitmap(bitmap).getOrThrow()
    }

    private suspend fun recognizeText(image: InputImage): Text =
        suspendCancellableCoroutine { continuation ->
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }
                .addOnFailureListener { error ->
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
        }

    @Suppress("DEPRECATION")
    private fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = false
            }
        } else {
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
    }

    private fun extractOrderedText(visionText: Text): String {
        val lines = visionText.textBlocks
            .flatMap { it.lines }
            .sortedWith(
                compareBy<Text.Line>(
                    { (it.boundingBox?.top ?: 0) / 24 },
                    { it.boundingBox?.left ?: 0 },
                ),
            )
        return if (lines.isNotEmpty()) {
            lines.joinToString("\n") { it.text }
        } else {
            visionText.text
        }
    }

    companion object {
        // Pure ASCII, flag-free regexes for 100% compatibility with Android ICU PatternNative
        private val MINUTE_REGEX = Regex(
            """(?:dk\.?\s*(\d{1,3}(?:\+\d{1,2})?)|(\d{1,3})(?:\+\d{1,2})?\s*[']|(\d{1,3})\s*\.?\s*dk)""",
        )
        private val HALFTIME_REGEX = Regex("""\b(?:iy|ht|devre\s*arasi)\b""")
        private val SCORE_REGEX = Regex("""\b([0-9]|1[0-5])\s*(?:-|:)\s*([0-9]|1[0-5])\b""")
        private val CLOCK_TIME_REGEX = Regex("""\b(?:1\d|2[0-3]):[0-5]\d\b""")
        private val LABELED_1X2_REGEX = Regex(
            """(?:ms\s*1|1)\s*(?:=|:)?\s*(\d{1,2}\.\d{2}).*?(?:ms\s*0|ms\s*x|0|x)\s*(?:=|:)?\s*(\d{1,2}\.\d{2}).*?(?:ms\s*2|2)\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val OVER_25_REGEX = Regex(
            """(?:2\.5\s*(?:ust|over)|(?:ust|over)\s*2\.5)\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val CORNER_LINE_ODD_REGEX = Regex(
            """korner\s*(?:toplam)?\s*(\d{1,2}\.5)?\s*(?:ust|over)?\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val LIVE_CORNERS_REGEX = Regex(
            """korner(?:ler)?\s*(?:=|:)?\s*(\d{1,2})\s*(?:-|:)\s*(\d{1,2})""",
        )
        private val THROWIN_LINE_ODD_REGEX = Regex(
            """tac\s*(?:toplam)?\s*(\d{2}\.5)?\s*(?:ust|over)?\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val RED_CARD_ODD_REGEX = Regex(
            """kirmizi\s*kart\s*(?:var|olur)?\s*(?:=|:)?\s*(\d{1,2}\.\d{2})""",
        )
        private val YELLOW_CARDS_REGEX = Regex(
            """sari\s*kart\s*(?:=|:)?\s*(\d{1,2})(?:\s*(?:-|:)\s*(\d{1,2}))?""",
        )
        private val DECIMAL_ODD_REGEX = Regex("""\b(\d{1,2}\.\d{2})\b""")
        private val DECIMAL_COMMA_REGEX = Regex("""(\d),(\d)""")
        private val TEAM_SEPARATOR_REGEX = Regex("""\s+(?:vs\.?|v\.?|-)\s+""")

        private val NOISE_WORDS = setOf(
            "canli", "iddaa", "nesine", "misli", "bilyoner", "tuttur",
            "mac", "oran", "oranlar", "ms", "ms1", "ms0", "ms2", "iy",
            "alt", "ust", "kg", "var", "yok", "bahis", "kupon", "favori",
            "istatistik", "canli skor", "futbol", "super lig",
            "1x2", "handikap", "korner", "gol", "tac", "kart", "kirmizi kart", "sari kart",
        )

        fun parseScreenText(rawText: String): ScannedMatchData? {
            val cleanedText = rawText
                .replace('\u00A0', ' ')
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")

            if (cleanedText.isBlank()) return null

            val normalized = foldForKeywords(cleanedText)

            val minute = extractMinute(normalized)
            val scorePair = extractScore(normalized)
            val isLive = minute > 0 || HALFTIME_REGEX.containsMatchIn(normalized) || scorePair != null

            val over25Odd = OVER_25_REGEX.find(normalized)
                ?.groupValues
                ?.getOrNull(1)
                ?.toDoubleOrNull()
                ?.takeIf { it in 1.05..20.0 }

            val cornerMatch = CORNER_LINE_ODD_REGEX.find(normalized)
            val cornerLine = cornerMatch?.groupValues?.getOrNull(1)
                ?.takeIf { it.isNotBlank() }
                ?.toDoubleOrNull()
            val cornerOverOdd = cornerMatch?.groupValues?.getOrNull(2)
                ?.toDoubleOrNull()
                ?.takeIf { it in 1.10..15.0 }

            val liveCorners = LIVE_CORNERS_REGEX.find(normalized)?.let {
                val h = it.groupValues[1].toIntOrNull()
                val a = it.groupValues[2].toIntOrNull()
                if (h != null && a != null) h to a else null
            }

            val throwInMatch = THROWIN_LINE_ODD_REGEX.find(normalized)
            val throwInLine = throwInMatch?.groupValues?.getOrNull(1)
                ?.takeIf { it.isNotBlank() }
                ?.toDoubleOrNull()
            val throwInOverOdd = throwInMatch?.groupValues?.getOrNull(2)
                ?.toDoubleOrNull()
                ?.takeIf { it in 1.10..15.0 }

            val redCardOdd = RED_CARD_ODD_REGEX.find(normalized)
                ?.groupValues
                ?.getOrNull(1)
                ?.toDoubleOrNull()
                ?.takeIf { it in 1.20..25.0 }

            val yellowCards = YELLOW_CARDS_REGEX.find(normalized)?.let {
                val y1 = it.groupValues[1].toIntOrNull() ?: 0
                val y2 = it.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
                y1 + y2
            } ?: 0

            val oddsTriple = extractThreeWayOdds(normalized) ?: return null
            val teams = extractTeamPair(cleanedText) ?: ("Ev Sahibi" to "Deplasman")

            return ScannedMatchData(
                homeTeam = teams.first,
                awayTeam = teams.second,
                minute = minute,
                homeScore = scorePair?.first ?: 0,
                awayScore = scorePair?.second ?: 0,
                isLive = isLive,
                homeOdd = oddsTriple.first,
                drawOdd = oddsTriple.second,
                awayOdd = oddsTriple.third,
                over25Odd = over25Odd,
                cornerLine = cornerLine,
                cornerOverOdd = cornerOverOdd,
                liveHomeCorners = liveCorners?.first,
                liveAwayCorners = liveCorners?.second,
                throwInLine = throwInLine,
                throwInOverOdd = throwInOverOdd,
                redCardYesOdd = redCardOdd,
                liveYellowCards = yellowCards,
                rawSnippet = cleanedText.take(260),
            )
        }

        private fun foldForKeywords(input: String): String {
            val sb = StringBuilder(input.length)
            for (ch in input) {
                sb.append(
                    when (ch) {
                        'ç', 'Ç' -> 'c'
                        'ğ', 'Ğ' -> 'g'
                        'ı', 'İ', 'I' -> 'i'
                        'ö', 'Ö' -> 'o'
                        'ş', 'Ş' -> 's'
                        'ü', 'Ü' -> 'u'
                        '’', '′' -> '\''
                        '–', '—' -> '-'
                        else -> ch.lowercaseChar()
                    },
                )
            }
            return DECIMAL_COMMA_REGEX.replace(sb.toString(), "$1.$2")
        }

        private fun extractMinute(normalizedText: String): Int {
            val match = MINUTE_REGEX.find(normalizedText)
            if (match != null) {
                val candidate = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
                val min = candidate?.substringBefore('+')?.toIntOrNull()
                if (min != null && min in 1..130) return min
            }
            if (HALFTIME_REGEX.containsMatchIn(normalizedText)) return 45
            return 0
        }

        private fun extractScore(normalizedText: String): Pair<Int, Int>? {
            for (line in normalizedText.lines()) {
                if (line.contains("korner") || line.contains("tac") || line.contains("kart")) continue
                if (CLOCK_TIME_REGEX.containsMatchIn(line)) continue
                for (match in SCORE_REGEX.findAll(line)) {
                    val start = match.range.first
                    val end = match.range.last
                    val prevChar = line.getOrNull(start - 1)
                    val nextChar = line.getOrNull(end + 1)
                    if (prevChar == '.' || nextChar == '.') continue
                    val h = match.groupValues[1].toIntOrNull() ?: continue
                    val a = match.groupValues[2].toIntOrNull() ?: continue
                    if (h in 0..15 && a in 0..15) {
                        return h to a
                    }
                }
            }
            return null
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

            val validOdds = DECIMAL_ODD_REGEX.findAll(singleLine)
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

        private fun extractTeamPair(originalText: String): Pair<String, String>? {
            for (line in originalText.lines()) {
                val lowerLine = foldForKeywords(line)
                if (lowerLine.contains("korner") || lowerLine.contains("tac") || lowerLine.contains("kart")) {
                    continue
                }
                val cleanedLine = foldSpacesAndScores(line)
                val sepMatch = TEAM_SEPARATOR_REGEX.find(cleanedLine.lowercase(Locale.US))
                if (sepMatch != null) {
                    val left = sanitizeTeamName(cleanedLine.substring(0, sepMatch.range.first))
                    val right = sanitizeTeamName(cleanedLine.substring(sepMatch.range.last + 1))
                    if (isPlausibleTeam(left) && isPlausibleTeam(right)) {
                        return left to right
                    }
                }
            }

            val candidates = originalText.lines()
                .filterNot {
                    val f = foldForKeywords(it)
                    f.contains("korner") || f.contains("tac") || f.contains("kart")
                }
                .map { sanitizeTeamName(it) }
                .filter { isPlausibleTeam(it) }
                .distinct()

            if (candidates.size >= 2) {
                return candidates[0] to candidates[1]
            }
            return null
        }

        private fun foldSpacesAndScores(line: String): String {
            var s = line.replace('–', '-').replace('—', '-')
            s = SCORE_REGEX.replace(s, " - ")
            return s.trim()
        }

        private fun sanitizeTeamName(raw: String): String {
            val withoutOdds = DECIMAL_ODD_REGEX.replace(DECIMAL_COMMA_REGEX.replace(raw, "$1.$2"), " ")
            val sb = StringBuilder(withoutOdds.length)
            for (ch in withoutOdds) {
                sb.append(if (ch.isLetter() || ch == '.' || ch.isWhitespace()) ch else ' ')
            }
            return sb.toString()
                .trim()
                .split(Regex("""\s+"""))
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }

        private fun isPlausibleTeam(candidate: String): Boolean {
            if (candidate.length !in 3..28) return false
            val folded = foldForKeywords(candidate)
            if (folded in NOISE_WORDS) return false
            return candidate.any { it.isLetter() }
        }
    }
}
