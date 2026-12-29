package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.firebase.ActivityLogDoc
import com.example.data.firebase.ExamDoc
import com.example.data.firebase.ExamResultDoc
import com.example.data.firebase.StudentDoc
import com.example.data.firebase.UserProfileDoc
import com.example.domain.UserRole
import com.example.ui.DataState
import com.example.ui.components.DrawableBannerImage
import com.example.ui.components.ErrorBanner
import com.example.ui.components.KpiMetricCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusSuccessContainer

@Composable
fun HomeDashboardScreen(
    profileState: DataState<UserProfileDoc?>,
    studentsState: DataState<List<StudentDoc>>,
    examsState: DataState<List<ExamDoc>>,
    resultsState: DataState<List<ExamResultDoc>>,
    logsState: DataState<List<ActivityLogDoc>>,
    isBusy: Boolean,
    onOpenRoleSwitcher: () -> Unit,
    onNavigateStudentsImport: () -> Unit,
    onNavigateCreateExam: () -> Unit,
    onNavigateOmrScan: () -> Unit,
    onNavigateReports: () -> Unit,
    onLoadSampleData: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val profile = (profileState as? DataState.Success)?.data
    val role = profile?.roleEnum() ?: UserRole.SYSTEM_ADMIN
    val students = (studentsState as? DataState.Success)?.data.orEmpty()
    val exams = (examsState as? DataState.Success)?.data.orEmpty()
    val results = (resultsState as? DataState.Success)?.data.orEmpty()
    val logs = (logsState as? DataState.Success)?.data.orEmpty()

    val avgScore = if (results.isEmpty()) 0.0 else results.map { it.percentage }.average()
    val flaggedCount = results.count { it.flaggedQuestions.isNotEmpty() && !it.verified }
    val showStarterCard = studentsState is DataState.Success && students.isEmpty() && exams.isEmpty()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Error banners if any stream failed
        if (studentsState is DataState.Error) {
            item { ErrorBanner(studentsState.message) }
        }
        if (examsState is DataState.Error) {
            item { ErrorBanner(examsState.message) }
        }

        // Hero Campus Card with overlapping role pill
        item {
            Card(
                shape = MaterialTheme.shapes.extraLarge,
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    DrawableBannerImage(
                        resId = R.drawable.img_school_hero,
                        contentDescription = "Arabsa Primary and Middle School",
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 8.2f),
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color(0x28063728),
                                        Color(0xDA063728),
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatusPill(
                            text = "Cloud Synced",
                            containerColor = StatusSuccessContainer.copy(alpha = 0.94f),
                            contentColor = StatusSuccess,
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = (profile?.schoolName ?: "Arabsa Primary & Middle School").uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFFE5B4),
                        )
                        Text(
                            text = "Welcome, ${profile?.displayName?.substringBefore(" ") ?: "Staff"}",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CloudDone,
                                contentDescription = null,
                                tint = Color(0xFFC8F0DF),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Academic Year ${profile?.academicYear ?: "2026/27"} • ${role.displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Starter Data Onboarding Banner when workspace is empty
        if (showStarterCard) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.School,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Ready to set up your school?",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        Text(
                            text = "Import your student CSV roster, create exams manually, or load sample Arabsa Grade 7 & 8 records (including a 100-question mock exam) to explore every workflow immediately.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.88f),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onLoadSampleData,
                                enabled = !isBusy,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("load_sample_data_button"),
                            ) {
                                Text(if (isBusy) "Loading..." else "Load Sample Data")
                            }
                            OutlinedButton(
                                onClick = onNavigateStudentsImport,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text("Import CSV")
                            }
                        }
                    }
                }
            }
        }

        // Active Role Perspective Bar
        item {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = MaterialTheme.shapes.large,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .clickable(onClick = onOpenRoleSwitcher)
                    .testTag("role_switcher_card"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "ACTIVE ROLE • ${role.displayName.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = role.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    StatusPill(
                        text = "Switch",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }

        // 2x2 KPI Summary Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    KpiMetricCard(
                        label = "Students",
                        value = students.size.toString(),
                        subtitle = "${students.map { "${it.grade}-${it.section}" }.distinct().size} active sections",
                        icon = Icons.Outlined.Groups,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricCard(
                        label = "Exams",
                        value = exams.size.toString(),
                        subtitle = "${exams.count { it.questionCount >= 100L }} full 100-Q exams",
                        icon = Icons.Outlined.MenuBook,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    KpiMetricCard(
                        label = "Sheets Scored",
                        value = results.size.toString(),
                        subtitle = if (flaggedCount > 0) "$flaggedCount need review" else "All verified",
                        icon = Icons.Outlined.AssignmentTurnedIn,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    KpiMetricCard(
                        label = "Avg Score",
                        value = if (results.isEmpty()) "—" else "${String.format("%.1f", avgScore)}%",
                        subtitle = if (results.isEmpty()) "No scans yet" else "No negative marking",
                        icon = Icons.Outlined.TrendingUp,
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Quick Actions Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Quick Workflows",
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickActionTile(
                        title = "Import CSV",
                        subtitle = "Bulk roster",
                        icon = Icons.Outlined.UploadFile,
                        onClick = onNavigateStudentsImport,
                        modifier = Modifier.weight(1f).testTag("quick_import_csv"),
                    )
                    QuickActionTile(
                        title = "New Exam",
                        subtitle = "Up to 100 Qs",
                        icon = Icons.Outlined.AddBox,
                        onClick = onNavigateCreateExam,
                        modifier = Modifier.weight(1f).testTag("quick_new_exam"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickActionTile(
                        title = "Scan OMR",
                        subtitle = "Camera / AI",
                        icon = Icons.Outlined.DocumentScanner,
                        onClick = onNavigateOmrScan,
                        modifier = Modifier.weight(1f).testTag("quick_scan_omr"),
                    )
                    QuickActionTile(
                        title = "Reports",
                        subtitle = "CSV & PDF",
                        icon = Icons.Outlined.Assessment,
                        onClick = onNavigateReports,
                        modifier = Modifier.weight(1f).testTag("quick_reports"),
                    )
                }
            }
        }

        // Recent Activity Feed
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Recent Examination Activity",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }

        if (logs.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No activity recorded yet. Student imports, exam creation, and OMR scans appear here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(logs.take(6), key = { it.id }) { log ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = MaterialTheme.shapes.medium,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = log.actorRole.take(1).uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = log.action,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = log.details,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = log.actorRole,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier
            .heightIn(min = 78.dp)
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(21.dp),
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
