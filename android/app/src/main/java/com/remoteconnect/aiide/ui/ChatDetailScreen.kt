package com.remoteconnect.aiide.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.remoteconnect.aiide.data.local.ConversationEntity
import com.remoteconnect.aiide.data.remote.ChatMessage
import com.remoteconnect.aiide.data.remote.ModelOption
import kotlinx.coroutines.delay

@Composable
fun ChatDetailScreen(
    conversation: ConversationEntity,
    messages: List<ChatMessage>,
    models: List<ModelOption>,
    selectedModelId: String,
    online: Boolean,
    isListening: Boolean,
    voiceDraft: String,
    autoSpeak: Boolean,
    onVoiceDraftConsumed: () -> Unit,
    onSelectModel: (String) -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onSendMessage: (text: String, inputMode: String) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onSilentPoll: () -> Unit,
    onSpeakText: (String) -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var lastInputMode by remember { mutableStateOf("text") }
    var showModelMenu by remember { mutableStateOf(false) }

    if (voiceDraft.isNotBlank()) {
        draft = voiceDraft
        lastInputMode = "voice"
        onVoiceDraftConsumed()
    }

    // Live auto-refresh while chat screen is open so progress updates stream in automatically
    LaunchedEffect(conversation.id, online) {
        if (!online) return@LaunchedEffect
        while (true) {
            delay(3000)
            onSilentPoll()
        }
    }

    // Auto-scroll only when the user is already near the bottom (don't fight reading/selecting!)
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val nearBottom = messages.size <= 3 || lastVisible >= messages.size - 3
            if (nearBottom) {
                listState.scrollToItem(messages.lastIndex)
            }
        }
    }

    val stateLabel = when (conversation.runState) {
        "RUN_STATE_RUNNING" -> "Running"
        "RUN_STATE_CANCELLING" -> "Cancelling"
        else -> "Idle"
    }
    val projectLabel = conversation.projectName.ifBlank {
        if (conversation.projectId.isNotBlank()) "Project ${conversation.projectId.take(6)}" else "General"
    }
    val activeModelLabel = models.find { it.id == selectedModelId }?.label ?: "Model"

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = Color.White, shadowElevation = 1.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = conversation.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$projectLabel • $stateLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (conversation.runState == "RUN_STATE_RUNNING") StatusGreen else StatusGray,
                    )
                }
                val latestAssistant = messages.lastOrNull { it.role == "assistant" }?.text
                if (!latestAssistant.isNullOrBlank()) {
                    IconButton(onClick = { onSpeakText(latestAssistant) }) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Read latest reply", tint = BrandBlue)
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh chat", tint = StatusGray)
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Spacer(Modifier.height(6.dp)) }

            if (messages.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        border = BorderStroke(1.dp, CardBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Conversation summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = conversation.summary.ifBlank { "No transcript messages found for this session yet." },
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusGray,
                            )
                        }
                    }
                }
            } else {
                items(messages) { msg ->
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
                    ) {
                        Card(
                            modifier = Modifier.widthIn(max = 310.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isUser) Color(0xFFE8F0FE) else Color.White,
                            ),
                            border = BorderStroke(
                                1.dp,
                                if (isUser) Color(0xFFD2E3FC) else CardBorder,
                            ),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (isUser) "You" else "Antigravity",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isUser) BrandBlue else StatusGreen,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        IconButton(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Message", msg.text))
                                                Toast.makeText(context, "Copied message", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.size(24.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.ContentCopy,
                                                contentDescription = "Copy message",
                                                tint = StatusGray,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                        if (!isUser) {
                                            IconButton(
                                                onClick = { onSpeakText(msg.text) },
                                                modifier = Modifier.size(24.dp),
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.VolumeUp,
                                                    contentDescription = "Read aloud",
                                                    tint = BrandBlue,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                SelectionContainer {
                                    Text(
                                        text = msg.text,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFF202124),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(10.dp)) }
        }

        // Bottom Voice + Model Selector + Reply Composer Bar
        Surface(color = Color.White, shadowElevation = 6.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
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
                    FilterChip(
                        selected = autoSpeak,
                        onClick = { onToggleAutoSpeak(!autoSpeak) },
                        label = { Text(if (isListening) "Listening..." else if (autoSpeak) "Voice reply ON" else "Voice reply OFF") },
                    )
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
                            contentDescription = if (isListening) "Stop voice input" else "Speak message",
                        )
                    }

                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            draft = it
                            lastInputMode = "text"
                        },
                        placeholder = { Text("Reply or speak...") },
                        modifier = Modifier.weight(1f),
                        maxLines = 3,
                        shape = RoundedCornerShape(24.dp),
                    )

                    IconButton(
                        enabled = online && draft.isNotBlank(),
                        onClick = {
                            val text = draft.trim()
                            draft = ""
                            onSendMessage(text, lastInputMode)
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
}
