package com.example.domain

import org.json.JSONArray
import org.json.JSONObject

enum class UserRole(
    val displayName: String,
    val shortName: String,
    val description: String,
    val canManageStudents: Boolean,
    val canManageExams: Boolean,
    val canScanOmr: Boolean,
    val canViewReports: Boolean,
) {
    SYSTEM_ADMIN(
        displayName = "System Administrator",
        shortName = "Admin",
        description = "Full access to students, imports, examinations, OMR scanning, reports, and local backups.",
        canManageStudents = true,
        canManageExams = true,
        canScanOmr = true,
        canViewReports = true,
    ),
    EXAM_ADMIN(
        displayName = "Examination Administrator",
        shortName = "Exam Admin",
        description = "Create examinations, prepare 100-question answer keys, configure marks, and manage processing.",
        canManageStudents = false,
        canManageExams = true,
        canScanOmr = true,
        canViewReports = true,
    ),
    TEACHER(
        displayName = "Teacher",
        shortName = "Teacher",
        description = "View student rosters, examine class results, and export academic performance reports.",
        canManageStudents = false,
        canManageExams = false,
        canScanOmr = false,
        canViewReports = true,
    ),
    OMR_OPERATOR(
        displayName = "OMR Operator",
        shortName = "OMR Op",
        description = "Capture or upload answer sheets, review flagged blanks/multiple marks, and save scores.",
        canManageStudents = false,
        canManageExams = false,
        canScanOmr = true,
        canViewReports = true,
    ),
}

enum class ExamStatus(val label: String) {
    DRAFT("Draft"),
    ACTIVE("Active"),
    GRADING("Grading"),
    COMPLETED("Completed"),
}

enum class BubbleOption(val code: String) {
    A("A"),
    B("B"),
    C("C"),
    D("D"),
    ;

    companion object {
        fun fromCode(raw: String): BubbleOption =
            entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) } ?: A
    }
}

enum class DetectedMark(val code: String, val label: String) {
    A("A", "A"),
    B("B", "B"),
    C("C", "C"),
    D("D", "D"),
    BLANK("BLANK", "Blank"),
    MULTI("MULTI", "Multiple"),
    ;

    val isFlagged: Boolean get() = this == BLANK || this == MULTI

    companion object {
        fun fromCode(raw: String): DetectedMark =
            entries.firstOrNull { it.code.equals(raw.trim(), ignoreCase = true) } ?: BLANK
    }
}

data class QuestionConfig(
    val number: Int,
    val correctOption: BubbleOption = BubbleOption.A,
    val markValue: Double = 1.0,
)

data class MarkingSummary(
    val correctCount: Int,
    val incorrectCount: Int,
    val blankCount: Int,
    val multiCount: Int,
    val obtainedMarks: Double,
    val totalMarks: Double,
    val percentage: Double,
    val gradeBand: String,
    val perQuestionStatus: Map<Int, QuestionOutcome>,
)

enum class QuestionOutcome {
    CORRECT,
    INCORRECT,
    BLANK,
    MULTI,
}

data class StudentCsvCandidate(
    val rowNumber: Int,
    val studentId: String,
    val omrRollNumber: String,
    val fullName: String,
    val grade: String,
    val section: String,
    val gender: String,
)

data class CsvRowIssue(
    val rowNumber: Int,
    val rawSummary: String,
    val reason: String,
    val isDuplicate: Boolean,
)

data class CsvImportPreview(
    val validRows: List<StudentCsvCandidate>,
    val duplicateRows: List<CsvRowIssue>,
    val invalidRows: List<CsvRowIssue>,
    val totalParsed: Int,
)

object SchoolConstants {
    val GRADES = listOf("Grade 1", "Grade 2", "Grade 3", "Grade 4", "Grade 5", "Grade 6", "Grade 7", "Grade 8")
    val SECTIONS = listOf("A", "B", "C", "D")
    val GENDERS = listOf("Female", "Male")
    val SUBJECTS = listOf(
        "Mathematics",
        "English",
        "General Science",
        "Social Studies",
        "Amharic",
        "Afaan Oromo",
        "Civics & Ethics",
        "Information Technology",
    )
}

object ExamJsonCodec {
    fun encodeAnswerKey(items: List<QuestionConfig>): String {
        val array = JSONArray()
        items.sortedBy { it.number }.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("q", item.number)
                    put("ans", item.correctOption.code)
                    put("mark", item.markValue)
                }
            )
        }
        return array.toString()
    }

    fun decodeAnswerKey(json: String, fallbackCount: Int): List<QuestionConfig> {
        if (json.isBlank()) {
            return (1..fallbackCount).map { QuestionConfig(it, BubbleOption.entries[(it - 1) % 4], 1.0) }
        }
        return runCatching {
            val array = JSONArray(json)
            val list = mutableListOf<QuestionConfig>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    QuestionConfig(
                        number = obj.optInt("q", i + 1),
                        correctOption = BubbleOption.fromCode(obj.optString("ans", "A")),
                        markValue = obj.optDouble("mark", 1.0).coerceAtLeast(0.25),
                    )
                )
            }
            if (list.isEmpty()) {
                (1..fallbackCount).map { QuestionConfig(it, BubbleOption.A, 1.0) }
            } else {
                list.sortedBy { it.number }
            }
        }.getOrElse {
            (1..fallbackCount).map { QuestionConfig(it, BubbleOption.A, 1.0) }
        }
    }

    fun encodeAnswers(map: Map<Int, DetectedMark>): String {
        val obj = JSONObject()
        map.toSortedMap().forEach { (q, mark) ->
            obj.put(q.toString(), mark.code)
        }
        return obj.toString()
    }

    fun decodeAnswers(json: String): Map<Int, DetectedMark> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val result = mutableMapOf<Int, DetectedMark>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val num = k.toIntOrNull() ?: continue
                result[num] = DetectedMark.fromCode(obj.optString(k, "BLANK"))
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun encodeFlagged(flags: Set<Int>): String {
        val arr = JSONArray()
        flags.sorted().forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeFlagged(json: String): Set<Int> {
        if (json.isBlank()) return emptySet()
        return runCatching {
            val arr = JSONArray(json)
            buildSet {
                for (i in 0 until arr.length()) {
                    add(arr.getInt(i))
                }
            }
        }.getOrDefault(emptySet())
    }
}
