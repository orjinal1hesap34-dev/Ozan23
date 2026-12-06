package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.graphics.ImageDecoder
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
                "Ekranda okunabilir maç ve oran formatı bulunamadı. Takım adları ve 3 oran (1-X-2) görünür olmalıdır.",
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
        private val MINUTE_REGEX = Regex(
            pattern = """(?i)(?:dk\.?\s*(\d{1,3}(?:\+\d{1,2})?)|(\d{1,3})(?:\+\d{1,2})?\s*['’′]|(\d{1,3})\s*\.?\s*dk)""",
        )
        private val HALFTIME_REGEX = Regex("""(?i)\b(?:İY|IY|HT|DEVRE\s*ARASI)\b""")
        private val SCORE_REGEX = Regex("""(?<!\d[.,])\b([0-9]|1[0-5])\s*[-:]\s*([0-9]|1[0-5])\b(?![.,]\d)""")
        private val VS_TEAMS_REGEX = Regex(
            """([A-Za-zÇĞİÖŞÜçğıöşü0-9.\s]{2,26}?)\s+(?:vs\.?|v\.?|-|–)\s+([A-Za-zÇĞİÖŞÜçğıöşü0-9.\s]{2,26})""",
            RegexOption.IGNORE_CASE,
        )
        private val LABELED_1X2_REGEX = Regex(
            """(?i)(?:MS\s*1|1)\s*[:=]?\s*(\d{1,2}[.,]\d{2}).*?(?:MS\s*0|MS\s*X|0|X)\s*[:=]?\s*(\d{1,2}[.,]\d{2}).*?(?:MS\s*2|2)\s*[:=]?\s*(\d{1,2}[.,]\d{2})""",
        )
        private val OVER_25_REGEX = Regex(
            """(?i)(?:2[.,]5\s*(?:ÜST|UST|OVER)|(?:ÜST|UST|OVER)\s*2[.,]5)\s*[:=]?\s*(\d{1,2}[.,]\d{2})""",
        )
        private val DECIMAL_ODD_REGEX = Regex("""\b(\d{1,2}[.,]\d{2})\b""")

        private val NOISE_WORDS = setOf(
            "canli", "canlı", "iddaa", "nesine", "misli", "bilyoner", "tuttur",
            "mac", "maç", "oran", "oranlar", "ms", "ms1", "ms0", "ms2", "iy",
            "alt", "ust", "üst", "kg", "var", "yok", "bahis", "kupon", "favori",
            "istatistik", "canli skor", "canlı skor", "futbol", "super lig", "süper lig",
            "1x2", "handikap", "korner", "gol",
        )

        fun parseScreenText(rawText: String): ScannedMatchData? {
            val cleanedText = rawText
                .replace('\u00A0', ' ')
                .lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")

            if (cleanedText.isBlank()) return null

            val minute = extractMinute(cleanedText)
            val scorePair = extractScore(cleanedText)
            val isLive = minute > 0 || HALFTIME_REGEX.containsMatchIn(cleanedText) || scorePair != null

            val over25Odd = OVER_25_REGEX.find(cleanedText)
                ?.groupValues
                ?.getOrNull(1)
                ?.replace(',', '.')
                ?.toDoubleOrNull()
                ?.takeIf { it in 1.05..20.0 }

            val oddsTriple = extractThreeWayOdds(cleanedText) ?: return null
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
                rawSnippet = cleanedText.take(220),
            )
        }

        private fun extractMinute(text: String): Int {
            val match = MINUTE_REGEX.find(text)
            if (match != null) {
                val candidate = match.groupValues.drop(1).firstOrNull { it.isNotBlank() }
                val min = candidate?.substringBefore('+')?.toIntOrNull()
                if (min != null && min in 1..130) return min
            }
            if (HALFTIME_REGEX.containsMatchIn(text)) return 45
            return 0
        }

        private fun extractScore(text: String): Pair<Int, Int>? {
            val lines = text.lines()
            for (line in lines) {
                // Skip kickoff times like 20:45 or 19:00
                if (Regex("""\b(?:1\d|2[0-3]):[0-5]\d\b""").containsMatchIn(line)) continue
                val match = SCORE_REGEX.find(line) ?: continue
                val h = match.groupValues[1].toIntOrNull() ?: continue
                val a = match.groupValues[2].toIntOrNull() ?: continue
                if (h in 0..15 && a in 0..15) {
                    return h to a
                }
            }
            return null
        }

        private fun extractThreeWayOdds(text: String): Triple<Double, Double, Double>? {
            val singleLine = text.replace('\n', ' ')
            LABELED_1X2_REGEX.find(singleLine)?.let { match ->
                val o1 = match.groupValues[1].replace(',', '.').toDoubleOrNull()
                val oX = match.groupValues[2].replace(',', '.').toDoubleOrNull()
                val o2 = match.groupValues[3].replace(',', '.').toDoubleOrNull()
                if (isValidOdd(o1) && isValidOdd(oX) && isValidOdd(o2)) {
                    return Triple(o1!!, oX!!, o2!!)
                }
            }

            // Look for 3 decimal odds in sequence while ignoring "2.5" line markers
            val validOdds = DECIMAL_ODD_REGEX.findAll(singleLine)
                .mapNotNull { it.groupValues[1].replace(',', '.').toDoubleOrNull() }
                .filter { isValidOdd(it) && it != 2.50 && it != 1.50 && it != 3.50 }
                .toList()

            if (validOdds.size >= 3) {
                // Verify reasonable overround for 1X2 (sum of 1/o roughly 0.90..1.35)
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

        private fun extractTeamPair(text: String): Pair<String, String>? {
            for (line in text.lines()) {
                val cleanedLine = line
                    .replace(SCORE_REGEX, " - ")
                    .replace(MINUTE_REGEX, " ")
                    .trim()
                val vsMatch = VS_TEAMS_REGEX.find(cleanedLine)
                if (vsMatch != null) {
                    val t1 = sanitizeTeamName(vsMatch.groupValues[1])
                    val t2 = sanitizeTeamName(vsMatch.groupValues[2])
                    if (isPlausibleTeam(t1) && isPlausibleTeam(t2)) {
                        return t1 to t2
                    }
                }
            }

            val candidates = text.lines()
                .map { sanitizeTeamName(it) }
                .filter { isPlausibleTeam(it) }
                .distinct()

            if (candidates.size >= 2) {
                return candidates[0] to candidates[1]
            }
            return null
        }

        private fun sanitizeTeamName(raw: String): String {
            return raw
                .replace(DECIMAL_ODD_REGEX, " ")
                .replace(MINUTE_REGEX, " ")
                .replace(Regex("""\b\d+\b"""), " ")
                .replace(Regex("""[^\p{L}\s.]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        private fun isPlausibleTeam(candidate: String): Boolean {
            if (candidate.length !in 3..28) return false
            val lower = candidate.lowercase(Locale.forLanguageTag("tr-TR"))
            if (lower in NOISE_WORDS) return false
            return candidate.any { it.isLetter() }
        }
    }
}
