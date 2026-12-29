package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.OmrAiService
import com.example.data.ai.OmrScanOutput
import com.example.data.firebase.ActivityLogDoc
import com.example.data.firebase.ExamDoc
import com.example.data.firebase.ExamResultDoc
import com.example.data.firebase.SchoolRepository
import com.example.data.firebase.StudentDoc
import com.example.data.firebase.UserProfileDoc
import com.example.data.firebase.friendlyFirestoreMessage
import com.example.domain.CsvImportPreview
import com.example.domain.CsvStudentImporter
import com.example.domain.DetectedMark
import com.example.domain.ExamStatus
import com.example.domain.QuestionConfig
import com.example.domain.UserRole
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MainViewModel"

sealed interface DataState<out T> {
    data object Loading : DataState<Nothing>
    data class Success<T>(val data: T) : DataState<T>
    data class Error(val message: String) : DataState<Nothing>
}

sealed interface OmrScanUiState {
    data object Idle : OmrScanUiState
    data object Scanning : OmrScanUiState
    data class ReadyForReview(
        val output: OmrScanOutput,
        val answers: Map<Int, DetectedMark>,
        val flaggedQuestions: Set<Int>,
    ) : OmrScanUiState
    data class Error(val message: String) : OmrScanUiState
}

class MainViewModel(
    private val userId: String,
    private val repository: SchoolRepository,
    private val omrAiService: OmrAiService = OmrAiService(),
) : ViewModel() {

    private fun unwrapFirestoreError(
        error: Throwable,
        fallback: String,
    ): DataState.Error {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        return DataState.Error(friendlyFirestoreMessage(fsError ?: error, fallback))
    }

    val profileState: StateFlow<DataState<UserProfileDoc?>> = repository.observeProfile(userId)
        .map<UserProfileDoc?, DataState<UserProfileDoc?>> { DataState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load profile")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DataState.Loading)

    val studentsState: StateFlow<DataState<List<StudentDoc>>> = repository.observeStudents(userId)
        .map<List<StudentDoc>, DataState<List<StudentDoc>>> { DataState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load students")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DataState.Loading)

    val examsState: StateFlow<DataState<List<ExamDoc>>> = repository.observeExams(userId)
        .map<List<ExamDoc>, DataState<List<ExamDoc>>> { DataState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load examinations")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DataState.Loading)

    val resultsState: StateFlow<DataState<List<ExamResultDoc>>> = repository.observeResults(userId)
        .map<List<ExamResultDoc>, DataState<List<ExamResultDoc>>> { DataState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load examination results")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DataState.Loading)

    val logsState: StateFlow<DataState<List<ActivityLogDoc>>> = repository.observeActivityLogs(userId)
        .map<List<ActivityLogDoc>, DataState<List<ActivityLogDoc>>> { DataState.Success(it) }
        .catch { emit(unwrapFirestoreError(it, "Failed to load activity logs")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), DataState.Loading)

    private val _feedbackMessage = MutableStateFlow<String?>(null)
    val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _omrState = MutableStateFlow<OmrScanUiState>(OmrScanUiState.Idle)
    val omrState: StateFlow<OmrScanUiState> = _omrState.asStateFlow()

    private val _importPreview = MutableStateFlow<CsvImportPreview?>(null)
    val importPreview: StateFlow<CsvImportPreview?> = _importPreview.asStateFlow()

    init {
        viewModelScope.launch {
            val res = repository.ensureUserProfile()
            res.onFailure { err ->
                _feedbackMessage.value = friendlyFirestoreMessage(err, "Unable to initialize profile.")
            }
        }
    }

    fun activeRole(): UserRole {
        val profile = (profileState.value as? DataState.Success)?.data
        return profile?.roleEnum() ?: UserRole.SYSTEM_ADMIN
    }

    fun clearFeedback() {
        _feedbackMessage.value = null
    }

    fun showMessage(msg: String) {
        _feedbackMessage.value = msg
    }

    fun switchRole(role: UserRole) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateActiveRole(role)
                .onSuccess { _feedbackMessage.value = "Switched view to ${role.displayName}." }
                .onFailure { _feedbackMessage.value = friendlyFirestoreMessage(it, "Failed to switch role.") }
            _isBusy.value = false
        }
    }

    fun updateSchoolSetup(
        displayName: String,
        schoolName: String,
        academicYear: String,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateSchoolSetup(
                displayName = displayName,
                schoolName = schoolName,
                academicYear = academicYear,
                actorRole = activeRole().displayName,
            )
                .onSuccess {
                    _feedbackMessage.value = "School setup saved."
                    onDone()
                }
                .onFailure { _feedbackMessage.value = friendlyFirestoreMessage(it, "Failed to update school setup.") }
            _isBusy.value = false
        }
    }

    fun updateExamStatus(exam: ExamDoc, newStatus: ExamStatus) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateExamStatus(exam.id, exam.title, newStatus, activeRole().displayName)
                .onSuccess { _feedbackMessage.value = "${exam.title} marked as ${newStatus.label}." }
                .onFailure { _feedbackMessage.value = friendlyFirestoreMessage(it, "Failed to update exam status.") }
            _isBusy.value = false
        }
    }

    fun saveStudent(
        existingDocId: String?,
        studentId: String,
        omrRollNumber: String,
        fullName: String,
        grade: String,
        section: String,
        gender: String,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            // Check duplicate Student ID / Roll Number against loaded roster
            val existing = (studentsState.value as? DataState.Success)?.data.orEmpty()
            val duplicateId = existing.any {
                it.id != existingDocId && it.studentId.equals(studentId.trim(), ignoreCase = true)
            }
            val duplicateRoll = existing.any {
                it.id != existingDocId && it.omrRollNumber.equals(omrRollNumber.trim(), ignoreCase = true)
            }
            if (duplicateId) {
                _feedbackMessage.value = "Student ID '${studentId.trim()}' is already registered."
                return@launch
            }
            if (duplicateRoll) {
                _feedbackMessage.value = "OMR Roll Number '${omrRollNumber.trim()}' is already assigned."
                return@launch
            }

            _isBusy.value = true
            repository.upsertStudent(
                existingDocId = existingDocId,
                studentId = studentId,
                omrRollNumber = omrRollNumber,
                fullName = fullName,
                grade = grade,
                section = section,
                gender = gender,
                actorRole = activeRole().displayName,
            ).onSuccess {
                _feedbackMessage.value = if (existingDocId == null) {
                    "Registered $fullName successfully."
                } else {
                    "Updated $fullName successfully."
                }
                onDone()
            }.onFailure {
                _feedbackMessage.value = friendlyFirestoreMessage(it, "Could not save student record.")
            }
            _isBusy.value = false
        }
    }

    fun deleteStudent(student: StudentDoc) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteStudent(student.id, student.fullName, activeRole().displayName)
                .onSuccess { _feedbackMessage.value = "Removed ${student.fullName}." }
                .onFailure { _feedbackMessage.value = friendlyFirestoreMessage(it, "Could not delete student.") }
            _isBusy.value = false
        }
    }

    fun previewCsvImport(csvText: String) {
        val currentStudents = (studentsState.value as? DataState.Success)?.data.orEmpty()
        val preview = CsvStudentImporter.parseAndValidate(
            csvContent = csvText,
            existingStudentIds = currentStudents.map { it.studentId }.toSet(),
            existingRollNumbers = currentStudents.map { it.omrRollNumber }.toSet(),
        )
        _importPreview.value = preview
    }

    fun clearImportPreview() {
        _importPreview.value = null
    }

    fun commitCsvImport(onDone: () -> Unit = {}) {
        val preview = _importPreview.value ?: return
        if (preview.validRows.isEmpty()) {
            _feedbackMessage.value = "No valid rows to import."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            repository.bulkImportStudents(preview.validRows, activeRole().displayName)
                .onSuccess { count ->
                    _feedbackMessage.value = "Imported $count students into the cloud roster."
                    _importPreview.value = null
                    onDone()
                }
                .onFailure {
                    _feedbackMessage.value = friendlyFirestoreMessage(it, "Bulk import failed.")
                }
            _isBusy.value = false
        }
    }

    fun saveExam(
        existingDocId: String?,
        title: String,
        subject: String,
        grade: String,
        section: String,
        status: ExamStatus,
        examDate: String,
        answerKey: List<QuestionConfig>,
        onDone: () -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.createOrUpdateExam(
                existingDocId = existingDocId,
                title = title,
                subject = subject,
                grade = grade,
                section = section,
                status = status,
                examDate = examDate,
                answerKey = answerKey,
                actorRole = activeRole().displayName,
            ).onSuccess {
                _feedbackMessage.value = "Saved exam '$title' (${answerKey.size} questions)."
                onDone()
            }.onFailure {
                _feedbackMessage.value = friendlyFirestoreMessage(it, "Could not save examination.")
            }
            _isBusy.value = false
        }
    }

    fun deleteExam(exam: ExamDoc) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteExam(exam.id, exam.title, activeRole().displayName)
                .onSuccess { _feedbackMessage.value = "Deleted exam '${exam.title}'." }
                .onFailure { _feedbackMessage.value = friendlyFirestoreMessage(it, "Could not delete exam.") }
            _isBusy.value = false
        }
    }

    fun runOmrRecognition(
        context: Context,
        imageUri: Uri,
        exam: ExamDoc,
    ) {
        viewModelScope.launch {
            _omrState.value = OmrScanUiState.Scanning
            try {
                val output = omrAiService.scanAnswerSheet(
                    context = context,
                    imageUri = imageUri,
                    questionCount = exam.questionCount.toInt().coerceIn(1, 100),
                    examTitle = exam.title,
                )
                _omrState.value = OmrScanUiState.ReadyForReview(
                    output = output,
                    answers = output.answers,
                    flaggedQuestions = output.flaggedQuestions,
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "OMR scan timed out", e)
                _omrState.value = OmrScanUiState.Error(
                    "OMR recognition timed out. Check lighting and connection, then try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "OMR scan failed", e)
                _omrState.value = OmrScanUiState.Error(
                    e.localizedMessage ?: "Failed to recognize marks on this sheet."
                )
            }
        }
    }

    fun startManualOmrReview(exam: ExamDoc) {
        val count = exam.questionCount.toInt().coerceIn(1, 100)
        val blankMap = (1..count).associateWith { DetectedMark.BLANK }
        val output = OmrScanOutput(
            detectedRollNumber = "",
            detectedStudentId = "",
            answers = blankMap,
            flaggedQuestions = emptySet(),
            confidenceNote = "Manual entry sheet initialized for ${exam.title}. Tap each question bubble below.",
        )
        _omrState.value = OmrScanUiState.ReadyForReview(
            output = output,
            answers = blankMap,
            flaggedQuestions = emptySet(),
        )
    }

    fun updateOmrAnswer(questionNumber: Int, mark: DetectedMark) {
        val current = _omrState.value as? OmrScanUiState.ReadyForReview ?: return
        val updatedAnswers = current.answers.toMutableMap().apply { put(questionNumber, mark) }
        val updatedFlags = current.flaggedQuestions.toMutableSet().apply {
            if (mark.isFlagged) add(questionNumber) else remove(questionNumber)
        }
        _omrState.value = current.copy(
            answers = updatedAnswers,
            flaggedQuestions = updatedFlags,
        )
    }

    fun resetOmrState() {
        _omrState.value = OmrScanUiState.Idle
    }

    fun scoreAndSaveOmrResult(
        exam: ExamDoc,
        student: StudentDoc,
        answers: Map<Int, DetectedMark>,
        flagged: Set<Int>,
        confidenceNote: String?,
        onSaved: (ExamResultDoc) -> Unit = {},
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveExamResult(
                exam = exam,
                student = student,
                detectedAnswers = answers,
                flaggedQuestions = flagged,
                verified = true,
                confidenceNote = confidenceNote,
                actorRole = activeRole().displayName,
            ).onSuccess { saved ->
                _feedbackMessage.value =
                    "Scored ${student.fullName}: ${saved.percentage}% (${saved.gradeBand})."
                onSaved(saved)
            }.onFailure {
                _feedbackMessage.value = friendlyFirestoreMessage(it, "Could not save exam result.")
            }
            _isBusy.value = false
        }
    }

    fun deleteResult(result: ExamResultDoc) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.deleteResult(result.id, result.studentName, activeRole().displayName)
                .onSuccess { _feedbackMessage.value = "Removed result for ${result.studentName}." }
                .onFailure { _feedbackMessage.value = friendlyFirestoreMessage(it, "Could not delete result.") }
            _isBusy.value = false
        }
    }

    fun loadStarterSchoolData() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.seedStarterSchoolData(activeRole().displayName)
                .onSuccess {
                    _feedbackMessage.value = "Loaded 8 students, 2 exams (100-Q & weighted), and 4 results."
                }
                .onFailure {
                    _feedbackMessage.value = friendlyFirestoreMessage(it, "Failed to load sample data.")
                }
            _isBusy.value = false
        }
    }
}
