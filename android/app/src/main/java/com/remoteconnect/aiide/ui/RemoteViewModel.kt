package com.remoteconnect.aiide.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.remoteconnect.aiide.data.local.AccountEntity
import com.remoteconnect.aiide.data.local.AppPrefs
import com.remoteconnect.aiide.data.local.ConversationEntity
import com.remoteconnect.aiide.data.local.DeviceEntity
import com.remoteconnect.aiide.data.local.RemoteConnectDb
import com.remoteconnect.aiide.data.remote.ChatMessage
import com.remoteconnect.aiide.data.remote.HistoryEntry
import com.remoteconnect.aiide.data.remote.ModelOption
import com.remoteconnect.aiide.data.remote.PairingCodeResult
import com.remoteconnect.aiide.data.remote.ProjectInfo
import com.remoteconnect.aiide.data.remote.RelayApiClient
import com.remoteconnect.aiide.data.remote.WorkspaceInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.WebSocket

class RemoteViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = RemoteConnectDb.getInstance(app).dao()
    private val api = RelayApiClient()
    val prefs = AppPrefs(app)

    val accounts: StateFlow<List<AccountEntity>> = dao.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeEmail = MutableStateFlow(prefs.activeAccountEmail ?: "")
    val activeEmail: StateFlow<String> = _activeEmail.asStateFlow()

    private val _relayUrl = MutableStateFlow(prefs.relayUrl)
    val relayUrl: StateFlow<String> = _relayUrl.asStateFlow()

    private val _onlyRunning = MutableStateFlow(prefs.onlyRunningFilter)
    val onlyRunning: StateFlow<Boolean> = _onlyRunning.asStateFlow()

    private val _autoSpeak = MutableStateFlow(prefs.autoSpeakReplies)
    val autoSpeak: StateFlow<Boolean> = _autoSpeak.asStateFlow()

    private val _keepScreenAwake = MutableStateFlow(prefs.keepScreenAwake)
    val keepScreenAwake: StateFlow<Boolean> = _keepScreenAwake.asStateFlow()

    private val _wsConnected = MutableStateFlow(false)
    val wsConnected: StateFlow<Boolean> = _wsConnected.asStateFlow()

    private val _selectedDevice = MutableStateFlow<DeviceEntity?>(null)
    val selectedDevice: StateFlow<DeviceEntity?> = _selectedDevice.asStateFlow()

    private val _selectedConversation = MutableStateFlow<ConversationEntity?>(null)
    val selectedConversation: StateFlow<ConversationEntity?> = _selectedConversation.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _projects = MutableStateFlow<List<ProjectInfo>>(emptyList())
    val projects: StateFlow<List<ProjectInfo>> = _projects.asStateFlow()

    private val _models = MutableStateFlow<List<ModelOption>>(
        listOf(
            ModelOption("flash_lite", "Fast"),
            ModelOption("flash", "Balanced"),
            ModelOption("pro", "Pro"),
        )
    )
    val models: StateFlow<List<ModelOption>> = _models.asStateFlow()

    private val _selectedModelId = MutableStateFlow("flash")
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _activeProvider = MutableStateFlow("antigravity")
    val activeProvider: StateFlow<String> = _activeProvider.asStateFlow()

    private val _editorWorkspaces = MutableStateFlow<List<WorkspaceInfo>>(emptyList())
    val editorWorkspaces: StateFlow<List<WorkspaceInfo>> = _editorWorkspaces.asStateFlow()

    private val _claudeOutput = MutableStateFlow("")
    val claudeOutput: StateFlow<String> = _claudeOutput.asStateFlow()

    fun setActiveProvider(provider: String) {
        _activeProvider.value = provider
        val dev = _selectedDevice.value ?: return
        if (provider == "vscode" || provider == "cursor") {
            loadEditorWorkspaces(dev, provider)
        }
    }

    fun loadEditorWorkspaces(device: DeviceEntity, provider: String) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                _editorWorkspaces.value = api.listEditorWorkspaces(_relayUrl.value, device.id, provider)
            }.onFailure {
                _editorWorkspaces.value = emptyList()
                _statusBanner.value = "Could not load $provider workspaces: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun openWorkspaceOnHost(provider: String, folderPath: String) {
        val device = _selectedDevice.value ?: return
        viewModelScope.launch {
            runCatching {
                api.openEditorWorkspace(_relayUrl.value, device.id, provider, folderPath)
                _statusBanner.value = "Opened $folderPath in $provider"
            }.onFailure {
                _statusBanner.value = "Could not open workspace: ${it.message}"
            }
        }
    }

    fun sendClaudePrompt(prompt: String, inputMode: String, onReply: (String) -> Unit = {}) {
        val device = _selectedDevice.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val reply = api.runClaudePrompt(_relayUrl.value, device.id, prompt, inputMode)
                _claudeOutput.value = reply
                refreshHistory()
                if (reply.isNotBlank()) onReply(reply)
            }.onFailure {
                _statusBanner.value = "Claude Code error: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun setSelectedModel(modelId: String) {
        _selectedModelId.value = modelId
    }

    private val _pairingCode = MutableStateFlow<PairingCodeResult?>(null)
    val pairingCode: StateFlow<PairingCodeResult?> = _pairingCode.asStateFlow()

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _includeArchived = MutableStateFlow(false)
    val includeArchived: StateFlow<Boolean> = _includeArchived.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val devices: StateFlow<List<DeviceEntity>> = _activeEmail
        .flatMapLatest { email ->
            if (email.isBlank()) flowOf(emptyList()) else dao.observeDevices(email)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val conversations: StateFlow<List<ConversationEntity>> = _selectedDevice
        .flatMapLatest { dev ->
            if (dev == null) flowOf(emptyList()) else dao.observeConversations(dev.id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var presenceSocket: WebSocket? = null

    init {
        refreshAll()
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun reconnect() {
        refreshAll()
    }

    private suspend fun syncServerConfig(): Boolean {
        val current = _relayUrl.value
        val result = runCatching { api.fetchRemoteConfig(current) }
            .recoverCatching {
                if (current != AppPrefs.BOOTSTRAP_RELAY_URL) {
                    api.fetchRemoteConfig(AppPrefs.BOOTSTRAP_RELAY_URL).also {
                        prefs.relayUrl = AppPrefs.BOOTSTRAP_RELAY_URL
                        _relayUrl.value = AppPrefs.BOOTSTRAP_RELAY_URL
                    }
                } else {
                    throw it
                }
            }
        val cfg = result.getOrNull() ?: return false
        val newUrl = cfg.relayUrl.trimEnd('/')
        if (newUrl.startsWith("https://") && newUrl != _relayUrl.value) {
            prefs.relayUrl = newUrl
            _relayUrl.value = newUrl
        }
        if (cfg.announcement.isNotBlank()) {
            _statusBanner.value = cfg.announcement
        }
        return true
    }

    fun setOnlyRunningFilter(enabled: Boolean) {
        prefs.onlyRunningFilter = enabled
        _onlyRunning.value = enabled
    }

    fun setAutoSpeak(enabled: Boolean) {
        prefs.autoSpeakReplies = enabled
        _autoSpeak.value = enabled
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        prefs.keepScreenAwake = enabled
        _keepScreenAwake.value = enabled
    }

    fun setIncludeArchived(enabled: Boolean) {
        _includeArchived.value = enabled
        _selectedDevice.value?.let { loadConversations(it) }
    }

    fun addOrSwitchAccount(email: String, displayName: String? = null) {
        val clean = email.trim().lowercase()
        if (!clean.contains("@")) {
            _statusBanner.value = "Please enter a valid Google email address"
            return
        }
        val label = displayName?.takeIf { it.isNotBlank() } ?: clean.substringBefore("@")
        viewModelScope.launch {
            dao.upsertAccount(AccountEntity(email = clean, displayName = label))
            prefs.activeAccountEmail = clean
            _activeEmail.value = clean
            _selectedDevice.value = null
            _pairingCode.value = null
            runCatching { api.upsertAccount(_relayUrl.value, clean, label) }
                .onFailure { _statusBanner.value = "Saved locally; relay unreachable (${it.message})" }
            reconnectPresence()
            refreshDevices()
            refreshHistory()
        }
    }

    fun selectDevice(device: DeviceEntity?) {
        _selectedDevice.value = device
        _selectedConversation.value = null
        _chatMessages.value = emptyList()
        _projects.value = emptyList()
        if (device != null) {
            loadConversations(device)
            loadProjects(device)
            loadModels(device)
        }
    }

    fun loadModels(device: DeviceEntity) {
        viewModelScope.launch {
            runCatching {
                val remote = api.listModels(_relayUrl.value, device.id)
                if (remote.isNotEmpty()) {
                    _models.value = remote
                    if (remote.none { it.id == _selectedModelId.value }) {
                        _selectedModelId.value = remote.first().id
                    }
                }
            }
        }
    }

    fun sendMessageToConversation(
        conversation: ConversationEntity,
        text: String,
        inputMode: String,
        onNewAssistantReply: (String) -> Unit = {},
    ) {
        val device = _selectedDevice.value ?: return
        val clean = text.trim()
        if (clean.isBlank()) return
        val prevCount = _chatMessages.value.size
        // Optimistic UI update so the user's message shows immediately
        _chatMessages.value = _chatMessages.value + ChatMessage(role = "user", text = clean, createdAt = "")
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                api.sendMessage(
                    baseUrl = _relayUrl.value,
                    deviceId = device.id,
                    conversationId = conversation.id,
                    text = clean,
                    modelId = _selectedModelId.value,
                    inputMode = inputMode,
                )
                refreshHistory()
                // Poll transcript a few times to pick up Antigravity's reply automatically
                repeat(8) {
                    kotlinx.coroutines.delay(3000)
                    if (_selectedConversation.value?.id != conversation.id) return@launch
                    val updated = api.getConversationTranscript(
                        baseUrl = _relayUrl.value,
                        deviceId = device.id,
                        conversationId = conversation.id,
                        limit = 120,
                    )
                    if (updated.isNotEmpty()) {
                        _chatMessages.value = updated
                        val latest = updated.lastOrNull()
                        if (updated.size > prevCount + 1 && latest?.role == "assistant") {
                            onNewAssistantReply(latest.text)
                            return@launch
                        }
                    }
                }
            }.onFailure {
                _statusBanner.value = "Could not send message: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun loadProjects(device: DeviceEntity) {
        viewModelScope.launch {
            runCatching {
                _projects.value = api.listProjects(_relayUrl.value, device.id)
            }
        }
    }

    fun createNewProject(name: String, parentDir: String, initialPrompt: String) {
        val device = _selectedDevice.value ?: return
        val cleanName = name.trim()
        if (cleanName.isBlank()) {
            _statusBanner.value = "Enter a project name"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val created = api.createProjectFolder(_relayUrl.value, device.id, cleanName, parentDir)
                if (initialPrompt.isNotBlank()) {
                    val payload = JsonObject().apply {
                        addProperty("title", created.name)
                        addProperty("model", "flash")
                        add("tags", JsonArray().apply { add("project:${created.name}") })
                        add("prompt", JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", initialPrompt.trim()) })
                        })
                    }
                    api.callRpc(_relayUrl.value, device.id, "antigravity", "CreateConversation", payload)
                    loadConversations(device)
                }
                _statusBanner.value = buildString {
                    append("Created folder: ${created.folderPath}")
                    if (created.note.isNotBlank()) append(". ${created.note}")
                }
            }.onFailure {
                _statusBanner.value = "Could not create project folder: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun openConversation(conversation: ConversationEntity?) {
        _selectedConversation.value = conversation
        _chatMessages.value = emptyList()
        if (conversation != null) {
            refreshTranscript(conversation)
            _selectedDevice.value?.let { loadModels(it) }
        }
    }

    fun refreshTranscript(conversation: ConversationEntity, silent: Boolean = false) {
        val device = _selectedDevice.value ?: return
        viewModelScope.launch {
            if (!silent) _isBusy.value = true
            runCatching {
                val updated = api.getConversationTranscript(
                    baseUrl = _relayUrl.value,
                    deviceId = device.id,
                    conversationId = conversation.id,
                    limit = 120,
                )
                if (_selectedConversation.value?.id == conversation.id && updated != _chatMessages.value) {
                    _chatMessages.value = updated
                }
            }.onFailure {
                if (!silent) _statusBanner.value = "Could not load chat transcript: ${it.message}"
            }
            if (!silent) _isBusy.value = false
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _isBusy.value = true
            val reachable = syncServerConfig()
            if (!reachable) {
                _statusBanner.value = "Unable to reach service — showing cached data"
            } else {
                runCatching {
                    val remoteAccounts = api.fetchAccounts(_relayUrl.value)
                    if (remoteAccounts.isNotEmpty()) {
                        dao.upsertAccounts(remoteAccounts)
                        if (_activeEmail.value.isBlank()) {
                            val first = remoteAccounts.first().email
                            prefs.activeAccountEmail = first
                            _activeEmail.value = first
                        }
                    }
                }.onFailure {
                    _statusBanner.value = "Service temporarily unavailable — showing cached data"
                }
            }
            reconnectPresence()
            refreshDevices()
            refreshHistory()
            _isBusy.value = false
        }
    }

    fun refreshDevices() {
        val email = _activeEmail.value
        if (email.isBlank()) return
        viewModelScope.launch {
            runCatching {
                val remote = api.fetchDevices(_relayUrl.value, email)
                dao.clearDevicesForAccount(email)
                dao.upsertDevices(remote)
                _selectedDevice.value?.let { sel ->
                    _selectedDevice.value = remote.find { it.id == sel.id } ?: sel
                }
            }.onFailure {
                _statusBanner.value = "Could not refresh devices: ${it.message}"
            }
        }
    }

    fun generatePairingCode() {
        val email = _activeEmail.value
        if (email.isBlank()) {
            _statusBanner.value = "Add or pick a Google account first"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                _pairingCode.value = api.createPairingCode(_relayUrl.value, email)
            }.onFailure {
                _statusBanner.value = "Failed to generate pairing code: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun renameDevice(deviceId: String, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            runCatching {
                val updated = api.renameDevice(_relayUrl.value, deviceId, newName.trim())
                dao.upsertDevice(updated)
                if (_selectedDevice.value?.id == deviceId) {
                    _selectedDevice.value = updated
                }
            }.onFailure {
                _statusBanner.value = "Rename failed: ${it.message}"
            }
        }
    }

    fun deleteDevice(deviceId: String) {
        viewModelScope.launch {
            runCatching {
                api.deleteDevice(_relayUrl.value, deviceId)
                dao.deleteDevice(deviceId)
                if (_selectedDevice.value?.id == deviceId) _selectedDevice.value = null
            }.onFailure {
                _statusBanner.value = "Remove failed: ${it.message}"
            }
        }
    }

    fun loadConversations(device: DeviceEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val items = api.listConversations(_relayUrl.value, device.id, _includeArchived.value)
                dao.clearConversationsForDevice(device.id)
                dao.upsertConversations(items)
            }.onFailure {
                _statusBanner.value = "Could not load sessions: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun createConversation(
        title: String,
        prompt: String,
        model: String,
        inputMode: String,
        projectId: String = "",
        onCreatedSummary: (String) -> Unit = {},
    ) {
        val device = _selectedDevice.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            runCatching {
                val payload = JsonObject().apply {
                    if (title.isNotBlank()) addProperty("title", title.trim())
                    addProperty("model", model)
                    if (projectId.isNotBlank()) addProperty("projectId", projectId)
                    if (prompt.isNotBlank()) {
                        add("prompt", JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", prompt.trim()) })
                        })
                    }
                }
                val data = api.callRpc(
                    _relayUrl.value,
                    device.id,
                    "antigravity",
                    "CreateConversation",
                    payload,
                    inputMode = inputMode,
                )
                val conv = data.getAsJsonObject("conversation")?.let { api.parseConversation(device.id, it) }
                loadConversations(device)
                refreshHistory()
                conv?.let { onCreatedSummary("Started ${it.title} on ${device.displayName}") }
            }.onFailure {
                _statusBanner.value = "Create failed: ${it.message}"
            }
            _isBusy.value = false
        }
    }

    fun toggleConversationFlag(item: ConversationEntity, field: String, value: Boolean) {
        val device = _selectedDevice.value ?: return
        viewModelScope.launch {
            runCatching {
                val payload = JsonObject().apply {
                    addProperty("conversationId", item.id)
                    add("annotations", JsonObject().apply { addProperty(field, value) })
                }
                api.callRpc(_relayUrl.value, device.id, "antigravity", "UpdateConversation", payload)
                loadConversations(device)
            }.onFailure {
                _statusBanner.value = "Update failed: ${it.message}"
            }
        }
    }

    fun deleteConversation(item: ConversationEntity) {
        val device = _selectedDevice.value ?: return
        viewModelScope.launch {
            runCatching {
                val payload = JsonObject().apply { addProperty("conversationId", item.id) }
                api.callRpc(_relayUrl.value, device.id, "antigravity", "DeleteConversation", payload)
                dao.deleteConversation(item.id)
            }.onFailure {
                _statusBanner.value = "Delete failed: ${it.message}"
            }
        }
    }

    fun refreshHistory() {
        val email = _activeEmail.value
        if (email.isBlank()) return
        viewModelScope.launch {
            runCatching {
                _history.value = api.fetchHistory(_relayUrl.value, email)
            }
        }
    }

    private fun reconnectPresence() {
        presenceSocket?.cancel()
        presenceSocket = null
        val email = _activeEmail.value
        if (email.isBlank()) {
            _wsConnected.value = false
            return
        }
        presenceSocket = api.openPresenceSocket(
            baseUrl = _relayUrl.value,
            accountEmail = email,
            onSnapshot = { list ->
                viewModelScope.launch {
                    dao.clearDevicesForAccount(email)
                    dao.upsertDevices(list)
                }
            },
            onDeviceUpdate = { dev ->
                viewModelScope.launch {
                    dao.upsertDevice(dev)
                    if (_selectedDevice.value?.id == dev.id) {
                        _selectedDevice.value = dev
                    }
                }
            },
            onDeviceDeleted = { devId ->
                viewModelScope.launch {
                    dao.deleteDevice(devId)
                    if (_selectedDevice.value?.id == devId) _selectedDevice.value = null
                }
            },
            onConnectionChanged = { connected ->
                _wsConnected.value = connected
            },
        )
    }

    override fun onCleared() {
        presenceSocket?.cancel()
        super.onCleared()
    }
}
