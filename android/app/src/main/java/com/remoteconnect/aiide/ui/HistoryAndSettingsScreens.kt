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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import com.remoteconnect.aiide.data.remote.HistoryEntry

@Composable
fun HistoryScreen(
    history: List<HistoryEntry>,
    onRefresh: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Recent activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = StatusGray)
                }
            }
        }
        if (history.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, CardBorder),
                ) {
                    Text(
                        text = "No commands recorded yet. Prompts sent by text or voice appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusGray,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(history, key = { it.id }) { entry ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (entry.inputMode == "voice") {
                                    Icon(Icons.Default.Mic, contentDescription = "Voice", tint = BrandBlue, modifier = Modifier.size(16.dp))
                                }
                                Text(entry.method, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            }
                            Surface(
                                color = if (entry.ok) StatusGreenBg else Color(0xFFFCE8E6),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(
                                    text = if (entry.ok) "OK" else "Failed",
                                    color = if (entry.ok) StatusGreen else Color(0xFFC5221F),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (!entry.promptText.isNullOrBlank()) {
                            Text(entry.promptText, style = MaterialTheme.typography.bodyMedium)
                        }
                        if (!entry.summary.isNullOrBlank()) {
                            Text(entry.summary, style = MaterialTheme.typography.bodySmall, color = StatusGray)
                        }
                        Text(
                            text = "${entry.provider} • ${entry.createdAt}",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusGray,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun SettingsScreen(
    wsConnected: Boolean,
    autoSpeak: Boolean,
    keepScreenAwake: Boolean,
    onReconnect: () -> Unit,
    onToggleAutoSpeak: (Boolean) -> Unit,
    onToggleKeepScreenAwake: (Boolean) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, CardBorder),
            shape = RoundedCornerShape(12.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Connection", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (wsConnected) "Status: Connected" else "Status: Disconnected (showing cached data)",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (wsConnected) StatusGreen else StatusGray,
                )
                Text(
                    text = "Server routing is managed automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StatusGray,
                )
                Button(onClick = onReconnect) {
                    Text("Reconnect")
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, CardBorder),
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Voice auto-read", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Automatically speak confirmation after creating a task on a remote PC.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusGray,
                    )
                }
                Switch(checked = autoSpeak, onCheckedChange = onToggleAutoSpeak)
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, CardBorder),
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Keep screen awake", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Prevent the display from turning off and keep the phone awake while this app is open.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusGray,
                    )
                }
                Switch(checked = keepScreenAwake, onCheckedChange = onToggleKeepScreenAwake)
            }
        }
    }
}
