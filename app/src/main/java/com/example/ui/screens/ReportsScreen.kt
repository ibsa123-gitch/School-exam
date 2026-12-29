package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.firebase.ExamDoc
import com.example.data.firebase.ExamResultDoc
import com.example.domain.DetectedMark
import com.example.domain.MarkingEngine
import com.example.domain.ReportExporter
import com.example.domain.SchoolConstants
import com.example.ui.DataState
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ErrorBanner
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.LoadingPanel
import com.example.ui.components.SelectorDropdown
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StatusWarningContainer

@Composable
fun ReportsScreen(
    examsState: DataState<List<ExamDoc>>,
    resultsState: DataState<List<ExamResultDoc>>,
    canDeleteResults: Boolean,
    onDeleteResult: (ExamResultDoc) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val exams = (examsState as? DataState.Success)?.data.orEmpty()
    val allResults = (resultsState as? DataState.Success)?.data.orEmpty()

    var selectedExamFilter by remember { mutableStateOf("All Exams") }
    var selectedSubjectFilter by remember { mutableStateOf("All Subjects") }
    var selectedGradeFilter by remember { mutableStateOf("All") }
    var selectedSectionFilter by remember { mutableStateOf("All") }
    var viewingResult by remember { mutableStateOf<ExamResultDoc?>(null) }

    val selectedExamObj = exams.firstOrNull { it.title == selectedExamFilter }
    val examById = remember(exams) { exams.associateBy { it.id } }

    val filtered = remember(allResults, selectedExamObj, selectedSubjectFilter, selectedGradeFilter, selectedSectionFilter, examById) {
        allResults.filter { r ->
            val parentExam = examById[r.examId]
            val matchExam = selectedExamObj == null || r.examId == selectedExamObj.id
            val matchSubject = selectedSubjectFilter == "All Subjects" ||
                (parentExam?.subject.equals(selectedSubjectFilter, ignoreCase = true))
            val matchGrade = selectedGradeFilter == "All" || r.grade.equals(selectedGradeFilter, ignoreCase = true)
            val matchSec = selectedSectionFilter == "All" || r.section.equals(selectedSectionFilter, ignoreCase = true)
            matchExam && matchSubject && matchGrade && matchSec
        }.sortedByDescending { it.percentage }
    }

    val avgPct = if (filtered.isEmpty()) 0.0 else filtered.map { it.percentage }.average()
    val highestPct = filtered.maxOfOrNull { it.percentage } ?: 0.0
    val passRate = if (filtered.isEmpty()) 0.0 else filtered.count { it.percentage >= 50.0 } * 100.0 / filtered.size

    val buckets = remember(filtered) {
        listOf(
            "90+" to filtered.count { it.percentage >= 90.0 },
            "80–89" to filtered.count { it.percentage >= 80.0 && it.percentage < 90.0 },
            "70–79" to filtered.count { it.percentage >= 70.0 && it.percentage < 80.0 },
            "50–69" to filtered.count { it.percentage >= 50.0 && it.percentage < 70.0 },
            "<50" to filtered.count { it.percentage < 50.0 },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Filter Card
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
                    Text("Filter Academic Reports", style = MaterialTheme.typography.titleSmall)
                    SelectorDropdown(
                        label = "Examination",
                        selected = selectedExamFilter,
                        options = listOf("All Exams") + exams.map { it.title },
                        onSelected = { selectedExamFilter = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    SelectorDropdown(
                        label = "Subject",
                        selected = selectedSubjectFilter,
                        options = listOf("All Subjects") + SchoolConstants.SUBJECTS,
                        onSelected = { selectedSubjectFilter = it },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectorDropdown(
                            label = "Grade",
                            selected = selectedGradeFilter,
                            options = listOf("All") + SchoolConstants.GRADES,
                            onSelected = { selectedGradeFilter = it },
                            modifier = Modifier.weight(1.2f),
                        )
                        SelectorDropdown(
                            label = "Section",
                            selected = selectedSectionFilter,
                            options = listOf("All") + SchoolConstants.SECTIONS,
                            onSelected = { selectedSectionFilter = it },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            enabled = filtered.isNotEmpty(),
                            onClick = {
                                val csv = ReportExporter.buildConsolidatedCsv(selectedExamObj, filtered)
                                ReportExporter.shareCsvFile(context, "arabsa_exam_results.csv", csv)
                                    .onFailure { onShowMessage("Could not export CSV file.") }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("export_csv_button"),
                        ) {
                            Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Excel CSV")
                        }
                        OutlinedButton(
                            enabled = filtered.isNotEmpty(),
                            onClick = {
                                val subtitle = "$selectedExamFilter • Grade: $selectedGradeFilter • Sec: $selectedSectionFilter"
                                ReportExporter.shareConsolidatedPdf(
                                    context = context,
                                    title = "Consolidated Examination Result Report",
                                    subtitle = subtitle,
                                    results = filtered,
                                ).onFailure { onShowMessage("Could not generate PDF report.") }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("export_pdf_button"),
                        ) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PDF Report")
                        }
                    }
                }
            }
        }

        when (resultsState) {
            is DataState.Loading -> item { LoadingPanel("Loading results...") }
            is DataState.Error -> item { ErrorBanner(resultsState.message) }
            is DataState.Success -> {
                if (filtered.isEmpty()) {
                    item {
                        EmptyStatePanel(
                            title = "No examination results yet",
                            description = "Scan and score answer sheets in the OMR Scan tab to see analytics, distributions, and downloadable reports.",
                            icon = Icons.Outlined.Assessment,
                        )
                    }
                } else {
                    // KPI Summary Row
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                KpiMetricCard(
                                    label = "Scored",
                                    value = filtered.size.toString(),
                                    icon = Icons.Outlined.Assessment,
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                KpiMetricCard(
                                    label = "Average",
                                    value = "${String.format("%.1f", avgPct)}%",
                                    icon = Icons.Outlined.TrendingUp,
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                KpiMetricCard(
                                    label = "Highest",
                                    value = "${String.format("%.1f", highestPct)}%",
                                    icon = Icons.Outlined.EmojiEvents,
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                KpiMetricCard(
                                    label = "Pass Rate",
                                    value = "${String.format("%.0f", passRate)}%",
                                    icon = Icons.Outlined.CheckCircle,
                                    containerColor = StatusSuccessContainer,
                                    contentColor = StatusSuccess,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Score Distribution Native Canvas Bar Chart
                    item {
                        ScoreDistributionCard(buckets = buckets)
                    }

                    item {
                        Text(
                            text = "Individual Student Results (${filtered.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    items(filtered, key = { it.id }) { res ->
                        val examTitle = exams.firstOrNull { it.id == res.examId }?.title ?: "Exam"
                        ResultRowCard(
                            result = res,
                            examTitle = examTitle,
                            canDelete = canDeleteResults,
                            onClick = { viewingResult = res },
                            onDelete = { onDeleteResult(res) },
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    viewingResult?.let { res ->
        val exam = exams.firstOrNull { it.id == res.examId }
        ResultBreakdownDialog(
            result = res,
            exam = exam,
            onDismiss = { viewingResult = null },
        )
    }
}

@Composable
private fun ScoreDistributionCard(buckets: List<Pair<String, Int>>) {
    val maxCount = (buckets.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    val barColor = MaterialTheme.colorScheme.primary
    val lowBarColor = MaterialTheme.colorScheme.error
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Score Distribution (%)", style = MaterialTheme.typography.titleSmall)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp),
            ) {
                val count = buckets.size
                val slotW = size.width / count
                val barW = slotW * 0.56f
                buckets.forEachIndexed { idx, (label, value) ->
                    val x = idx * slotW + (slotW - barW) / 2f
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(x, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = CornerRadius(12f, 12f),
                    )
                    val fraction = value.toFloat() / maxCount.toFloat()
                    val h = (size.height * fraction).coerceAtLeast(if (value > 0) 12f else 0f)
                    if (h > 0f) {
                        drawRoundRect(
                            color = if (label == "<50") lowBarColor else barColor,
                            topLeft = Offset(x, size.height - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(12f, 12f),
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                buckets.forEach { (label, value) ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "$value",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRowCard(
    result: ExamResultDoc,
    examTitle: String,
    canDelete: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val passed = result.percentage >= 50.0
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = result.studentName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$examTitle • ${result.grade}-${result.section}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "C:${result.correctCount}  W:${result.incorrectCount}  B:${result.blankCount}  M:${result.multiCount}  •  ${MarkingEngine.formatMark(result.obtainedMarks)}/${MarkingEngine.formatMark(result.totalMarks)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusPill(
                    text = "${result.percentage}%",
                    containerColor = if (passed) StatusSuccessContainer else MaterialTheme.colorScheme.errorContainer,
                    contentColor = if (passed) StatusSuccess else MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = result.gradeBand,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (canDelete) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete result for ${result.studentName}",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultBreakdownDialog(
    result: ExamResultDoc,
    exam: ExamDoc?,
    onDismiss: () -> Unit,
) {
    val keyList = exam?.decodedAnswerKey().orEmpty()
    val answers = result.decodedAnswers()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(result.studentName) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = exam?.title ?: "Examination Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "ID: ${result.studentId} • OMR Roll: ${result.omrRollNumber} • ${result.grade}-${result.section}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                StatusPill(
                    text = "${MarkingEngine.formatMark(result.obtainedMarks)} / ${MarkingEngine.formatMark(result.totalMarks)} marks (${result.percentage}%) • ${result.gradeBand}",
                    containerColor = if (result.percentage >= 50) StatusSuccessContainer else MaterialTheme.colorScheme.errorContainer,
                    contentColor = if (result.percentage >= 50) StatusSuccess else MaterialTheme.colorScheme.onErrorContainer,
                )
                if (!result.confidenceNote.isNullOrBlank()) {
                    Text(
                        text = "Scan note: ${result.confidenceNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                Text("Question-by-Question Answer Breakdown", style = MaterialTheme.typography.labelLarge)
                if (keyList.isEmpty()) {
                    Text("Answer key unavailable for this exam.", style = MaterialTheme.typography.bodySmall)
                } else {
                    keyList.forEach { q ->
                        val ans = answers[q.number] ?: DetectedMark.BLANK
                        val isCorrect = ans.code == q.correctOption.code
                        val rowColor = when {
                            isCorrect -> StatusSuccess
                            ans.isFlagged -> StatusWarning
                            else -> MaterialTheme.colorScheme.error
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Q${q.number}: Marked ${ans.label}  (Key ${q.correctOption.code})",
                                style = MaterialTheme.typography.bodySmall,
                                color = rowColor,
                            )
                            Text(
                                text = if (isCorrect) "+${MarkingEngine.formatMark(q.markValue)}" else "0",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = rowColor,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Close") }
        },
    )
}
