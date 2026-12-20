package com.remoteconnect.aiide.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.remoteconnect.aiide.data.local.DeviceEntity
import com.remoteconnect.aiide.data.remote.WorkspaceInfo

@Composable
fun ProviderSwitcherBar(
    providers: List<String>,
    activeProvider: String,
    onSelectProvider: (String) -> Unit,
) {
    val ordered = remember(providers) {
        val base = listOf("antigravity", "claude", "vscode", "cursor")
        (base.filter { it in providers || it == "antigravity" } + providers.filter { it !in base }).distinct()
    }
    if (ordered.size <= 1) return
    Surface(color = Color.White, shadowElevation = 1.dp) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ordered, key = { it }) { id ->
                val label = when (id) {
                    "antigravity" -> "Antigravity"
                    "claude" -> "Claude Code"
                    "vscode" -> "VS Code"
                    "cursor" -> "Cursor"
                    else -> id.replaceFirstChar { it.uppercase() }
                }
                FilterChip(
                    selected = activeProvider == id,
                    onClick = { onSelectProvider(id) },
                    label = { Text(label) },
                )
            }
        }
    }
}

@Composable
fun ClaudeCodeView(
    device: DeviceEntity,
    output: String,
    isListening: Boolean,
    voiceDraft: String,
    onVoiceDraftConsumed: () -> Unit,
    onBack: () -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onSpeakText: (String) -> Unit,
    onSendPrompt: (String, String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }
    var lastInputMode by remember { mutableStateOf("text") }
    if (voiceDraft.isNotBlank()) {
        draft = voiceDraft
        lastInputMode = "voice"
        onVoiceDraftConsumed()
    }

    Column(modifier = Modifier.fillMaxSize()) {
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
                    Text("Claude Code • ${device.displayName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Headless CLI prompts (claude -p)", style = MaterialTheme.typography.bodySmall, color = StatusGray)
                }
                if (output.isNotBlank()) {
                    IconButton(onClick = { onSpeakText(output) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Read reply", tint = BrandBlue)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .padding(16.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Latest Claude Code output", style = MaterialTheme.typography.labelLarge, color = StatusGreen, fontWeight = FontWeight.SemiBold)
                        SelectionContainer {
                            Text(
                                text = output.ifBlank { "Type or speak a prompt below to run Claude Code on ${device.displayName}." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (output.isBlank()) StatusGray else Color(0xFF202124),
                            )
                        }
                    }
                }
            }
        }

        Surface(color = Color.White, shadowElevation = 6.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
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
                    Icon(if (isListening) Icons.Default.MicOff else Icons.Default.Mic, contentDescription = "Voice")
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        lastInputMode = "text"
                    },
                    placeholder = { Text("Ask Claude Code...") },
                    modifier = Modifier.weight(1f),
                    maxLines = 3,
                    shape = RoundedCornerShape(24.dp),
                )
                IconButton(
                    enabled = device.online && draft.isNotBlank(),
                    onClick = {
                        val text = draft.trim()
                        draft = ""
                        onSendPrompt(text, lastInputMode)
                        lastInputMode = "text"
                    },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = BrandBlue,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }
}

@Composable
fun EditorWorkspacesView(
    device: DeviceEntity,
    provider: String,
    workspaces: List<WorkspaceInfo>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenWorkspace: (String) -> Unit,
) {
    val label = if (provider == "cursor") "Cursor" else "VS Code"
    Column(modifier = Modifier.fillMaxSize()) {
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
                    Text("$label • ${device.displayName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Recent workspaces on host", style = MaterialTheme.typography.bodySmall, color = StatusGray)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = StatusGray)
                }
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (workspaces.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, CardBorder),
                    ) {
                        Text(
                            text = "No recent $label workspaces found on ${device.displayName}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusGray,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            } else {
                items(workspaces, key = { it.folderPath }) { ws ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, CardBorder),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ws.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(ws.folderPath, style = MaterialTheme.typography.bodySmall, color = StatusGray)
                            }
                            Button(onClick = { onOpenWorkspace(ws.folderPath) }, enabled = device.online) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                                Spacer(Modifier.height(0.dp))
                                Text(" Open")
                            }
                        }
                    }
                }
            }
        }
    }
}
