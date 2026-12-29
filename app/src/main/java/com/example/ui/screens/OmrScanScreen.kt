package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.example.R
import com.example.data.firebase.ExamDoc
import com.example.data.firebase.StudentDoc
import com.example.domain.DetectedMark
import com.example.domain.MarkingEngine
import com.example.ui.DataState
import com.example.ui.OmrScanUiState
import com.example.ui.components.DrawableBannerImage
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBanner
import com.example.ui.components.SelectorDropdown
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer
import java.io.File

@Composable
fun OmrScanScreen(
    examsState: DataState<List<ExamDoc>>,
    studentsState: DataState<List<StudentDoc>>,
    omrState: OmrScanUiState,
    preselectedExamId: String?,
    canScanOmr: Boolean,
    isBusy: Boolean,
    onRunRecognition: (Uri, ExamDoc) -> Unit,
    onStartManual: (ExamDoc) -> Unit,
    onUpdateAnswer: (Int, DetectedMark) -> Unit,
    onResetOmr: () -> Unit,
    onScoreAndSave: (ExamDoc, StudentDoc, Map<Int, DetectedMark>, Set<Int>, String?) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val exams = (examsState as? DataState.Success)?.data.orEmpty()
    val students = (studentsState as? DataState.Success)?.data.orEmpty()

    var selectedExamId by remember(exams, preselectedExamId) {
        mutableStateOf(preselectedExamId?.takeIf { id -> exams.any { it.id == id } } ?: exams.firstOrNull()?.id)
    }
    var selectedStudentId by remember(students) {
        mutableStateOf(students.firstOrNull()?.id)
    }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showOnlyFlagged by remember { mutableStateOf(false) }

    val selectedExam = exams.firstOrNull { it.id == selectedExamId }
    val selectedStudent = students.firstOrNull { it.id == selectedStudentId }

    // Auto-match student when AI extracts Student ID or OMR Roll Number
    LaunchedEffect(omrState, students) {
        if (omrState is OmrScanUiState.ReadyForReview) {
            val roll = omrState.output.detectedRollNumber
            val sid = omrState.output.detectedStudentId
            val match = students.firstOrNull {
                (roll.isNotBlank() && it.omrRollNumber.equals(roll, ignoreCase = true)) ||
                    (sid.isNotBlank() && it.studentId.equals(sid, ignoreCase = true))
            }
            if (match != null) {
                selectedStudentId = match.id
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            selectedImageUri = uri
            onResetOmr()
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        if (success && pendingCameraUri != null) {
            selectedImageUri = pendingCameraUri
            onResetOmr()
        }
    }

    fun launchCamera() {
        runCatching {
            val dir = File(context.cacheDir, "omr_captures").apply { mkdirs() }
            val photoFile = File(dir, "sheet_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }.onFailure {
            onShowMessage("Unable to open camera on this device. Use Upload Photo instead.")
        }
    }

    val cameraPermissionDeniedMsg = stringResource(R.string.camera_permission_denied)
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) launchCamera() else onShowMessage(cameraPermissionDeniedMsg)
    }

    if (exams.isEmpty() || students.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(16.dp)) {
            EmptyStatePanel(
                title = "Setup needed before OMR scanning",
                description = "Add at least one student and one examination with an answer key before capturing and scoring answer sheets.",
                illustrationRes = R.drawable.img_omr_banner,
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Header banner
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    DrawableBannerImage(
                        resId = R.drawable.img_omr_banner,
                        contentDescription = "Optical Mark Recognition scanner",
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 7.5f),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color(0x99063728)),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(16.dp),
                    ) {
                        Text(
                            text = "OPTICAL MARK RECOGNITION",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFFE5B4),
                        )
                        Text(
                            text = "Scan, Verify & Auto-Mark",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                        )
                        Text(
                            text = "Capture A/B/C/D answer sheets and flag blank or double marks.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }
            }
        }

        // Exam & Student Selectors
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SelectorDropdown(
                        label = "Examination",
                        selected = selectedExam?.let { "${it.title} (${it.questionCount} Qs)" } ?: "Select Exam",
                        options = exams.map { "${it.title} (${it.questionCount} Qs)" },
                        onSelected = { label ->
                            selectedExamId = exams.firstOrNull { "${it.title} (${it.questionCount} Qs)" == label }?.id
                            onResetOmr()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SelectorDropdown(
                        label = "Student (ID • OMR Roll)",
                        selected = selectedStudent?.let { "${it.fullName} (${it.omrRollNumber})" } ?: "Select Student",
                        options = students.map { "${it.fullName} (${it.omrRollNumber})" },
                        onSelected = { label ->
                            selectedStudentId = students.firstOrNull { "${it.fullName} (${it.omrRollNumber})" == label }?.id
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // Capture / Upload Controls
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    enabled = canScanOmr,
                    onClick = {
                        val hasPerm = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.CAMERA,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPerm) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("omr_camera_button"),
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Camera")
                }
                OutlinedButton(
                    enabled = canScanOmr,
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("omr_upload_button"),
                ) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Upload Photo")
                }
            }
        }

        // Captured Sheet Preview + Framing Overlay
        if (selectedImageUri != null) {
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .background(Color.Black),
                    ) {
                        AsyncImage(
                            model = selectedImageUri,
                            contentDescription = "Captured answer sheet preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // Emerald OMR alignment brackets
                        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                            val len = 28.dp.toPx()
                            val stroke = 3.dp.toPx()
                            val bracketColor = Color(0xFF6ED8B3)
                            // TL
                            drawLine(bracketColor, Offset(0f, 0f), Offset(len, 0f), stroke, StrokeCap.Round)
                            drawLine(bracketColor, Offset(0f, 0f), Offset(0f, len), stroke, StrokeCap.Round)
                            // TR
                            drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke, StrokeCap.Round)
                            drawLine(bracketColor, Offset(size.width, 0f), Offset(size.width, len), stroke, StrokeCap.Round)
                            // BL
                            drawLine(bracketColor, Offset(0f, size.height), Offset(len, size.height), stroke, StrokeCap.Round)
                            drawLine(bracketColor, Offset(0f, size.height), Offset(0f, size.height - len), stroke, StrokeCap.Round)
                            // BR
                            drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke, StrokeCap.Round)
                            drawLine(bracketColor, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke, StrokeCap.Round)
                        }
                    }
                }
            }
        }

        // Action Buttons: Run AI Recognition or Manual Entry
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    enabled = canScanOmr && selectedImageUri != null && selectedExam != null && omrState !is OmrScanUiState.Scanning,
                    onClick = {
                        if (selectedImageUri != null && selectedExam != null) {
                            onRunRecognition(selectedImageUri!!, selectedExam)
                        }
                    },
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 50.dp)
                        .testTag("run_omr_scan_button"),
                ) {
                    if (omrState is OmrScanUiState.Scanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Scanning...")
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Recognize Marks")
                    }
                }
                OutlinedButton(
                    enabled = canScanOmr && selectedExam != null,
                    onClick = { if (selectedExam != null) onStartManual(selectedExam) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 50.dp)
                        .testTag("manual_omr_button"),
                ) {
                    Icon(Icons.Outlined.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manual Entry", maxLines = 1)
                }
            }
        }

        // Error state
        if (omrState is OmrScanUiState.Error) {
            item {
                ErrorBanner(message = omrState.message)
            }
        }

        // Scanning progress card
        if (omrState is OmrScanUiState.Scanning) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Column {
                            Text("Analyzing bubble marks...", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Detecting A/B/C/D options, blank rows, multiple marks, and Student Roll Number.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        // Review & Verification Section
        if (omrState is OmrScanUiState.ReadyForReview && selectedExam != null) {
            val answerKey = selectedExam.decodedAnswerKey()
            val liveSummary = MarkingEngine.evaluate(answerKey, omrState.answers)
            val flagged = omrState.flaggedQuestions

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    imageVector = if (flagged.isEmpty()) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = if (flagged.isEmpty()) StatusSuccess else StatusWarning,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text("Live Score Preview", style = MaterialTheme.typography.titleSmall)
                            }
                            StatusPill(
                                text = "${MarkingEngine.formatMark(liveSummary.obtainedMarks)} / ${MarkingEngine.formatMark(liveSummary.totalMarks)} (${liveSummary.percentage}%)",
                                containerColor = StatusSuccessContainer,
                                contentColor = StatusSuccess,
                            )
                        }
                        Text(
                            text = omrState.output.confidenceNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill("Correct: ${liveSummary.correctCount}", StatusSuccessContainer, StatusSuccess)
                            StatusPill("Wrong: ${liveSummary.incorrectCount}", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                            StatusPill("Blank: ${liveSummary.blankCount}", StatusWarningContainer, StatusWarning)
                            StatusPill("Multi: ${liveSummary.multiCount}", StatusWarningContainer, StatusWarning)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilterChip(
                                selected = showOnlyFlagged,
                                onClick = { showOnlyFlagged = !showOnlyFlagged },
                                label = { Text("Flagged Only (${flagged.size})") },
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                            OutlinedButton(
                                onClick = onResetOmr,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear")
                            }
                        }
                    }
                }
            }

            val visibleQuestions = if (showOnlyFlagged) {
                answerKey.filter { it.number in flagged }
            } else {
                answerKey
            }

            items(visibleQuestions, key = { it.number }) { qConfig ->
                val detected = omrState.answers[qConfig.number] ?: DetectedMark.BLANK
                val isFlagged = qConfig.number in flagged
                OmrReviewRow(
                    questionNumber = qConfig.number,
                    correctKey = qConfig.correctOption.code,
                    markValue = qConfig.markValue,
                    selected = detected,
                    isFlagged = isFlagged,
                    onSelect = { newMark -> onUpdateAnswer(qConfig.number, newMark) },
                )
            }

            item {
                Button(
                    enabled = !isBusy && selectedStudent != null,
                    onClick = {
                        if (selectedStudent != null) {
                            onScoreAndSave(
                                selectedExam,
                                selectedStudent,
                                omrState.answers,
                                omrState.flaggedQuestions,
                                omrState.output.confidenceNote,
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp)
                        .testTag("save_omr_result_button"),
                ) {
                    Icon(Icons.Outlined.DocumentScanner, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isBusy) "Saving Result..."
                        else "Calculate & Save Result for ${selectedStudent?.fullName ?: "Student"}",
                    )
                }
            }
        }

        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
private fun OmrReviewRow(
    questionNumber: Int,
    correctKey: String,
    markValue: Double,
    selected: DetectedMark,
    isFlagged: Boolean,
    onSelect: (DetectedMark) -> Unit,
) {
    val borderColor = when {
        isFlagged -> StatusWarning
        selected.code == correctKey -> StatusSuccess.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }

    Surface(
        color = if (isFlagged) StatusWarningContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(if (isFlagged) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Q$questionNumber  •  Key: $correctKey (${MarkingEngine.formatMark(markValue)} pt)",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                )
                if (isFlagged) {
                    StatusPill("Review", StatusWarningContainer, StatusWarning)
                } else if (selected.code == correctKey) {
                    StatusPill("+${MarkingEngine.formatMark(markValue)}", StatusSuccessContainer, StatusSuccess)
                } else {
                    StatusPill("0 pt", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    DetectedMark.A to "A",
                    DetectedMark.B to "B",
                    DetectedMark.C to "C",
                    DetectedMark.D to "D",
                    DetectedMark.BLANK to "—",
                    DetectedMark.MULTI to "M",
                ).forEach { (mark, short) ->
                    val active = selected == mark
                    val bg = when {
                        active && mark.isFlagged -> StatusWarning
                        active -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val fg = when {
                        active -> Color.White
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(bg)
                            .clickable { onSelect(mark) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = short,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = fg,
                        )
                    }
                }
            }
        }
    }
}
