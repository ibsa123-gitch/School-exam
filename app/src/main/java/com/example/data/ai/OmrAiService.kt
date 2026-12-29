package com.example.data.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.domain.DetectedMark
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToInt

private const val TAG = "OmrAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class OmrScanOutput(
    val detectedRollNumber: String,
    val detectedStudentId: String,
    val answers: Map<Int, DetectedMark>,
    val flaggedQuestions: Set<Int>,
    val confidenceNote: String,
)

class OmrAiService {

    private val omrResponseSchema = Schema.obj(
        properties = mapOf(
            "detectedRollNumber" to Schema.string(description = "OMR Roll Number read from sheet, or empty string if unreadable"),
            "detectedStudentId" to Schema.string(description = "Student ID read from sheet, or empty string if unreadable"),
            "confidenceNote" to Schema.string(description = "Brief note describing sheet clarity, lighting, tilt, or unclear rows"),
            "answers" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "q" to Schema.integer(description = "Question number starting from 1"),
                        "mark" to Schema.enumeration(
                            values = listOf("A", "B", "C", "D", "BLANK", "MULTI"),
                            description = "Detected bubble selection for the question",
                        ),
                        "unclear" to Schema.boolean(description = "True if the mark is faint, smudged, erased, or ambiguous"),
                    ),
                ),
                description = "Detected answer entries for every question from 1 to questionCount",
            ),
        ),
        optionalProperties = listOf("detectedRollNumber", "detectedStudentId"),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = omrResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary OMR model timed out after ${PRIMARY_TIMEOUT_MS}ms; trying fallback", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary OMR model transient failure; trying fallback", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun scanAnswerSheet(
        context: Context,
        imageUri: Uri,
        questionCount: Int,
        examTitle: String,
    ): OmrScanOutput {
        val bitmap = withContext(Dispatchers.IO) { decodeScaledBitmap(context, imageUri, maxDim = 1600) }
            ?: throw IllegalArgumentException("Could not read image file. Please select another answer sheet photo.")

        try {
            val promptText = """
You are an Optical Mark Recognition (OMR) scanner for Arabsa Primary & Middle School.
Examine this answer sheet image for exam "$examTitle" containing exactly $questionCount multiple-choice questions with options A, B, C, and D.

Instructions:
1. Extract the Student ID and OMR Roll Number if visible on the sheet (otherwise return empty strings).
2. For EVERY question from 1 to $questionCount:
   - Return A, B, C, or D when exactly one bubble is clearly shaded/marked.
   - Return BLANK when no bubble is marked.
   - Return MULTI when two or more bubbles are shaded/marked in the same row.
   - Set unclear=true whenever a bubble is faint, smudged, partially erased, circled lightly, or hard to verify.
3. Provide a concise confidenceNote summarizing image clarity, alignment, and any rows needing manual review.
""".trimIndent()

            val prompt = content {
                image(bitmap)
                text(promptText)
            }

            val jsonString = runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonString.isBlank()) {
                throw IllegalStateException("OMR vision model returned an empty response.")
            }

            val root = JSONObject(jsonString)
            val roll = root.optString("detectedRollNumber", "").trim()
            val sid = root.optString("detectedStudentId", "").trim()
            val note = root.optString("confidenceNote", "Answer sheet scanned. Please review flagged items.")
                .trim()
                .take(400)

            val answers = (1..questionCount).associateWith { DetectedMark.BLANK }.toMutableMap()
            val flagged = mutableSetOf<Int>()

            val arr = root.optJSONArray("answers")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val qNum = obj.optInt("q", i + 1)
                    if (qNum !in 1..questionCount) continue
                    val mark = DetectedMark.fromCode(obj.optString("mark", "BLANK"))
                    val unclear = obj.optBoolean("unclear", false)
                    answers[qNum] = mark
                    if (mark.isFlagged || unclear) {
                        flagged.add(qNum)
                    }
                }
            }

            // Ensure any remaining blanks are flagged for quick operator review
            answers.forEach { (q, m) -> if (m.isFlagged) flagged.add(q) }

            return OmrScanOutput(
                detectedRollNumber = roll,
                detectedStudentId = sid,
                answers = answers,
                flaggedQuestions = flagged,
                confidenceNote = note,
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while ((bounds.outWidth / sample) > maxDim * 2 || (bounds.outHeight / sample) > maxDim * 2) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
            ?: return null

        val largest = max(raw.width, raw.height)
        if (largest <= maxDim) return raw

        val scale = maxDim.toFloat() / largest.toFloat()
        val targetW = (raw.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (raw.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(raw, targetW, targetH, true)
        if (scaled != raw) raw.recycle()
        return scaled
    }
}
