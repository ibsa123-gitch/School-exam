package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.firebase.SchoolRepository
import com.example.data.firebase.UserProfileDoc
import com.example.data.firebase.configureAppCheck
import com.example.data.firebase.signOutUser
import com.example.domain.UserRole
import com.example.ui.DataState
import com.example.ui.MainViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ExamsScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.OmrScanScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.StudentsScreen
import com.example.ui.theme.ArabsaExamsTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

enum class AppTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME("Home", Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    STUDENTS("Students", Icons.Filled.Groups, Icons.Outlined.Groups, "nav_students"),
    EXAMS("Exams", Icons.Filled.MenuBook, Icons.Outlined.MenuBook, "nav_exams"),
    OMR("OMR Scan", Icons.Filled.DocumentScanner, Icons.Outlined.DocumentScanner, "nav_omr"),
    REPORTS("Reports", Icons.Filled.Assessment, Icons.Outlined.Assessment, "nav_reports"),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // CRITICAL: Configure App Check with launch intent BEFORE setContent, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            ArabsaExamsTheme {
                ArabsaRoot()
            }
        }
    }
}

@Composable
private fun ArabsaRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    if (currentUser == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = currentUser!!.uid
        key(uid) {
            ArabsaWorkspace(uid = uid)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArabsaWorkspace(uid: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: MainViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                MainViewModel(
                    userId = uid,
                    repository = SchoolRepository(context.applicationContext),
                )
            }
        },
    )

    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val studentsState by vm.studentsState.collectAsStateWithLifecycle()
    val examsState by vm.examsState.collectAsStateWithLifecycle()
    val resultsState by vm.resultsState.collectAsStateWithLifecycle()
    val logsState by vm.logsState.collectAsStateWithLifecycle()
    val omrState by vm.omrState.collectAsStateWithLifecycle()
    val importPreview by vm.importPreview.collectAsStateWithLifecycle()
    val feedback by vm.feedbackMessage.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()

    val profile = (profileState as? DataState.Success)?.data
    val activeRole = profile?.roleEnum() ?: UserRole.SYSTEM_ADMIN
    val schoolName = profile?.schoolName ?: "Arabsa Primary & Middle School"

    var currentTab by remember { mutableStateOf(AppTab.HOME) }
    var openImportSignal by remember { mutableIntStateOf(0) }
    var openCreateExamSignal by remember { mutableIntStateOf(0) }
    var preselectedExamId by remember { mutableStateOf<String?>(null) }
    var showRoleDialog by remember { mutableStateOf(false) }
    var showSetupDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(feedback) {
        val msg = feedback
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearFeedback()
        }
    }

    if (currentTab != AppTab.HOME) {
        BackHandler { currentTab = AppTab.HOME }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                CenterAlignedTopAppBar(
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                    title = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = when (currentTab) {
                                    AppTab.HOME -> "Arabsa Exams"
                                    AppTab.STUDENTS -> "Students & Import"
                                    AppTab.EXAMS -> "Examinations"
                                    AppTab.OMR -> "OMR Scanner"
                                    AppTab.REPORTS -> "Results & Reports"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = activeRole.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showSetupDialog = true },
                            modifier = Modifier.testTag("top_setup_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = "School setup",
                            )
                        }
                        IconButton(
                            onClick = { showRoleDialog = true },
                            modifier = Modifier.testTag("top_role_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ManageAccounts,
                                contentDescription = "Switch active role",
                            )
                        }
                        IconButton(
                            onClick = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                )
                            },
                            modifier = Modifier.testTag("sign_out_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = "Sign out",
                            )
                        }
                    },
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag(tab.testTag),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(modifier = Modifier.fillMaxSize().widthIn(max = 880.dp)) {
                        when (currentTab) {
                            AppTab.HOME -> HomeDashboardScreen(
                                profileState = profileState,
                                studentsState = studentsState,
                                examsState = examsState,
                                resultsState = resultsState,
                                logsState = logsState,
                                isBusy = isBusy,
                                onOpenRoleSwitcher = { showRoleDialog = true },
                                onNavigateStudentsImport = {
                                    currentTab = AppTab.STUDENTS
                                    openImportSignal++
                                },
                                onNavigateCreateExam = {
                                    currentTab = AppTab.EXAMS
                                    openCreateExamSignal++
                                },
                                onNavigateOmrScan = { currentTab = AppTab.OMR },
                                onNavigateReports = { currentTab = AppTab.REPORTS },
                                onLoadSampleData = { vm.loadStarterSchoolData() },
                            )

                            AppTab.STUDENTS -> StudentsScreen(
                                studentsState = studentsState,
                                resultsState = resultsState,
                                importPreview = importPreview,
                                canManageStudents = activeRole.canManageStudents,
                                isBusy = isBusy,
                                openImportSignal = openImportSignal,
                                onConsumeOpenImport = { openImportSignal = 0 },
                                onSaveStudent = { id, sid, roll, name, grade, sec, gender, done ->
                                    vm.saveStudent(id, sid, roll, name, grade, sec, gender, done)
                                },
                                onDeleteStudent = { vm.deleteStudent(it) },
                                onPreviewCsv = { vm.previewCsvImport(it) },
                                onCommitCsv = { done -> vm.commitCsvImport(done) },
                                onClearCsvPreview = { vm.clearImportPreview() },
                                onShowMessage = { vm.showMessage(it) },
                            )

                            AppTab.EXAMS -> ExamsScreen(
                                schoolName = schoolName,
                                examsState = examsState,
                                resultsState = resultsState,
                                canManageExams = activeRole.canManageExams,
                                isBusy = isBusy,
                                openCreateSignal = openCreateExamSignal,
                                onConsumeOpenCreate = { openCreateExamSignal = 0 },
                                onSaveExam = { id, title, subj, grade, sec, status, date, key, done ->
                                    vm.saveExam(id, title, subj, grade, sec, status, date, key, done)
                                },
                                onUpdateExamStatus = { exam, newStatus ->
                                    vm.updateExamStatus(exam, newStatus)
                                },
                                onDeleteExam = { vm.deleteExam(it) },
                                onScanExam = { exam ->
                                    preselectedExamId = exam.id
                                    currentTab = AppTab.OMR
                                },
                                onShowMessage = { vm.showMessage(it) },
                            )

                            AppTab.OMR -> OmrScanScreen(
                                examsState = examsState,
                                studentsState = studentsState,
                                omrState = omrState,
                                preselectedExamId = preselectedExamId,
                                canScanOmr = activeRole.canScanOmr,
                                isBusy = isBusy,
                                onRunRecognition = { uri, exam ->
                                    vm.runOmrRecognition(context, uri, exam)
                                },
                                onStartManual = { exam -> vm.startManualOmrReview(exam) },
                                onUpdateAnswer = { q, mark -> vm.updateOmrAnswer(q, mark) },
                                onResetOmr = { vm.resetOmrState() },
                                onScoreAndSave = { exam, student, ans, flags, note ->
                                    vm.scoreAndSaveOmrResult(exam, student, ans, flags, note) {
                                        currentTab = AppTab.REPORTS
                                    }
                                },
                                onShowMessage = { vm.showMessage(it) },
                            )

                            AppTab.REPORTS -> ReportsScreen(
                                examsState = examsState,
                                resultsState = resultsState,
                                canDeleteResults = activeRole.canManageExams,
                                onDeleteResult = { vm.deleteResult(it) },
                                onShowMessage = { vm.showMessage(it) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRoleDialog) {
        RoleSwitcherDialog(
            currentRole = activeRole,
            onSelect = { role ->
                vm.switchRole(role)
                showRoleDialog = false
            },
            onDismiss = { showRoleDialog = false },
        )
    }

    if (showSetupDialog) {
        SchoolSetupDialog(
            profile = profile,
            isBusy = isBusy,
            onSave = { display, school, year ->
                vm.updateSchoolSetup(display, school, year) {
                    showSetupDialog = false
                }
            },
            onDismiss = { showSetupDialog = false },
        )
    }
}

@Composable
private fun SchoolSetupDialog(
    profile: UserProfileDoc?,
    isBusy: Boolean,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var displayName by remember(profile) { mutableStateOf(profile?.displayName ?: "School Administrator") }
    var schoolName by remember(profile) { mutableStateOf(profile?.schoolName ?: "Arabsa Primary & Middle School") }
    var academicYear by remember(profile) { mutableStateOf(profile?.academicYear ?: "2026/27") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("School App Setup") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = schoolName,
                    onValueChange = { schoolName = it },
                    label = { Text("School Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_school_name_input"),
                )
                OutlinedTextField(
                    value = academicYear,
                    onValueChange = { academicYear = it },
                    label = { Text("Academic Year") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_year_input"),
                )
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Administrator / Staff Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("setup_display_name_input"),
                )
                if (error != null) {
                    Text(
                        text = error!!,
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
                    if (schoolName.isBlank() || academicYear.isBlank() || displayName.isBlank()) {
                        error = "All fields are required."
                    } else {
                        error = null
                        onSave(displayName, schoolName, academicYear)
                    }
                },
                modifier = Modifier.testTag("save_setup_button"),
            ) {
                Text(if (isBusy) "Saving..." else "Save Setup")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun RoleSwitcherDialog(
    currentRole: UserRole,
    onSelect: (UserRole) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Active Role View") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Switch perspectives across the four Arabsa system roles:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                UserRole.entries.forEach { role ->
                    val selected = role == currentRole
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(role) },
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = role.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = role.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
