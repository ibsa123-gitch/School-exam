package com.example.data.firebase

import androidx.annotation.Keep
import com.example.domain.BubbleOption
import com.example.domain.DetectedMark
import com.example.domain.ExamStatus
import com.example.domain.QuestionConfig
import com.example.domain.UserRole
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "School Staff",
    val email: String? = null,
    val activeRole: String = UserRole.SYSTEM_ADMIN.name,
    val schoolName: String = "Arabsa Primary & Middle School",
    val academicYear: String = "2026/27",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun roleEnum(): UserRole =
        UserRole.entries.firstOrNull { it.name == activeRole } ?: UserRole.SYSTEM_ADMIN
}

@Keep
@IgnoreExtraProperties
data class StudentDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val studentId: String = "",
    val omrRollNumber: String = "",
    val fullName: String = "",
    val grade: String = "Grade 8",
    val section: String = "A",
    val gender: String = "Female",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ExamDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val subject: String = "Mathematics",
    val grade: String = "Grade 8",
    val section: String = "All",
    val questionCount: Long = 20L,
    val status: String = ExamStatus.DRAFT.name,
    val examDate: String = "2026-12-28",
    val totalMarks: Double = 0.0,
    val answerKey: Map<String, Map<String, Any>> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun statusEnum(): ExamStatus =
        ExamStatus.entries.firstOrNull { it.name == status } ?: ExamStatus.DRAFT

    fun decodedAnswerKey(): List<QuestionConfig> {
        val count = questionCount.toInt().coerceIn(1, 100)
        return (1..count).map { num ->
            val entry = answerKey[num.toString()]
            val ans = (entry?.get("ans") as? String) ?: "A"
            val mark = (entry?.get("mark") as? Number)?.toDouble()?.coerceAtLeast(0.25) ?: 1.0
            QuestionConfig(
                number = num,
                correctOption = BubbleOption.fromCode(ans),
                markValue = mark,
            )
        }
    }
}

fun encodeAnswerKeyMap(items: List<QuestionConfig>): Map<String, Map<String, Any>> =
    items.sortedBy { it.number }.take(100).associate { q ->
        q.number.toString() to mapOf(
            "ans" to q.correctOption.code,
            "mark" to q.markValue,
        )
    }

@Keep
@IgnoreExtraProperties
data class ExamResultDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val examId: String = "",
    val studentDocId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val omrRollNumber: String = "",
    val grade: String = "",
    val section: String = "",
    val answers: Map<String, String> = emptyMap(),
    val flaggedQuestions: List<Long> = emptyList(),
    val correctCount: Long = 0L,
    val incorrectCount: Long = 0L,
    val blankCount: Long = 0L,
    val multiCount: Long = 0L,
    val obtainedMarks: Double = 0.0,
    val totalMarks: Double = 0.0,
    val percentage: Double = 0.0,
    val gradeBand: String = "Needs Support",
    val verified: Boolean = false,
    val confidenceNote: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun decodedAnswers(): Map<Int, DetectedMark> =
        answers.entries.mapNotNull { (k, v) ->
            val q = k.toIntOrNull() ?: return@mapNotNull null
            q to DetectedMark.fromCode(v)
        }.toMap()
}

@Keep
@IgnoreExtraProperties
data class ActivityLogDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val actorRole: String = "",
    val action: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)
