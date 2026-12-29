package com.example.domain

import kotlin.math.roundToInt

/**
 * Automatic Examination Marking Engine following the Arabsa proposal rules:
 * - Correct answer: receives configured custom question mark (supports decimals like 1.5, 2.0)
 * - Incorrect answer: 0.0
 * - Blank answer: 0.0
 * - Multiple-mark answer: 0.0 (flagged for review)
 * - Negative marking: DISABLED
 */
object MarkingEngine {
    fun evaluate(
        answerKey: List<QuestionConfig>,
        studentAnswers: Map<Int, DetectedMark>,
    ): MarkingSummary {
        var correct = 0
        var incorrect = 0
        var blank = 0
        var multi = 0
        var obtained = 0.0
        var total = 0.0
        val outcomes = mutableMapOf<Int, QuestionOutcome>()

        for (question in answerKey) {
            total += question.markValue
            val detected = studentAnswers[question.number] ?: DetectedMark.BLANK
            when (detected) {
                DetectedMark.BLANK -> {
                    blank++
                    outcomes[question.number] = QuestionOutcome.BLANK
                }
                DetectedMark.MULTI -> {
                    multi++
                    outcomes[question.number] = QuestionOutcome.MULTI
                }
                else -> {
                    if (detected.code == question.correctOption.code) {
                        correct++
                        obtained += question.markValue
                        outcomes[question.number] = QuestionOutcome.CORRECT
                    } else {
                        incorrect++
                        outcomes[question.number] = QuestionOutcome.INCORRECT
                    }
                }
            }
        }

        val roundedObtained = (obtained * 100.0).roundToInt() / 100.0
        val roundedTotal = (total * 100.0).roundToInt() / 100.0
        val percentage = if (roundedTotal > 0.0) {
            ((roundedObtained / roundedTotal) * 1000.0).roundToInt() / 10.0
        } else {
            0.0
        }

        return MarkingSummary(
            correctCount = correct,
            incorrectCount = incorrect,
            blankCount = blank,
            multiCount = multi,
            obtainedMarks = roundedObtained,
            totalMarks = roundedTotal,
            percentage = percentage,
            gradeBand = computeBand(percentage),
            perQuestionStatus = outcomes,
        )
    }

    fun computeBand(percentage: Double): String = when {
        percentage >= 90.0 -> "Excellent"
        percentage >= 80.0 -> "Very Good"
        percentage >= 70.0 -> "Good"
        percentage >= 50.0 -> "Satisfactory"
        else -> "Needs Support"
    }

    fun formatMark(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format("%.2f", value).trimEnd('0').trimEnd('.')
        }
    }
}
