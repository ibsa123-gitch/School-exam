package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.domain.BubbleOption
import com.example.domain.DetectedMark
import com.example.domain.ExamStatus
import com.example.domain.MarkingEngine
import com.example.domain.QuestionConfig
import com.example.domain.StudentCsvCandidate
import com.example.domain.UserRole
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SchoolRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth get() = Firebase.auth

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to access school records.")
    }

    private fun userDocRef(uid: String) = db.collection("users").document(uid)
    private fun studentsCol(uid: String) = userDocRef(uid).collection("students")
    private fun examsCol(uid: String) = userDocRef(uid).collection("exams")
    private fun resultsCol(uid: String) = userDocRef(uid).collection("results")
    private fun logsCol(uid: String) = userDocRef(uid).collection("activityLogs")

    fun observeProfile(uid: String): Flow<UserProfileDoc?> = flow {
        if (uid.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$uid"
        emitAll(
            userDocRef(uid).snapshots()
                .map { snap ->
                    snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logStreamError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    fun observeStudents(uid: String): Flow<List<StudentDoc>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/students"
        emitAll(
            studentsCol(uid).snapshots()
                .map { snap ->
                    snap.toObjects(StudentDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareBy({ it.grade }, { it.section }, { it.fullName.lowercase() }))
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeExams(uid: String): Flow<List<ExamDoc>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/exams"
        emitAll(
            examsCol(uid).snapshots()
                .map { snap ->
                    snap.toObjects(ExamDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeResults(uid: String): Flow<List<ExamResultDoc>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/results"
        emitAll(
            resultsCol(uid).snapshots()
                .map { snap ->
                    snap.toObjects(ExamResultDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeActivityLogs(uid: String): Flow<List<ActivityLogDoc>> = flow {
        if (uid.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/activityLogs"
        emitAll(
            logsCol(uid).snapshots()
                .map { snap ->
                    snap.toObjects(ActivityLogDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                        .take(30)
                }
                .catch { error ->
                    logStreamError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    private fun logStreamError(error: Throwable, op: OperationType, path: String, uid: String) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) return
        val toLog = fsError ?: (error as? Exception)
        if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, op, path)
        }
    }

    suspend fun ensureUserProfile(): Result<Unit> {
        var path = "users/unknown"
        return try {
            val user = auth.currentUser ?: throw IllegalStateException("User not signed in")
            val uid = user.uid
            val ref = userDocRef(uid)
            path = ref.path
            val snap = ref.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to (user.displayName?.take(100)?.takeIf { it.isNotBlank() } ?: "School Administrator"),
                    "email" to user.email?.take(160),
                    "activeRole" to UserRole.SYSTEM_ADMIN.name,
                    "schoolName" to "Arabsa Primary & Middle School",
                    "academicYear" to "2026/27",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ).filterValues { it != null }
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateActiveRole(role: UserRole): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val ref = userDocRef(uid)
            path = ref.path
            ref.update(
                mapOf(
                    "activeRole" to role.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            logActivity(role.displayName, "Switched Role", "Workspace view set to ${role.displayName}.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateSchoolSetup(
        displayName: String,
        schoolName: String,
        academicYear: String,
        actorRole: String,
    ): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            val cleanDisplay = displayName.trim().take(100)
            val cleanSchool = schoolName.trim().take(140)
            val cleanYear = academicYear.trim().take(32)
            require(cleanDisplay.isNotEmpty()) { "Staff display name is required." }
            require(cleanSchool.isNotEmpty()) { "School name is required." }
            require(cleanYear.isNotEmpty()) { "Academic year is required." }
            val ref = userDocRef(uid)
            path = ref.path
            ref.update(
                mapOf(
                    "displayName" to cleanDisplay,
                    "schoolName" to cleanSchool,
                    "academicYear" to cleanYear,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            logActivity(actorRole, "Updated App Setup", "$cleanSchool • AY $cleanYear")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateExamStatus(
        examId: String,
        examTitle: String,
        newStatus: ExamStatus,
        actorRole: String,
    ): Result<Unit> {
        var path = "users/unknown/exams/$examId"
        return try {
            val uid = requireUserId()
            val ref = examsCol(uid).document(examId)
            path = ref.path
            ref.update(
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            logActivity(actorRole, "Updated Exam Status", "$examTitle marked as ${newStatus.label}.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertStudent(
        existingDocId: String?,
        studentId: String,
        omrRollNumber: String,
        fullName: String,
        grade: String,
        section: String,
        gender: String,
        actorRole: String,
    ): Result<String> {
        var path = "users/unknown/students"
        return try {
            val uid = requireUserId()
            val cleanId = studentId.trim()
            val cleanRoll = omrRollNumber.trim()
            val cleanName = fullName.trim()
            require(cleanId.length in 1..40) { "Student ID must be 1 to 40 characters." }
            require(cleanRoll.length in 1..40) { "OMR Roll Number must be 1 to 40 characters." }
            require(cleanName.length in 2..120) { "Full name must be at least 2 characters." }
            require(gender in listOf("Female", "Male")) { "Gender must be Female or Male." }

            val col = studentsCol(uid)
            if (existingDocId.isNullOrBlank()) {
                val ref = col.document()
                path = ref.path
                val payload = mapOf(
                    "userId" to uid,
                    "studentId" to cleanId,
                    "omrRollNumber" to cleanRoll,
                    "fullName" to cleanName,
                    "grade" to grade.trim().take(20),
                    "section" to section.trim().uppercase().take(8),
                    "gender" to gender,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ref.set(payload).await()
                logActivity(actorRole, "Registered Student", "$cleanName ($cleanId) • $grade-$section")
                Result.success(ref.id)
            } else {
                val ref = col.document(existingDocId)
                path = ref.path
                ref.update(
                    mapOf(
                        "studentId" to cleanId,
                        "omrRollNumber" to cleanRoll,
                        "fullName" to cleanName,
                        "grade" to grade.trim().take(20),
                        "section" to section.trim().uppercase().take(8),
                        "gender" to gender,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                logActivity(actorRole, "Updated Student", "Updated record for $cleanName ($cleanId).")
                Result.success(existingDocId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStudent(docId: String, studentName: String, actorRole: String): Result<Unit> {
        var path = "users/unknown/students/$docId"
        return try {
            val uid = requireUserId()
            val ref = studentsCol(uid).document(docId)
            path = ref.path
            ref.delete().await()
            logActivity(actorRole, "Deleted Student", "Removed $studentName from roster.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun bulkImportStudents(
        candidates: List<StudentCsvCandidate>,
        actorRole: String,
    ): Result<Int> {
        var path = "users/unknown/students"
        return try {
            val uid = requireUserId()
            val col = studentsCol(uid)
            path = col.path
            var count = 0
            candidates.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { c ->
                    val ref = col.document()
                    batch.set(
                        ref,
                        mapOf(
                            "userId" to uid,
                            "studentId" to c.studentId.trim().take(40),
                            "omrRollNumber" to c.omrRollNumber.trim().take(40),
                            "fullName" to c.fullName.trim().take(120),
                            "grade" to c.grade.trim().take(20),
                            "section" to c.section.trim().uppercase().take(8),
                            "gender" to c.gender,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                    count++
                }
                batch.commit().await()
            }
            logActivity(actorRole, "CSV Student Import", "Imported $count validated students.")
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun createOrUpdateExam(
        existingDocId: String?,
        title: String,
        subject: String,
        grade: String,
        section: String,
        status: ExamStatus,
        examDate: String,
        answerKey: List<QuestionConfig>,
        actorRole: String,
    ): Result<String> {
        var path = "users/unknown/exams"
        return try {
            val uid = requireUserId()
            val cleanTitle = title.trim()
            require(cleanTitle.length in 2..140) { "Exam title must be at least 2 characters." }
            require(answerKey.isNotEmpty() && answerKey.size <= 100) { "Exam must have 1 to 100 questions." }

            val totalMarks = answerKey.sumOf { it.markValue }
            val keyMap = encodeAnswerKeyMap(answerKey)
            val col = examsCol(uid)

            if (existingDocId.isNullOrBlank()) {
                val ref = col.document()
                path = ref.path
                val payload = mapOf(
                    "userId" to uid,
                    "title" to cleanTitle,
                    "subject" to subject.trim().take(80),
                    "grade" to grade.trim().take(20),
                    "section" to section.trim().take(12),
                    "questionCount" to answerKey.size.toLong(),
                    "status" to status.name,
                    "examDate" to examDate.trim().take(24),
                    "totalMarks" to totalMarks,
                    "answerKey" to keyMap,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ref.set(payload).await()
                logActivity(actorRole, "Created Exam", "$cleanTitle (${answerKey.size} Qs, ${MarkingEngine.formatMark(totalMarks)} marks)")
                Result.success(ref.id)
            } else {
                val ref = col.document(existingDocId)
                path = ref.path
                ref.update(
                    mapOf(
                        "title" to cleanTitle,
                        "subject" to subject.trim().take(80),
                        "grade" to grade.trim().take(20),
                        "section" to section.trim().take(12),
                        "questionCount" to answerKey.size.toLong(),
                        "status" to status.name,
                        "examDate" to examDate.trim().take(24),
                        "totalMarks" to totalMarks,
                        "answerKey" to keyMap,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                logActivity(actorRole, "Updated Exam", "Updated $cleanTitle (${answerKey.size} Qs, ${status.label}).")
                Result.success(existingDocId)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteExam(docId: String, title: String, actorRole: String): Result<Unit> {
        var path = "users/unknown/exams/$docId"
        return try {
            val uid = requireUserId()
            val ref = examsCol(uid).document(docId)
            path = ref.path
            ref.delete().await()
            logActivity(actorRole, "Deleted Exam", "Removed exam '$title'.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveExamResult(
        exam: ExamDoc,
        student: StudentDoc,
        detectedAnswers: Map<Int, DetectedMark>,
        flaggedQuestions: Set<Int>,
        verified: Boolean,
        confidenceNote: String?,
        actorRole: String,
    ): Result<ExamResultDoc> {
        var path = "users/unknown/results"
        return try {
            val uid = requireUserId()
            val answerKey = exam.decodedAnswerKey()
            val summary = MarkingEngine.evaluate(answerKey, detectedAnswers)
            val resultId = "${exam.id}_${student.id}".take(120)
            val ref = resultsCol(uid).document(resultId)
            path = ref.path

            val answersMap = detectedAnswers
                .filterKeys { it in 1..100 }
                .entries
                .associate { (q, m) -> q.toString() to m.code }

            val flaggedList = flaggedQuestions.filter { it in 1..100 }.sorted().map { it.toLong() }
            val existing = ref.get().await()
            val cleanNote = confidenceNote?.trim()?.take(400)?.takeIf { it.isNotEmpty() }

            if (existing.exists()) {
                val updateMap = mutableMapOf<String, Any>(
                    "studentId" to student.studentId,
                    "studentName" to student.fullName,
                    "omrRollNumber" to student.omrRollNumber,
                    "grade" to student.grade,
                    "section" to student.section,
                    "answers" to answersMap,
                    "flaggedQuestions" to flaggedList,
                    "correctCount" to summary.correctCount.toLong(),
                    "incorrectCount" to summary.incorrectCount.toLong(),
                    "blankCount" to summary.blankCount.toLong(),
                    "multiCount" to summary.multiCount.toLong(),
                    "obtainedMarks" to summary.obtainedMarks,
                    "totalMarks" to summary.totalMarks,
                    "percentage" to summary.percentage,
                    "gradeBand" to summary.gradeBand,
                    "verified" to verified,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (cleanNote != null) updateMap["confidenceNote"] = cleanNote
                ref.update(updateMap).await()
            } else {
                val createMap = mutableMapOf<String, Any>(
                    "userId" to uid,
                    "examId" to exam.id,
                    "studentDocId" to student.id,
                    "studentId" to student.studentId,
                    "studentName" to student.fullName,
                    "omrRollNumber" to student.omrRollNumber,
                    "grade" to student.grade,
                    "section" to student.section,
                    "answers" to answersMap,
                    "flaggedQuestions" to flaggedList,
                    "correctCount" to summary.correctCount.toLong(),
                    "incorrectCount" to summary.incorrectCount.toLong(),
                    "blankCount" to summary.blankCount.toLong(),
                    "multiCount" to summary.multiCount.toLong(),
                    "obtainedMarks" to summary.obtainedMarks,
                    "totalMarks" to summary.totalMarks,
                    "percentage" to summary.percentage,
                    "gradeBand" to summary.gradeBand,
                    "verified" to verified,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (cleanNote != null) createMap["confidenceNote"] = cleanNote
                ref.set(createMap).await()
            }

            logActivity(
                actorRole,
                "Scored Answer Sheet",
                "${student.fullName} • ${exam.title}: ${MarkingEngine.formatMark(summary.obtainedMarks)}/${MarkingEngine.formatMark(summary.totalMarks)} (${summary.percentage}%)",
            )

            Result.success(
                ExamResultDoc(
                    id = resultId,
                    userId = uid,
                    examId = exam.id,
                    studentDocId = student.id,
                    studentId = student.studentId,
                    studentName = student.fullName,
                    omrRollNumber = student.omrRollNumber,
                    grade = student.grade,
                    section = student.section,
                    answers = answersMap,
                    flaggedQuestions = flaggedList,
                    correctCount = summary.correctCount.toLong(),
                    incorrectCount = summary.incorrectCount.toLong(),
                    blankCount = summary.blankCount.toLong(),
                    multiCount = summary.multiCount.toLong(),
                    obtainedMarks = summary.obtainedMarks,
                    totalMarks = summary.totalMarks,
                    percentage = summary.percentage,
                    gradeBand = summary.gradeBand,
                    verified = verified,
                    confidenceNote = cleanNote,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteResult(resultId: String, label: String, actorRole: String): Result<Unit> {
        var path = "users/unknown/results/$resultId"
        return try {
            val uid = requireUserId()
            val ref = resultsCol(uid).document(resultId)
            path = ref.path
            ref.delete().await()
            logActivity(actorRole, "Deleted Result", "Removed result for $label.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun logActivity(actorRole: String, action: String, details: String) {
        val uid = auth.currentUser?.uid ?: return
        try {
            logsCol(uid).document().set(
                mapOf(
                    "userId" to uid,
                    "actorRole" to actorRole.take(50),
                    "action" to action.take(100),
                    "details" to details.take(400),
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$uid/activityLogs")
        }
    }

    /**
     * Explicit user-triggered starter dataset loader for evaluating all Arabsa modules immediately.
     */
    suspend fun seedStarterSchoolData(actorRole: String): Result<Unit> {
        var path = "users/unknown"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

            val sampleStudents = listOf(
                Triple("ARB-2026-101", "80101", listOf("Abebe Bikila Tadesse", "Grade 8", "A", "Male")),
                Triple("ARB-2026-102", "80102", listOf("Selamawit Girma Alemu", "Grade 8", "A", "Female")),
                Triple("ARB-2026-103", "80103", listOf("Bonsa Chala Negassa", "Grade 8", "A", "Male")),
                Triple("ARB-2026-104", "80104", listOf("Chaltu Bekele Gemechu", "Grade 8", "B", "Female")),
                Triple("ARB-2026-105", "80105", listOf("Dawit Solomon Kebede", "Grade 8", "B", "Male")),
                Triple("ARB-2026-106", "80106", listOf("Hanna Tesfaye Wolde", "Grade 7", "A", "Female")),
                Triple("ARB-2026-107", "80107", listOf("Yonas Mulugeta Desta", "Grade 7", "A", "Male")),
                Triple("ARB-2026-108", "80108", listOf("Tigist Assefa Hailu", "Grade 7", "B", "Female")),
            )

            val batch = db.batch()
            val studentRefs = sampleStudents.mapIndexed { idx, (sid, roll, meta) ->
                val ref = studentsCol(uid).document("seed_std_${idx + 1}")
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "studentId" to sid,
                        "omrRollNumber" to roll,
                        "fullName" to meta[0],
                        "grade" to meta[1],
                        "section" to meta[2],
                        "gender" to meta[3],
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                ref to Triple(sid, roll, meta)
            }

            // 10-question weighted demo exam (matches proposal mark example)
            val mathKey = listOf(
                QuestionConfig(1, BubbleOption.A, 1.0),
                QuestionConfig(2, BubbleOption.C, 2.0),
                QuestionConfig(3, BubbleOption.B, 1.5),
                QuestionConfig(4, BubbleOption.D, 1.0),
                QuestionConfig(5, BubbleOption.A, 2.0),
                QuestionConfig(6, BubbleOption.B, 1.5),
                QuestionConfig(7, BubbleOption.C, 1.0),
                QuestionConfig(8, BubbleOption.D, 2.0),
                QuestionConfig(9, BubbleOption.A, 1.5),
                QuestionConfig(10, BubbleOption.C, 1.5),
            )
            val mathExamRef = examsCol(uid).document("seed_exam_math")
            batch.set(
                mathExamRef,
                mapOf(
                    "userId" to uid,
                    "title" to "Grade 8 Mathematics Mid-Term",
                    "subject" to "Mathematics",
                    "grade" to "Grade 8",
                    "section" to "All",
                    "questionCount" to mathKey.size.toLong(),
                    "status" to ExamStatus.GRADING.name,
                    "examDate" to today,
                    "totalMarks" to mathKey.sumOf { it.markValue },
                    "answerKey" to encodeAnswerKeyMap(mathKey),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )

            // Full 100-question national prep mock exam
            val full100Key = (1..100).map { q ->
                QuestionConfig(
                    number = q,
                    correctOption = BubbleOption.entries[(q * 3) % 4],
                    markValue = if (q % 5 == 0) 2.0 else 1.0,
                )
            }
            val sciExamRef = examsCol(uid).document("seed_exam_sci_100")
            batch.set(
                sciExamRef,
                mapOf(
                    "userId" to uid,
                    "title" to "General Science 100-Q Mock Exam",
                    "subject" to "General Science",
                    "grade" to "Grade 8",
                    "section" to "All",
                    "questionCount" to 100L,
                    "status" to ExamStatus.ACTIVE.name,
                    "examDate" to today,
                    "totalMarks" to full100Key.sumOf { it.markValue },
                    "answerKey" to encodeAnswerKeyMap(full100Key),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()

            // Save 4 realistic scored results referencing committed parents
            val samplePatterns = listOf(
                mapOf(1 to DetectedMark.A, 2 to DetectedMark.C, 3 to DetectedMark.B, 4 to DetectedMark.D, 5 to DetectedMark.A, 6 to DetectedMark.B, 7 to DetectedMark.C, 8 to DetectedMark.D, 9 to DetectedMark.A, 10 to DetectedMark.C),
                mapOf(1 to DetectedMark.A, 2 to DetectedMark.C, 3 to DetectedMark.B, 4 to DetectedMark.A, 5 to DetectedMark.A, 6 to DetectedMark.B, 7 to DetectedMark.BLANK, 8 to DetectedMark.D, 9 to DetectedMark.A, 10 to DetectedMark.C),
                mapOf(1 to DetectedMark.A, 2 to DetectedMark.B, 3 to DetectedMark.B, 4 to DetectedMark.D, 5 to DetectedMark.MULTI, 6 to DetectedMark.B, 7 to DetectedMark.C, 8 to DetectedMark.A, 9 to DetectedMark.A, 10 to DetectedMark.B),
                mapOf(1 to DetectedMark.B, 2 to DetectedMark.C, 3 to DetectedMark.BLANK, 4 to DetectedMark.D, 5 to DetectedMark.A, 6 to DetectedMark.C, 7 to DetectedMark.C, 8 to DetectedMark.D, 9 to DetectedMark.B, 10 to DetectedMark.C),
            )

            val resBatch = db.batch()
            samplePatterns.forEachIndexed { idx, answers ->
                val (sRef, sTuple) = studentRefs[idx]
                val (sid, roll, meta) = sTuple
                val summary = MarkingEngine.evaluate(mathKey, answers)
                val flagged = answers.filterValues { it.isFlagged }.keys.map { it.toLong() }
                val resRef = resultsCol(uid).document("seed_exam_math_${sRef.id}")
                resBatch.set(
                    resRef,
                    mapOf(
                        "userId" to uid,
                        "examId" to mathExamRef.id,
                        "studentDocId" to sRef.id,
                        "studentId" to sid,
                        "studentName" to meta[0],
                        "omrRollNumber" to roll,
                        "grade" to meta[1],
                        "section" to meta[2],
                        "answers" to answers.entries.associate { (k, v) -> k.toString() to v.code },
                        "flaggedQuestions" to flagged,
                        "correctCount" to summary.correctCount.toLong(),
                        "incorrectCount" to summary.incorrectCount.toLong(),
                        "blankCount" to summary.blankCount.toLong(),
                        "multiCount" to summary.multiCount.toLong(),
                        "obtainedMarks" to summary.obtainedMarks,
                        "totalMarks" to summary.totalMarks,
                        "percentage" to summary.percentage,
                        "gradeBand" to summary.gradeBand,
                        "verified" to flagged.isEmpty(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            resBatch.commit().await()
            logActivity(actorRole, "Loaded Sample Data", "Added 8 students, 2 exams (including 100-Q), and 4 sample results.")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }
}
