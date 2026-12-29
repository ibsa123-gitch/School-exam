package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.firebase.ExamResultDoc
import com.example.data.firebase.StudentDoc
import com.example.domain.CsvImportPreview
import com.example.domain.CsvStudentImporter
import com.example.domain.MarkingEngine
import com.example.domain.SchoolConstants
import com.example.ui.DataState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LoadingPanel
import com.example.ui.components.SelectorDropdown
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer

@Composable
fun StudentsScreen(
    studentsState: DataState<List<StudentDoc>>,
    resultsState: DataState<List<ExamResultDoc>>,
    importPreview: CsvImportPreview?,
    canManageStudents: Boolean,
    isBusy: Boolean,
    openImportSignal: Int,
    onConsumeOpenImport: () -> Unit,
    onSaveStudent: (
        existingDocId: String?,
        studentId: String,
        omrRollNumber: String,
        fullName: String,
        grade: String,
        section: String,
        gender: String,
        onDone: () -> Unit,
    ) -> Unit,
    onDeleteStudent: (StudentDoc) -> Unit,
    onPreviewCsv: (String) -> Unit,
    onCommitCsv: (onDone: () -> Unit) -> Unit,
    onClearCsvPreview: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedGrade by remember { mutableStateOf("All") }
    var selectedSection by remember { mutableStateOf("All") }

    var showStudentDialog by remember { mutableStateOf(false) }
    var editingStudent by remember { mutableStateOf<StudentDoc?>(null) }
    var viewingStudent by remember { mutableStateOf<StudentDoc?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }

    if (openImportSignal > 0) {
        showImportDialog = true
        onConsumeOpenImport()
    }

    val allStudents = (studentsState as? DataState.Success)?.data.orEmpty()
    val allResults = (resultsState as? DataState.Success)?.data.orEmpty()

    val filtered = remember(allStudents, searchQuery, selectedGrade, selectedSection) {
        val q = searchQuery.trim().lowercase()
        allStudents.filter { s ->
            val matchGrade = selectedGrade == "All" || s.grade.equals(selectedGrade, ignoreCase = true)
            val matchSec = selectedSection == "All" || s.section.equals(selectedSection, ignoreCase = true)
            val matchQuery = q.isEmpty() ||
                s.fullName.lowercase().contains(q) ||
                s.studentId.lowercase().contains(q) ||
                s.omrRollNumber.lowercase().contains(q)
            matchGrade && matchSec && matchQuery
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Search + Action Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search name, Student ID, or OMR roll...") },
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
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("student_search_input"),
            )

            // Action Buttons Row
            if (canManageStudents) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            editingStudent = null
                            showStudentDialog = true
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("add_student_button"),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Student", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showImportDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("open_csv_import_button"),
                    ) {
                        Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("CSV Import", maxLines = 1)
                    }
                }
            }

            // Grade filter chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedGrade == "All",
                        onClick = { selectedGrade = "All" },
                        label = { Text("All Grades") },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
                items(SchoolConstants.GRADES) { g ->
                    FilterChip(
                        selected = selectedGrade == g,
                        onClick = { selectedGrade = g },
                        label = { Text(g) },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }

            // Section filter chips + count
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(listOf("All") + SchoolConstants.SECTIONS) { sec ->
                        FilterChip(
                            selected = selectedSection == sec,
                            onClick = { selectedSection = sec },
                            label = { Text(if (sec == "All") "All Sec" else "Sec $sec") },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${filtered.size} shown",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Student list
        when (studentsState) {
            is DataState.Loading -> LoadingPanel("Loading student roster...")
            is DataState.Error -> Box(Modifier.padding(16.dp)) { ErrorBanner(studentsState.message) }
            is DataState.Success -> {
                if (filtered.isEmpty()) {
                    Box(Modifier.padding(16.dp)) {
                        EmptyStatePanel(
                            title = if (allStudents.isEmpty()) "No students registered yet" else "No matching students",
                            description = if (allStudents.isEmpty()) {
                                "Register students manually or upload a CSV file with Student ID, OMR Roll Number, Full Name, Grade, Section, and Gender."
                            } else {
                                "Try clearing your search or selecting another grade/section filter."
                            },
                            icon = Icons.Outlined.Groups,
                            actionLabel = if (canManageStudents && allStudents.isEmpty()) "Import CSV Roster" else null,
                            onAction = if (canManageStudents && allStudents.isEmpty()) {
                                { showImportDialog = true }
                            } else null,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.id }) { student ->
                            val studentResults = allResults.filter { it.studentDocId == student.id }
                            StudentCard(
                                student = student,
                                examCount = studentResults.size,
                                canManage = canManageStudents,
                                onView = { viewingStudent = student },
                                onEdit = {
                                    editingStudent = student
                                    showStudentDialog = true
                                },
                                onDelete = { onDeleteStudent(student) },
                            )
                        }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
            }
        }
    }

    if (showStudentDialog) {
        StudentEditorDialog(
            initial = editingStudent,
            isBusy = isBusy,
            onDismiss = { showStudentDialog = false },
            onSave = { sid, roll, name, grade, section, gender ->
                onSaveStudent(
                    editingStudent?.id,
                    sid,
                    roll,
                    name,
                    grade,
                    section,
                    gender,
                ) {
                    showStudentDialog = false
                }
            },
        )
    }

    if (showImportDialog) {
        CsvImportDialog(
            preview = importPreview,
            isBusy = isBusy,
            onDismiss = {
                onClearCsvPreview()
                showImportDialog = false
            },
            onPreview = onPreviewCsv,
            onCommit = { onCommitCsv { showImportDialog = false } },
            onShowMessage = onShowMessage,
        )
    }

    viewingStudent?.let { st ->
        val stResults = allResults.filter { it.studentDocId == st.id }
        StudentProfileDialog(
            student = st,
            results = stResults,
            onDismiss = { viewingStudent = null },
        )
    }
}

@Composable
private fun StudentCard(
    student: StudentDoc,
    examCount: Int,
    canManage: Boolean,
    onView: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val initials = student.fullName
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "S" }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onView)
            .testTag("student_card_${student.studentId}"),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(
                        if (student.gender == "Female") MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.primaryContainer
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (student.gender == "Female") MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = student.fullName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "ID: ${student.studentId}  •  OMR: ${student.omrRollNumber}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(
                        text = "${student.grade} • Sec ${student.section}",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${student.gender} • $examCount exam(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (canManage) {
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = "Edit ${student.fullName}",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${student.fullName}",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudentEditorDialog(
    initial: StudentDoc?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String) -> Unit,
) {
    var studentId by remember { mutableStateOf(initial?.studentId ?: "ARB-2026-") }
    var rollNumber by remember { mutableStateOf(initial?.omrRollNumber.orEmpty()) }
    var fullName by remember { mutableStateOf(initial?.fullName.orEmpty()) }
    var grade by remember { mutableStateOf(initial?.grade ?: "Grade 8") }
    var section by remember { mutableStateOf(initial?.section ?: "A") }
    var gender by remember { mutableStateOf(initial?.gender ?: "Female") }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Register New Student" else "Edit Student Record") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = studentId,
                    onValueChange = { studentId = it },
                    label = { Text("Student ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("student_id_input"),
                )
                OutlinedTextField(
                    value = rollNumber,
                    onValueChange = { rollNumber = it },
                    label = { Text("OMR Roll Number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("student_roll_input"),
                )
                OutlinedTextField(
                    value = fullName,
                    onValueChange = { fullName = it },
                    label = { Text("Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("student_name_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectorDropdown(
                        label = "Grade",
                        selected = grade,
                        options = SchoolConstants.GRADES,
                        onSelected = { grade = it },
                        modifier = Modifier.weight(1.2f),
                    )
                    SelectorDropdown(
                        label = "Section",
                        selected = section,
                        options = SchoolConstants.SECTIONS,
                        onSelected = { section = it },
                        modifier = Modifier.weight(1f),
                    )
                }
                SelectorDropdown(
                    label = "Gender",
                    selected = gender,
                    options = SchoolConstants.GENDERS,
                    onSelected = { gender = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (localError != null) {
                    Text(
                        text = localError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy,
                onClick = {
                    when {
                        studentId.isBlank() -> localError = "Student ID is required."
                        rollNumber.isBlank() -> localError = "OMR Roll Number is required."
                        fullName.trim().length < 2 -> localError = "Enter the student's full name."
                        else -> onSave(studentId, rollNumber, fullName, grade, section, gender)
                    }
                },
                modifier = Modifier.testTag("save_student_button"),
            ) {
                Text(if (isBusy) "Saving..." else "Save Student")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun CsvImportDialog(
    preview: CsvImportPreview?,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onPreview: (String) -> Unit,
    onCommit: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var csvText by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { text ->
                csvText = text
                onPreview(text)
            }.onFailure {
                onShowMessage("Could not read selected CSV file.")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bulk CSV Student Import") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Required columns: Student ID, OMR Roll Number, Full Name, Grade, Section, Gender.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { filePicker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text("Pick CSV File", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            csvText = CsvStudentImporter.SAMPLE_CSV
                            onPreview(csvText)
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Text("Sample CSV", maxLines = 1)
                    }
                }
                OutlinedTextField(
                    value = csvText,
                    onValueChange = { csvText = it },
                    label = { Text("Paste CSV rows") },
                    minLines = 4,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth().testTag("csv_paste_input"),
                )
                Button(
                    onClick = { onPreview(csvText) },
                    enabled = csvText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("validate_csv_button"),
                ) {
                    Text("Validate & Detect Duplicates")
                }

                if (preview != null) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusPill(
                            text = "${preview.validRows.size} Valid",
                            containerColor = StatusSuccessContainer,
                            contentColor = StatusSuccess,
                        )
                        StatusPill(
                            text = "${preview.duplicateRows.size} Duplicate",
                            containerColor = StatusWarningContainer,
                            contentColor = StatusWarning,
                        )
                        StatusPill(
                            text = "${preview.invalidRows.size} Invalid",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    if (preview.duplicateRows.isNotEmpty()) {
                        Text("Duplicate rows skipped:", style = MaterialTheme.typography.labelMedium)
                        preview.duplicateRows.take(5).forEach { issue ->
                            Text(
                                text = "Row ${issue.rowNumber}: ${issue.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusWarning,
                            )
                        }
                    }
                    if (preview.invalidRows.isNotEmpty()) {
                        Text("Invalid rows skipped:", style = MaterialTheme.typography.labelMedium)
                        preview.invalidRows.take(5).forEach { issue ->
                            Text(
                                text = "Row ${issue.rowNumber}: ${issue.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onCommit,
                enabled = !isBusy && (preview?.validRows?.isNotEmpty() == true),
                modifier = Modifier.testTag("commit_csv_import_button"),
            ) {
                val count = preview?.validRows?.size ?: 0
                Text(if (isBusy) "Importing..." else "Import $count Valid")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun StudentProfileDialog(
    student: StudentDoc,
    results: List<ExamResultDoc>,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
        title = { Text(student.fullName) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Student ID: ${student.studentId}", style = MaterialTheme.typography.labelLarge)
                Text("OMR Roll Number: ${student.omrRollNumber}", style = MaterialTheme.typography.bodyMedium)
                Text("Class: ${student.grade} • Section ${student.section} • ${student.gender}", style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("Examination History (${results.size})", style = MaterialTheme.typography.titleSmall)
                if (results.isEmpty()) {
                    Text(
                        "No scored answer sheets yet for this student.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    results.forEach { r ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${MarkingEngine.formatMark(r.obtainedMarks)} / ${MarkingEngine.formatMark(r.totalMarks)} marks",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        "C:${r.correctCount} • I:${r.incorrectCount} • B:${r.blankCount} • M:${r.multiCount}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                StatusPill(
                                    text = "${r.percentage}%",
                                    containerColor = if (r.percentage >= 50) StatusSuccessContainer else MaterialTheme.colorScheme.errorContainer,
                                    contentColor = if (r.percentage >= 50) StatusSuccess else MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Done") }
        },
    )
}
