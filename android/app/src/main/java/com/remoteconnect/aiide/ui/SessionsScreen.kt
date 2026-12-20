package com.remoteconnect.aiide.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.remoteconnect.aiide.data.local.ConversationEntity
import com.remoteconnect.aiide.data.local.DeviceEntity
import com.remoteconnect.aiide.data.remote.ModelOption
import com.remoteconnect.aiide.data.remote.ProjectInfo
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class GroupByMode(val label: String) {
    NONE("None"),
    PROJECT("Project"),
    STATUS("Status"),
    DATE("Date"),
}

private fun dateBucket(iso: String): String = runCatching {
    val d = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
    val today = LocalDate.now()
    when {
        d == today -> "Today"
        d == today.minusDays(1) -> "Yesterday"
        d.isAfter(today.minusDays(7)) -> "This week"
        else -> "Older"
    }
}.getOrDefault("Older")

@Composable
fun SessionsScreen(
    device: DeviceEntity,
    conversations: List<ConversationEntity>,
    projects: List<ProjectInfo>,
    models: List<ModelOption>,
    selectedModelId: String,
    onSelectModel: (String) -> Unit,
    includeArchived: Boolean,
    isListening: Boolean,
    voiceDraft: String,
    onVoiceDraftConsumed: () -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggleArchived: (Boolean) -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onSpeakText: (String) -> Unit,
    onOpenConversation: (ConversationEntity) -> Unit,
    onCreateConversation: (title: String, prompt: String, model: String, inputMode: String, projectId: String) -> Unit,
    onCreateNewProject: (name: String, parentDir: String, initialPrompt: String) -> Unit,
    onToggleFlag: (ConversationEntity, String, Boolean) -> Unit,
    onDeleteConversation: (ConversationEntity) -> Unit,
) {
    var prompt by remember { mutableStateOf("") }
    var lastInputMode by remember { mutableStateOf("text") }
    var showModelMenu by remember { mutableStateOf(false) }
    var selectedProject by remember(device.id) { mutableStateOf("") }
    var groupBy by remember { mutableStateOf(GroupByMode.PROJECT) }
    var showGroupMenu by remember { mutableStateOf(false) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    val activeModelLabel = models.find { it.id == selectedModelId }?.label ?: "Select model"

    val projectGroups = remember(conversations) {
        conversations
            .groupBy { it.projectId }
            .entries
            .filter { it.key.isNotBlank() }
            .sortedByDescending { it.value.size }
    }
    val visibleConversations = remember(conversations, selectedProject) {
        if (selectedProject.isBlank()) conversations
        else conversations.filter { it.projectId == selectedProject }
    }

    val groupedSections: List<Pair<String, List<ConversationEntity>>> = remember(visibleConversations, groupBy) {
        when (groupBy) {
            GroupByMode.NONE -> listOf("" to visibleConversations)
            GroupByMode.PROJECT -> visibleConversations
                .groupBy { it.projectName.ifBlank { if (it.projectId.isNotBlank()) "Project ${it.projectId.take(6)}" else "General" } }
                .entries
                .sortedByDescending { it.value.size }
                .map { it.key to it.value }
            GroupByMode.STATUS -> {
                val order = listOf("Running", "Cancelling", "Idle")
                visibleConversations
                    .groupBy {
                        when (it.runState) {
                            "RUN_STATE_RUNNING" -> "Running"
                            "RUN_STATE_CANCELLING" -> "Cancelling"
                            else -> "Idle"
                        }
                    }
                    .entries
                    .sortedBy { order.indexOf(it.key).let { idx -> if (idx == -1) 99 else idx } }
                    .map { it.key to it.value }
            }
            GroupByMode.DATE -> {
                val order = listOf("Today", "Yesterday", "This week", "Older")
                visibleConversations
                    .groupBy { dateBucket(it.updateTime) }
                    .entries
                    .sortedBy { order.indexOf(it.key).let { idx -> if (idx == -1) 99 else idx } }
                    .map { it.key to it.value }
            }
        }
    }

    if (voiceDraft.isNotBlank()) {
        prompt = voiceDraft
        lastInputMode = "voice"
        onVoiceDraftConsumed()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Session header
        Surface(color = Color.White, shadowElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(device.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (device.online) "Online • Group: ${groupBy.label}" else "Offline (cached)",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (device.online && device.antigravityRunning) StatusGreen else StatusGray,
                    )
                }
                IconButton(onClick = { showNewProjectDialog = true }) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "New project", tint = BrandBlue)
                }
                Box {
                    IconButton(onClick = { showGroupMenu = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Group by", tint = StatusGray)
                    }
                    DropdownMenu(
                        expanded = showGroupMenu,
                        onDismissRequest = { showGroupMenu = false },
                    ) {
                        Text(
                            text = "Group by",
                            style = MaterialTheme.typography.labelMedium,
                            color = StatusGray,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        GroupByMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = mode.label,
                                        fontWeight = if (mode == groupBy) FontWeight.Bold else FontWeight.Normal,
                                        color = if (mode == groupBy) BrandBlue else Color(0xFF202124),
                                    )
                                },
                                onClick = {
                                    groupBy = mode
                                    showGroupMenu = false
                                },
                            )
                        }
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = StatusGray)
                }
            }
        }

        // Filter bar: All + Projects + Archived + Add project
        Surface(color = Color.White) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        selected = selectedProject.isBlank(),
                        onClick = { selectedProject = "" },
                        label = { Text("All (${conversations.size})") },
                    )
                }
                items(projectGroups, key = { it.key }) { (projId, groupItems) ->
                    val displayName = groupItems.firstNotNullOfOrNull { it.projectName.takeIf { n -> n.isNotBlank() } }
                        ?: "Project ${projId.take(6)}"
                    FilterChip(
                        selected = selectedProject == projId,
                        onClick = { selectedProject = if (selectedProject == projId) "" else projId },
                        label = { Text("$displayName (${groupItems.size})") },
                    )
                }
                item {
                    FilterChip(
                        selected = includeArchived,
                        onClick = { onToggleArchived(!includeArchived) },
                        label = { Text("Archived") },
                    )
                }
            }
        }

        // Grouped conversation list
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            if (visibleConversations.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, CardBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("No sessions yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Type or tap the mic below to launch a new Antigravity conversation on ${device.displayName}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusGray,
                            )
                        }
                    }
                }
            } else {
                groupedSections.forEach { (header, sectionItems) ->
                    if (header.isNotBlank()) {
                        item(key = "hdr_$header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = header,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusGray,
                                )
                                Text(
                                    text = "${sectionItems.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusGray,
                                )
                            }
                        }
                    }
                    items(sectionItems, key = { it.id }) { item ->
                        ConversationCard(
                            item = item,
                            onOpen = { onOpenConversation(item) },
                            onSpeak = {
                                val stateWord = item.runState.removePrefix("RUN_STATE_").lowercase()
                                onSpeakText("${item.title}. Status: $stateWord. ${item.summary}")
                            },
                            onTogglePin = { onToggleFlag(item, "pinned", !item.pinned) },
                            onToggleStar = { onToggleFlag(item, "starred", !item.starred) },
                            onToggleArchive = { onToggleFlag(item, "archived", !item.archived) },
                            onDelete = { onDeleteConversation(item) },
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }

        // Composer bar with model chips + voice mic
        Surface(color = Color.White, shadowElevation = 6.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        FilterChip(
                            selected = true,
                            onClick = { showModelMenu = true },
                            label = {
                                Text(
                                    text = activeModelLabel,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = {
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                        )
                        DropdownMenu(
                            expanded = showModelMenu,
                            onDismissRequest = { showModelMenu = false },
                            modifier = Modifier.width(260.dp),
                        ) {
                            models.forEach { m ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = m.label,
                                            fontWeight = if (m.id == selectedModelId) FontWeight.Bold else FontWeight.Normal,
                                            color = if (m.id == selectedModelId) BrandBlue else Color(0xFF202124),
                                        )
                                    },
                                    onClick = {
                                        onSelectModel(m.id)
                                        showModelMenu = false
                                    },
                                )
                            }
                        }
                    }
                    if (isListening) {
                        Text("Listening...", style = MaterialTheme.typography.labelMedium, color = BrandBlue)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = { if (isListening) onStopVoice() else onStartVoice() },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (isListening) Color(0xFFFCE8E6) else StatusGrayBg,
                            contentColor = if (isListening) Color(0xFFC5221F) else BrandBlue,
                        ),
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = if (isListening) "Stop voice input" else "Speak prompt",
                        )
                    }

                    OutlinedTextField(
                        value = prompt,
                        onValueChange = {
                            prompt = it
                            lastInputMode = "text"
                        },
                        placeholder = { Text("Ask or speak a task...") },
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        shape = RoundedCornerShape(24.dp),
                    )

                    IconButton(
                        enabled = device.online && prompt.isNotBlank(),
                        onClick = {
                            val text = prompt.trim()
                            prompt = ""
                            onCreateConversation("", text, selectedModelId, lastInputMode, selectedProject)
                            lastInputMode = "text"
                        },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = BrandBlue,
                            contentColor = Color.White,
                            disabledContainerColor = StatusGrayBg,
                            disabledContentColor = StatusGray,
                        ),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                    }
                }
            }
        }
    }

    if (showNewProjectDialog) {
        val defaultParent = remember(projects) {
            projects.firstOrNull { it.folderPath.isNotBlank() }?.folderPath?.let { path ->
                val idx = maxOf(path.lastIndexOf('/'), path.lastIndexOf('\\'))
                if (idx > 0) path.substring(0, idx) else ""
            }.orEmpty()
        }
        var projName by remember { mutableStateOf("") }
        var parentDir by remember(defaultParent) { mutableStateOf(defaultParent) }
        var firstPrompt by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            title = { Text("Add new project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = projName,
                        onValueChange = { projName = it },
                        label = { Text("Project name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = parentDir,
                        onValueChange = { parentDir = it },
                        label = { Text("Host parent folder (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = firstPrompt,
                        onValueChange = { firstPrompt = it },
                        label = { Text("First task / prompt (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Creates the project folder on ${device.displayName} and optionally starts its first chat. Note: Antigravity blocks external CreateProject API calls (HTTP 403), so open the folder once in Antigravity on the PC to pin it to the desktop sidebar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusGray,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = device.online && projName.isNotBlank(),
                    onClick = {
                        onCreateNewProject(projName, parentDir, firstPrompt)
                        showNewProjectDialog = false
                    },
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewProjectDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ConversationCard(
    item: ConversationEntity,
    onOpen: () -> Unit,
    onSpeak: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleStar: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit,
) {
    val (bg, fg, label) = when (item.runState) {
        "RUN_STATE_RUNNING" -> Triple(StatusGreenBg, StatusGreen, "Running")
        "RUN_STATE_CANCELLING" -> Triple(StatusAmberBg, StatusAmber, "Cancelling")
        else -> Triple(StatusGrayBg, StatusGray, "Idle")
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, CardBorder),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Surface(color = bg, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        text = label,
                        color = fg,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            if (item.summary.isNotBlank()) {
                Text(
                    text = item.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusGray,
                )
            }

            if (item.projectId.isNotBlank() || item.projectName.isNotBlank()) {
                val badgeText = item.projectName.ifBlank { "Project ${item.projectId.take(6)}" }
                Surface(color = StatusGrayBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusGray,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onSpeak, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Read aloud", tint = BrandBlue, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onTogglePin, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Default.PushPin,
                        contentDescription = "Pin",
                        tint = if (item.pinned) BrandBlue else StatusGray,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onToggleStar, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (item.starred) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Star",
                        tint = if (item.starred) Color(0xFFF4B400) else StatusGray,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onToggleArchive, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (item.archived) Icons.Default.Unarchive else Icons.Default.Archive,
                        contentDescription = "Archive",
                        tint = StatusGray,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = StatusGray, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
