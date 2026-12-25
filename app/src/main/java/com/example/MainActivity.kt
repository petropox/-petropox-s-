package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.assistant.ReminderNotifier
import com.example.data.KarpardazRepository
import com.example.data.TehranTime
import com.example.data.UiState
import com.example.firebase.configureAppCheck
import com.example.ui.KarpardazViewModel
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.ReportScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.TasksNotesScreen
import com.example.ui.theme.KarpardazTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            KarpardazTheme {
                AppContent()
            }
        }
    }
}

private enum class AppDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    ASSISTANT("دستیار", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline, "nav_assistant"),
    TASKS("کارها", Icons.Rounded.CheckBox, Icons.Outlined.CheckBox, "nav_tasks"),
    REPORT("گزارش", Icons.Rounded.Assessment, Icons.Outlined.Assessment, "nav_report"),
    SETTINGS("تنظیمات", Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
}

@Composable
private fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            KarpardazMainShell(
                uid = user.uid,
                userName = user.displayName.orEmpty(),
                userEmail = user.email.orEmpty(),
                onSignedOut = { currentUser = null }
            )
        }
    }
}

@Composable
private fun KarpardazMainShell(
    uid: String,
    userName: String,
    userEmail: String,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val viewModel: KarpardazViewModel = viewModel(
        key = uid,
        factory = viewModelFactory {
            initializer {
                KarpardazViewModel(
                    appContext = appContext,
                    repository = KarpardazRepository(appContext)
                )
            }
        }
    )

    val tasksState by viewModel.tasksState.collectAsStateWithLifecycle()
    val notesState by viewModel.notesState.collectAsStateWithLifecycle()
    val eventsState by viewModel.eventsState.collectAsStateWithLifecycle()
    val logsState by viewModel.logsState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val pendingEmail by viewModel.pendingEmailState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferencesState.collectAsStateWithLifecycle()
    val isSending by viewModel.isSending.collectAsStateWithLifecycle()
    val bannerError by viewModel.bannerError.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val needNotificationPermission by viewModel.needNotificationPermission.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedIndex by remember { mutableIntStateOf(0) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.consumeNotificationPermissionPrompt()
    }

    LaunchedEffect(needNotificationPermission) {
        if (needNotificationPermission) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !ReminderNotifier.hasNotificationPermission(context)
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                viewModel.consumeNotificationPermissionPrompt()
            }
        }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeToast()
        }
    }

    if (selectedIndex != 0) {
        BackHandler { selectedIndex = 0 }
    }

    val openTaskCount = ((tasksState as? UiState.Success)?.data ?: emptyList()).count { !it.done }
    val noteCount = ((notesState as? UiState.Success)?.data ?: emptyList()).size
    val destinations = AppDestination.entries

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        destinations.forEachIndexed { index, dest ->
                            val selected = selectedIndex == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedIndex = index },
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        selected = selected,
                                        openTaskCount = openTaskCount,
                                        hasPendingEmail = pendingEmail != null
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelMedium) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                    ) {
                        destinations.forEachIndexed { index, dest ->
                            val selected = selectedIndex == index
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectedIndex = index },
                                icon = {
                                    DestinationIcon(
                                        dest = dest,
                                        selected = selected,
                                        openTaskCount = openTaskCount,
                                        hasPendingEmail = pendingEmail != null
                                    )
                                },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    when (destinations[selectedIndex]) {
                        AppDestination.ASSISTANT -> AssistantScreen(
                            messagesState = messagesState,
                            pendingEmail = pendingEmail,
                            openTaskCount = openTaskCount,
                            noteCount = noteCount,
                            isSending = isSending,
                            bannerError = bannerError,
                            onSend = viewModel::sendCommand,
                            onConfirmEmail = viewModel::confirmPendingEmail,
                            onCancelEmail = viewModel::cancelPendingEmail,
                            onDismissError = viewModel::dismissBannerError,
                            onSpeakText = { text -> viewModel.phoneExecutor.speak(text) },
                            onClearChat = viewModel::clearChatHistory
                        )
                        AppDestination.TASKS -> TasksNotesScreen(
                            tasksState = tasksState,
                            notesState = notesState,
                            onToggleTask = viewModel::toggleTaskDone,
                            onDeleteTask = viewModel::deleteTask,
                            onAddTask = viewModel::addManualTask,
                            onAddNote = viewModel::addManualNote,
                            onDeleteNote = viewModel::deleteNote
                        )
                        AppDestination.REPORT -> ReportScreen(
                            tasksState = tasksState,
                            notesState = notesState,
                            eventsState = eventsState,
                            logsState = logsState,
                            reportHour = preferences.reportHour.toInt(),
                            onShareReport = viewModel::shareDailyReport,
                            onNotifyReport = viewModel::notifyDailyReportNow,
                            onPurgeCompleted = viewModel::purgeCompletedTasks,
                            onOpenEventInCalendar = viewModel::openEventInCalendar,
                            onDeleteEvent = viewModel::deleteEvent
                        )
                        AppDestination.SETTINGS -> SettingsScreen(
                            userName = userName,
                            userEmail = userEmail,
                            preferences = preferences,
                            onSavePreferences = viewModel::saveSettings,
                            onTestPhoneCommand = viewModel::testPhoneCommand,
                            onSignOut = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = onSignedOut
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIcon(
    dest: AppDestination,
    selected: Boolean,
    openTaskCount: Int,
    hasPendingEmail: Boolean
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    when {
        dest == AppDestination.TASKS && openTaskCount > 0 -> {
            BadgedBox(
                badge = {
                    Badge {
                        Text(TehranTime.toPersianDigits(openTaskCount.coerceAtMost(99).toString()))
                    }
                }
            ) {
                Icon(imageVector = icon, contentDescription = dest.label)
            }
        }
        dest == AppDestination.ASSISTANT && hasPendingEmail -> {
            BadgedBox(badge = { Badge() }) {
                Icon(imageVector = icon, contentDescription = dest.label)
            }
        }
        else -> {
            Icon(imageVector = icon, contentDescription = dest.label)
        }
    }
}
