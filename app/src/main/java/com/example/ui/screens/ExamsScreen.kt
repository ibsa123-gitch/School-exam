package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.ExamDoc
import com.example.data.firebase.ExamResultDoc
import com.example.domain.BubbleOption
import com.example.domain.ExamStatus
import com.example.domain.MarkingEngine
import com.example.domain.QuestionConfig
import com.example.domain.ReportExporter
import com.example.domain.SchoolConstants
import com.example.ui.DataState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LoadingPanel
import com.example.ui.components.SelectorDropdown
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusInfoContainer
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ExamsScreen(
    schoolName: String,
    examsState: DataState<List<ExamDoc>>,
    resultsState: DataState<List<ExamResultDoc>>,
    canManageExams: Boolean,
    isBusy: Boolean,
    openCreateSignal: Int,
    onConsumeOpenCreate: () -> Unit,
    onSaveExam: (
        existingDocId: String?,
        title: String,
        subject: String,
        grade: String,
        section: String,
        status: ExamStatus,
        examDate: String,
        answerKey: List<QuestionConfig>,
        onDone: () -> Unit,
    ) -> Unit,
    onUpdateExamStatus: (ExamDoc, ExamStatus) -> Unit,
    onDeleteExam: (ExamDoc) -> Unit,
    onScanExam: (ExamDoc) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var editingExam by remember { mutableStateOf<ExamDoc?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<ExamStatus?>(null) }

    if (openCreateSignal > 0) {
        editingExam = null
        showEditor = true
        onConsumeOpenCreate()
    }

    if (showEditor) {
        BackHandler { showEditor = false }
        ExamAnswerKeyEditor(
            initial = editingExam,
            isBusy = isBusy,
            onBack = { showEditor = false },
            onSave = { title, subject, grade, section, status, examDate, key ->
                onSaveExam(
                    editingExam?.id,
                    title,
                    subject,
                    grade,
                    section,
                    status,
                    examDate,
                    key,
                ) {
                    showEditor = false
                }
            },
        )
        return
    }

    val allExams = (examsState as? DataState.Success)?.data.orEmpty()
    val results = (resultsState as? DataState.Success)?.data.orEmpty()

    val filteredExams = remember(allExams, searchQuery, statusFilter) {
        val q = searchQuery.trim().lowercase()
        allExams.filter { exam ->
            val matchStatus = statusFilter == null || exam.statusEnum() == statusFilter
            val matchQuery = q.isEmpty() ||
                exam.title.lowercase().contains(q) ||
                exam.subject.lowercase().contains(q) ||
                exam.grade.lowercase().contains(q)
            matchStatus && matchQuery
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Examinations", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "1–100 questions, custom marks & OMR sheets",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (canManageExams) {
                    Button(
                        onClick = {
                            editingExam = null
                            showEditor = true
                        },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("create_exam_button"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("New Exam")
                    }
                }
            }

            if (allExams.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search exam title, subject, or grade...") },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = statusFilter == null,
                            onClick = { statusFilter = null },
                            label = { Text("All (${allExams.size})") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    items(ExamStatus.entries) { st ->
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = if (statusFilter == st) null else st },
                            label = { Text(st.label) },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }

        when (examsState) {
            is DataState.Loading -> LoadingPanel("Loading examinations...")
            is DataState.Error -> Box(Modifier.padding(16.dp)) { ErrorBanner(examsState.message) }
            is DataState.Success -> {
                if (filteredExams.isEmpty()) {
                    Box(Modifier.padding(16.dp)) {
                        EmptyStatePanel(
                            title = if (allExams.isEmpty()) "No examinations created yet" else "No matching examinations",
                            description = if (allExams.isEmpty()) {
                                "Create an examination with up to 100 questions, assign A/B/C/D answer keys, and configure decimal marks per question."
                            } else {
                                "Try clearing your search or status filter."
                            },
                            illustrationRes = R.drawable.img_empty_exams,
                            actionLabel = if (canManageExams && allExams.isEmpty()) "Create First Exam" else null,
                            onAction = if (canManageExams && allExams.isEmpty()) {
                                {
                                    editingExam = null
                                    showEditor = true
                                }
                            } else null,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(filteredExams, key = { it.id }) { exam ->
                            val scoredCount = results.count { it.examId == exam.id }
                            ExamCard(
                                exam = exam,
                                scoredCount = scoredCount,
                                canManage = canManageExams,
                                onEditKey = {
                                    editingExam = exam
                                    showEditor = true
                                },
                                onChangeStatus = { newStatus -> onUpdateExamStatus(exam, newStatus) },
                                onPrintSheet = {
                                    ReportExporter.sharePrintableOmrSheetPdf(context, schoolName, exam)
                                        .onFailure { onShowMessage("Could not generate printable OMR sheet PDF.") }
                                },
                                onScan = { onScanExam(exam) },
                                onDelete = { onDeleteExam(exam) },
                            )
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamCard(
    exam: ExamDoc,
    scoredCount: Int,
    canManage: Boolean,
    onEditKey: () -> Unit,
    onChangeStatus: (ExamStatus) -> Unit,
    onPrintSheet: () -> Unit,
    onScan: () -> Unit,
    onDelete: () -> Unit,
) {
    val status = exam.statusEnum()
    val (pillBg, pillFg) = when (status) {
        ExamStatus.DRAFT -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        ExamStatus.ACTIVE -> StatusInfoContainer to StatusInfo
        ExamStatus.GRADING -> StatusWarningContainer to StatusWarning
        ExamStatus.COMPLETED -> StatusSuccessContainer to StatusSuccess
    }
    var statusMenuExpanded by remember { mutableStateOf(false) }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = exam.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${exam.subject} • ${exam.grade} (${exam.section}) • ${exam.examDate}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(enabled = canManage) { statusMenuExpanded = true },
                    ) {
                        StatusPill(text = status.label, containerColor = pillBg, contentColor = pillFg)
                    }
                    DropdownMenu(
                        expanded = statusMenuExpanded,
                        onDismissRequest = { statusMenuExpanded = false },
                    ) {
                        ExamStatus.entries.forEach { st ->
                            DropdownMenuItem(
                                text = { Text("Mark ${st.label}") },
                                onClick = {
                                    statusMenuExpanded = false
                                    if (st != status) onChangeStatus(st)
                                },
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Questions", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${exam.questionCount}", style = MaterialTheme.typography.titleMedium)
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Total Marks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(MarkingEngine.formatMark(exam.totalMarks), style = MaterialTheme.typography.titleMedium)
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text("Scored", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$scoredCount", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (canManage) {
                    OutlinedButton(
                        onClick = onEditKey,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Answer Key", maxLines = 1)
                    }
                }
                Button(
                    onClick = onScan,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text("Scan Sheets", maxLines = 1)
                }
                IconButton(onClick = onPrintSheet) {
                    Icon(
                        imageVector = Icons.Outlined.Print,
                        contentDescription = "Export printable OMR sheet for ${exam.title}",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                if (canManage) {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${exam.title}",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamAnswerKeyEditor(
    initial: ExamDoc?,
    isBusy: Boolean,
    onBack: () -> Unit,
    onSave: (String, String, String, String, ExamStatus, String, List<QuestionConfig>) -> Unit,
) {
    val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var subject by remember { mutableStateOf(initial?.subject ?: SchoolConstants.SUBJECTS.first()) }
    var grade by remember { mutableStateOf(initial?.grade ?: "Grade 8") }
    var section by remember { mutableStateOf(initial?.section ?: "All") }
    var status by remember { mutableStateOf(initial?.statusEnum() ?: ExamStatus.ACTIVE) }
    var examDate by remember { mutableStateOf(initial?.examDate ?: today) }
    var questionCountText by remember { mutableStateOf((initial?.questionCount ?: 20L).toString()) }
    var defaultMarkText by remember { mutableStateOf("1") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val questions = remember {
        mutableStateListOf<QuestionConfig>().apply {
            if (initial != null) {
                addAll(initial.decodedAnswerKey())
            } else {
                addAll((1..20).map { QuestionConfig(it, BubbleOption.A, 1.0) })
            }
        }
    }

    val totalMarks = questions.sumOf { it.markValue }

    fun resizeQuestions(newCount: Int) {
        val clamped = newCount.coerceIn(1, 100)
        val defMark = defaultMarkText.toDoubleOrNull()?.coerceAtLeast(0.25) ?: 1.0
        while (questions.size < clamped) {
            questions.add(QuestionConfig(questions.size + 1, BubbleOption.A, defMark))
        }
        while (questions.size > clamped) {
            questions.removeAt(questions.lastIndex)
        }
        questionCountText = clamped.toString()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to exams")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (initial == null) "New Examination" else "Configure Exam & Key",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "${questions.size} questions • Total ${MarkingEngine.formatMark(totalMarks)} marks",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Button(
                    enabled = !isBusy,
                    onClick = {
                        if (title.trim().length < 2) {
                            errorMsg = "Please enter an examination title."
                        } else {
                            errorMsg = null
                            onSave(title, subject, grade, section, status, examDate, questions.toList())
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).padding(end = 4.dp).testTag("save_exam_button"),
                ) {
                    Icon(Icons.Outlined.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBusy) "..." else "Save")
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (errorMsg != null) {
                item { ErrorBanner(errorMsg!!) }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Exam Title") },
                            placeholder = { Text("e.g. Grade 8 Math Final Exam") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("exam_title_input"),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectorDropdown(
                                label = "Subject",
                                selected = subject,
                                options = SchoolConstants.SUBJECTS,
                                onSelected = { subject = it },
                                modifier = Modifier.weight(1.3f),
                            )
                            SelectorDropdown(
                                label = "Status",
                                selected = status.label,
                                options = ExamStatus.entries.map { it.label },
                                onSelected = { label ->
                                    status = ExamStatus.entries.firstOrNull { it.label == label } ?: ExamStatus.ACTIVE
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectorDropdown(
                                label = "Grade",
                                selected = grade,
                                options = SchoolConstants.GRADES,
                                onSelected = { grade = it },
                                modifier = Modifier.weight(1f),
                            )
                            SelectorDropdown(
                                label = "Section",
                                selected = section,
                                options = listOf("All") + SchoolConstants.SECTIONS,
                                onSelected = { section = it },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = questionCountText,
                                onValueChange = { raw ->
                                    questionCountText = raw.filter { it.isDigit() }.take(3)
                                    val parsed = questionCountText.toIntOrNull()
                                    if (parsed != null && parsed in 1..100) {
                                        resizeQuestions(parsed)
                                    }
                                },
                                label = { Text("Questions (1–100)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = examDate,
                                onValueChange = { examDate = it },
                                label = { Text("Date") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf(10, 20, 50, 100).forEach { preset ->
                                OutlinedButton(
                                    onClick = { resizeQuestions(preset) },
                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) {
                                    Text("$preset Q")
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = defaultMarkText,
                                onValueChange = { defaultMarkText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(5) },
                                label = { Text("Bulk Mark") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    val m = defaultMarkText.toDoubleOrNull()?.coerceIn(0.25, 100.0) ?: 1.0
                                    for (i in questions.indices) {
                                        questions[i] = questions[i].copy(markValue = m)
                                    }
                                },
                                modifier = Modifier.weight(1.3f).heightIn(min = 48.dp),
                            ) {
                                Text("Apply to All Qs")
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "Answer Key & Per-Question Marks (No Negative Marking)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            items(questions.size, key = { idx -> questions[idx].number }) { index ->
                val q = questions[index]
                AnswerKeyRow(
                    config = q,
                    onOptionSelected = { opt ->
                        questions[index] = q.copy(correctOption = opt)
                    },
                    onMarkChanged = { newMark ->
                        questions[index] = q.copy(markValue = newMark)
                    },
                )
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun AnswerKeyRow(
    config: QuestionConfig,
    onOptionSelected: (BubbleOption) -> Unit,
    onMarkChanged: (Double) -> Unit,
) {
    var markInput by remember(config.number, config.markValue) {
        mutableStateOf(MarkingEngine.formatMark(config.markValue))
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Q${config.number}",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(34.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f),
            ) {
                BubbleOption.entries.forEach { opt ->
                    val selected = config.correctOption == opt
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .clickable { onOptionSelected(opt) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = opt.code,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            OutlinedTextField(
                value = markInput,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() || it == '.' }.take(5)
                    markInput = filtered
                    val parsed = filtered.toDoubleOrNull()
                    if (parsed != null && parsed in 0.25..100.0) {
                        onMarkChanged(parsed)
                    }
                },
                label = { Text("Pt") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(68.dp),
            )
        }
    }
}
