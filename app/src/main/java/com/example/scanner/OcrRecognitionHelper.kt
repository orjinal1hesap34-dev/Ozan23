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

enum class ScanTargetMode {
    AUTO,
    ODDS,
    STATS,
    HISTORY,
}

enum class DetectedScanType {
    ODDS,
    STATS,
    HISTORY,
    BOTH,
}

class OcrRecognitionHelper {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeTextFromBitmap(bitmap: Bitmap): String {
        val image = InputImage.fromBitmap(bitmap, 0)
        val visionText = recognizeText(image)
        return extractOrderedText(visionText)
    }

    suspend fun recognizeTextFromUri(context: Context, uri: Uri): String {
        val bitmap = decodeBitmapFromUri(context, uri)
        return try {
            recognizeTextFromBitmap(bitmap)
        } finally {
            bitmap.recycle()
        }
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
}

object OcrTextParsers {
    // Pure ASCII, flag-free regexes for 100% compatibility with Android ICU PatternNative
    val DECIMAL_ODD_REGEX = Regex("""\b(\d{1,2}\.\d{2})\b""")
    val DECIMAL_COMMA_REGEX = Regex("""(\d),(\d)""")
    private val MINUTE_REGEX = Regex(
        """(?:dk\.?\s*(\d{1,3}(?:\+\d{1,2})?)|(\d{1,3})(?:\+\d{1,2})?\s*[']|(\d{1,3})\s*\.?\s*dk|\b(\d{1,3})\+\d{1,2}\b)""",
    )
    private val FIRST_HALF_SHORT_REGEX = Regex("""\b1\.?\s*y\b""")
    private val SECOND_HALF_SHORT_REGEX = Regex("""\b2\.?\s*y\b""")
    val HALFTIME_REGEX = Regex("""\b(?:iy|ht|devre\s*arasi)\b""")
    private val SCORE_REGEX = Regex("""\b([0-9]|1[0-5])\s*(?:-|:)\s*([0-9]|1[0-5])\b""")
    private val CLOCK_TIME_REGEX = Regex("""\b(?:1\d|2[0-3]):[0-5]\d\b""")
    private val TEAM_SEPARATOR_REGEX = Regex("""\s+(?:vs\.?|v\.?|-)\s+""")
    private val PERCENT_TOKEN_REGEX = Regex("""%\s*\d{1,3}|\d{1,3}\s*%""")

    private val STATS_LINE_KEYWORDS = listOf(
        "topla oynama", "toplam sut", "isabetli sut", "tehlikeli atak",
        "korner", "faul", "sari kart", "kirmizi kart", "xg", "son 5",
        "form", "possession", "shots", "dangerous", "corners", "fouls",
    )

    private val NOISE_WORDS = setOf(
        "canli", "iddaa", "nesine", "misli", "bilyoner", "tuttur",
        "mac", "oran", "oranlar", "ms", "ms1", "ms0", "ms2", "iy",
        "alt", "ust", "kg", "var", "yok", "bahis", "kupon", "favori",
        "istatistik", "istatistikler", "canli skor", "futbol", "super lig",
        "1x2", "handikap", "korner", "gol", "tac", "kart", "kirmizi kart",
        "sari kart", "topla oynama", "toplam sut", "isabetli sut",
        "tehlikeli atak", "faul", "xg", "son 5 mac", "form",
    )

    fun cleanLines(rawText: String): String =
        rawText
            .replace('\u00A0', ' ')
            .lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .joinToString("\n")

    fun foldForKeywords(input: String): String {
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

    fun extractMinute(normalizedText: String): Int {
        val match = MINUTE_REGEX.find(normalizedText)
        if (match != null) {
            val candidate = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
            val min = candidate?.substringBefore('+')?.toIntOrNull()
            if (min != null && min in 1..130) return min
        }
        if (HALFTIME_REGEX.containsMatchIn(normalizedText)) return 45
        return 0
    }

    fun extractMatchPeriod(normalizedText: String, minute: Int = extractMinute(normalizedText)): String {
        val hasSecondHalfMarker = normalizedText.contains("2. yari") ||
            normalizedText.contains("2.yari") ||
            normalizedText.contains("ikinci yari") ||
            normalizedText.contains("2nd half") ||
            SECOND_HALF_SHORT_REGEX.containsMatchIn(normalizedText)
        if (hasSecondHalfMarker || minute >= 46) {
            return "SECOND_HALF"
        }

        val hasFirstHalfMarker = normalizedText.contains("1. yari") ||
            normalizedText.contains("1.yari") ||
            normalizedText.contains("ilk yari") ||
            normalizedText.contains("1st half") ||
            FIRST_HALF_SHORT_REGEX.containsMatchIn(normalizedText)

        val hasHtToken = Regex("""\bht\b""").containsMatchIn(normalizedText)
        val hasIyToken = Regex("""\biy\b""").containsMatchIn(normalizedText)
        val hasHalfTimeMarker = normalizedText.contains("devre arasi") ||
            normalizedText.contains("half time") ||
            hasHtToken ||
            (hasIyToken && !hasFirstHalfMarker && minute !in 1..44)
        if (hasHalfTimeMarker) {
            return "HALF_TIME"
        }

        if (hasFirstHalfMarker || minute in 1..45) {
            return "FIRST_HALF"
        }

        return "PRE_MATCH"
    }

    fun extractScore(normalizedText: String): Pair<Int, Int>? {
        for (line in normalizedText.lines()) {
            if (STATS_LINE_KEYWORDS.any { line.contains(it) } || line.contains("tac")) continue
            if (CLOCK_TIME_REGEX.containsMatchIn(line)) continue
            if (PERCENT_TOKEN_REGEX.containsMatchIn(line)) continue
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

    fun extractTeamPair(originalText: String): Pair<String, String>? {
        for (line in originalText.lines()) {
            val lowerLine = foldForKeywords(line)
            if (STATS_LINE_KEYWORDS.any { lowerLine.contains(it) } || lowerLine.contains("tac")) {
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
                STATS_LINE_KEYWORDS.any { kw -> f.contains(kw) } || f.contains("tac")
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
        if (folded.startsWith("ms") || folded.contains("ust") || folded.contains("alt")) return false
        return candidate.any { it.isLetter() }
    }
}

object SmartScanClassifier {

    fun detectType(rawText: String): DetectedScanType {
        val hasOdds = OddsScannerRobot.parseOddsText(rawText) != null
        val hasStats = StatsScannerRobot.parseStatsText(rawText) != null
        val historyData = HistoryFormRobot.parseHistoryText(rawText)
        val hasDedicatedHistory = historyData != null && (
            !hasStats ||
                historyData.h2hMatchesCount > 0 ||
                historyData.homeAvgGoalsScored != null
            )
        val count = listOf(hasOdds, hasStats, hasDedicatedHistory).count { it }
        return when {
            count >= 2 -> DetectedScanType.BOTH
            hasStats -> DetectedScanType.STATS
            historyData != null -> DetectedScanType.HISTORY
            else -> DetectedScanType.ODDS
        }
    }
}
