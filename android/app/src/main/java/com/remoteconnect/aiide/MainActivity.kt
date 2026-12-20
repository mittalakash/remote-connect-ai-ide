package com.remoteconnect.aiide

import android.Manifest
import android.accounts.AccountManager
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.remoteconnect.aiide.ui.AccountSwitcherButton
import com.remoteconnect.aiide.ui.BrandBlue
import com.remoteconnect.aiide.ui.CanvasBg
import com.remoteconnect.aiide.ui.ChatDetailScreen
import com.remoteconnect.aiide.ui.ClaudeCodeView
import com.remoteconnect.aiide.ui.DevicesScreen
import com.remoteconnect.aiide.ui.EditorWorkspacesView
import com.remoteconnect.aiide.ui.HistoryScreen
import com.remoteconnect.aiide.ui.ProviderSwitcherBar
import com.remoteconnect.aiide.ui.RemoteConnectTheme
import com.remoteconnect.aiide.ui.RemoteViewModel
import com.remoteconnect.aiide.ui.SessionsScreen
import com.remoteconnect.aiide.ui.SettingsScreen
import com.remoteconnect.aiide.ui.StatusGreen
import com.remoteconnect.aiide.voice.VoiceController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RemoteConnectTheme {
                RemoteConnectApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemoteConnectApp(vm: RemoteViewModel = viewModel()) {
    val context = LocalContext.current
    val accounts by vm.accounts.collectAsState()
    val activeEmail by vm.activeEmail.collectAsState()
    val devices by vm.devices.collectAsState()
    val selectedDevice by vm.selectedDevice.collectAsState()
    val selectedConversation by vm.selectedConversation.collectAsState()
    val chatMessages by vm.chatMessages.collectAsState()
    val projects by vm.projects.collectAsState()
    val models by vm.models.collectAsState()
    val selectedModelId by vm.selectedModelId.collectAsState()
    val activeProvider by vm.activeProvider.collectAsState()
    val editorWorkspaces by vm.editorWorkspaces.collectAsState()
    val claudeOutput by vm.claudeOutput.collectAsState()
    val conversations by vm.conversations.collectAsState()
    val history by vm.history.collectAsState()
    val wsConnected by vm.wsConnected.collectAsState()
    val onlyRunning by vm.onlyRunning.collectAsState()
    val autoSpeak by vm.autoSpeak.collectAsState()
    val keepScreenAwake by vm.keepScreenAwake.collectAsState()
    val includeArchived by vm.includeArchived.collectAsState()

    val activity = context as? Activity
    LaunchedEffect(keepScreenAwake) {
        activity?.window?.let { win ->
            if (keepScreenAwake) {
                win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                win.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    val pairingCode by vm.pairingCode.collectAsState()
    val statusBanner by vm.statusBanner.collectAsState()
    val isBusy by vm.isBusy.collectAsState()

    var currentTab by remember { mutableIntStateOf(0) }
    var isListening by remember { mutableStateOf(false) }
    var voiceDraft by remember { mutableStateOf("") }
    var localVoiceError by remember { mutableStateOf<String?>(null) }

    val voice = remember {
        VoiceController(
            context = context,
            onPartialText = { voiceDraft = it },
            onFinalText = { voiceDraft = it },
            onListeningChanged = { isListening = it },
            onErrorMessage = { localVoiceError = it },
        )
    }
    DisposableEffect(Unit) {
        onDispose { voice.release() }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            voice.startListening()
        } else {
            localVoiceError = "Microphone permission is needed for voice commands"
        }
    }

    val accountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val chosen = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
            if (!chosen.isNullOrBlank()) {
                vm.addOrSwitchAccount(chosen)
            }
        }
    }

    val launchGoogleAccountPicker: () -> Unit = {
        @Suppress("DEPRECATION")
        val intent = AccountManager.newChooseAccountIntent(
            null,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null,
        )
        runCatching { accountPickerLauncher.launch(intent) }
            .onFailure { localVoiceError = "No Google account picker available; use 'Add account by email'" }
    }

    val triggerVoiceInput: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) voice.startListening() else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    Scaffold(
        containerColor = CanvasBg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(if (wsConnected) StatusGreen else Color(0xFF9AA0A6)),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Remote Connect AI IDE",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    AccountSwitcherButton(
                        accounts = accounts,
                        activeEmail = activeEmail,
                        onSwitchAccount = { vm.addOrSwitchAccount(it) },
                        onPickDeviceGoogleAccount = launchGoogleAccountPicker,
                        onAddManualAccount = { email, name -> vm.addOrSwitchAccount(email, name) },
                    )
                    Spacer(Modifier.width(8.dp))
                },
            )
        },
        bottomBar = {
            if (selectedDevice == null) {
                NavigationBar(containerColor = Color.White) {
                    NavigationBarItem(
                        selected = currentTab == 0,
                        onClick = { currentTab = 0 },
                        icon = { Icon(Icons.Default.Computer, contentDescription = null) },
                        label = { Text("Devices") },
                    )
                    NavigationBarItem(
                        selected = currentTab == 1,
                        onClick = {
                            currentTab = 1
                            vm.refreshHistory()
                        },
                        icon = { Icon(Icons.Default.History, contentDescription = null) },
                        label = { Text("History") },
                    )
                    NavigationBarItem(
                        selected = currentTab == 2,
                        onClick = { currentTab = 2 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("Settings") },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = BrandBlue)
            }

            val bannerText = localVoiceError ?: statusBanner
            if (!bannerText.isNullOrBlank()) {
                Surface(
                    color = Color(0xFFFEF7E0),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF5F370E),
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                localVoiceError = null
                                vm.clearBanner()
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            val activeDevice = selectedDevice
            val activeConversation = selectedConversation
            if (activeDevice != null && activeConversation != null) {
                ChatDetailScreen(
                    conversation = activeConversation,
                    messages = chatMessages,
                    models = models,
                    selectedModelId = selectedModelId,
                    online = activeDevice.online,
                    isListening = isListening,
                    voiceDraft = voiceDraft,
                    autoSpeak = autoSpeak,
                    onVoiceDraftConsumed = { voiceDraft = "" },
                    onSelectModel = { vm.setSelectedModel(it) },
                    onToggleAutoSpeak = { vm.setAutoSpeak(it) },
                    onStartVoice = triggerVoiceInput,
                    onStopVoice = { voice.stopListening() },
                    onSendMessage = { text, inputMode ->
                        vm.sendMessageToConversation(activeConversation, text, inputMode) { reply ->
                            if (autoSpeak) voice.speak(reply)
                        }
                    },
                    onBack = { vm.openConversation(null) },
                    onRefresh = { vm.refreshTranscript(activeConversation, silent = false) },
                    onSilentPoll = { vm.refreshTranscript(activeConversation, silent = true) },
                    onSpeakText = { voice.speak(it) },
                )
            } else if (activeDevice != null) {
                Column(modifier = Modifier.fillMaxSize()) {
                    ProviderSwitcherBar(
                        providers = activeDevice.providers,
                        activeProvider = activeProvider,
                        onSelectProvider = { vm.setActiveProvider(it) },
                    )
                    when (activeProvider) {
                        "claude" -> ClaudeCodeView(
                            device = activeDevice,
                            output = claudeOutput,
                            isListening = isListening,
                            voiceDraft = voiceDraft,
                            onVoiceDraftConsumed = { voiceDraft = "" },
                            onBack = { vm.selectDevice(null) },
                            onStartVoice = triggerVoiceInput,
                            onStopVoice = { voice.stopListening() },
                            onSpeakText = { voice.speak(it) },
                            onSendPrompt = { prompt, mode ->
                                vm.sendClaudePrompt(prompt, mode) { reply ->
                                    if (autoSpeak) voice.speak(reply)
                                }
                            },
                        )
                        "vscode", "cursor" -> EditorWorkspacesView(
                            device = activeDevice,
                            provider = activeProvider,
                            workspaces = editorWorkspaces,
                            onBack = { vm.selectDevice(null) },
                            onRefresh = { vm.loadEditorWorkspaces(activeDevice, activeProvider) },
                            onOpenWorkspace = { folder -> vm.openWorkspaceOnHost(activeProvider, folder) },
                        )
                        else -> SessionsScreen(
                            device = activeDevice,
                            conversations = conversations,
                            projects = projects,
                            models = models,
                            selectedModelId = selectedModelId,
                            onSelectModel = { vm.setSelectedModel(it) },
                            includeArchived = includeArchived,
                            isListening = isListening,
                            voiceDraft = voiceDraft,
                            onVoiceDraftConsumed = { voiceDraft = "" },
                            onBack = { vm.selectDevice(null) },
                            onRefresh = {
                                vm.loadConversations(activeDevice)
                                vm.loadProjects(activeDevice)
                                vm.loadModels(activeDevice)
                            },
                            onToggleArchived = { vm.setIncludeArchived(it) },
                            onStartVoice = triggerVoiceInput,
                            onStopVoice = { voice.stopListening() },
                            onSpeakText = { voice.speak(it) },
                            onOpenConversation = { vm.openConversation(it) },
                            onCreateConversation = { title, prompt, model, inputMode, projectId ->
                                vm.createConversation(title, prompt, model, inputMode, projectId) { summary ->
                                    if (autoSpeak) voice.speak(summary)
                                }
                            },
                            onCreateNewProject = { name, parentDir, firstPrompt ->
                                vm.createNewProject(name, parentDir, firstPrompt)
                            },
                            onToggleFlag = { item, field, value -> vm.toggleConversationFlag(item, field, value) },
                            onDeleteConversation = { vm.deleteConversation(it) },
                        )
                    }
                }
            } else {
                when (currentTab) {
                    0 -> DevicesScreen(
                        activeEmail = activeEmail,
                        devices = devices,
                        onlyRunning = onlyRunning,
                        pairingCode = pairingCode,
                        onToggleOnlyRunning = { vm.setOnlyRunningFilter(it) },
                        onRefresh = { vm.refreshAll() },
                        onSelectDevice = { vm.selectDevice(it) },
                        onRenameDevice = { id, name -> vm.renameDevice(id, name) },
                        onDeleteDevice = { id -> vm.deleteDevice(id) },
                        onGeneratePairingCode = { vm.generatePairingCode() },
                        onPickAccount = launchGoogleAccountPicker,
                    )
                    1 -> HistoryScreen(
                        history = history,
                        onRefresh = { vm.refreshHistory() },
                    )
                    else -> SettingsScreen(
                        wsConnected = wsConnected,
                        autoSpeak = autoSpeak,
                        keepScreenAwake = keepScreenAwake,
                        onReconnect = { vm.reconnect() },
                        onToggleAutoSpeak = { vm.setAutoSpeak(it) },
                        onToggleKeepScreenAwake = { vm.setKeepScreenAwake(it) },
                    )
                }
            }
        }
    }
}
