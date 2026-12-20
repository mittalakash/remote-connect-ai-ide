package com.remoteconnect.aiide.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LaptopMac
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.remoteconnect.aiide.data.local.DeviceEntity
import com.remoteconnect.aiide.data.remote.PairingCodeResult

@Composable
fun DevicesScreen(
    activeEmail: String,
    devices: List<DeviceEntity>,
    onlyRunning: Boolean,
    pairingCode: PairingCodeResult?,
    onToggleOnlyRunning: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onSelectDevice: (DeviceEntity) -> Unit,
    onRenameDevice: (String, String) -> Unit,
    onDeleteDevice: (String) -> Unit,
    onGeneratePairingCode: () -> Unit,
    onPickAccount: () -> Unit,
) {
    val context = LocalContext.current
    val visibleDevices = if (onlyRunning) {
        devices.filter { it.online && it.antigravityRunning }
    } else {
        devices
    }

    var renameTarget by remember { mutableStateOf<DeviceEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<DeviceEntity?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item { Spacer(Modifier.height(4.dp)) }

        if (activeEmail.isBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Default.Computer, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(48.dp))
                        Text("Select a Google Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Choose any Google account added on your phone to list its online PCs and running AI IDEs.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StatusGray,
                        )
                        Button(onClick = onPickAccount) {
                            Text("Choose Google Account")
                        }
                    }
                }
            }
        } else {
            // Main Chrome Remote Desktop-style "Remote Devices" Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Remote devices", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(activeEmail, style = MaterialTheme.typography.bodySmall, color = StatusGray)
                            }
                            IconButton(onClick = onRefresh) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = StatusGray)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "Only show PCs with Antigravity running",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusGray,
                            )
                            Switch(checked = onlyRunning, onCheckedChange = onToggleOnlyRunning)
                        }

                        HorizontalDivider(modifier = Modifier.padding(top = 6.dp))

                        if (visibleDevices.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = if (onlyRunning) "No online PCs currently running Antigravity" else "No computers paired yet",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "Use the setup card below to pair your PC or MacBook.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusGray,
                                )
                            }
                        } else {
                            visibleDevices.forEachIndexed { idx, device ->
                                DeviceRowItem(
                                    device = device,
                                    onClick = { onSelectDevice(device) },
                                    onRename = { renameTarget = device },
                                    onDelete = { deleteTarget = device },
                                )
                                if (idx < visibleDevices.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(start = 64.dp))
                                }
                            }
                        }
                    }
                }
            }

            // "Set up another computer" Card (mirrors Chrome Remote Desktop)
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    border = BorderStroke(1.dp, CardBorder),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AddCircleOutline, contentDescription = null, tint = BrandBlue)
                            Spacer(Modifier.width(8.dp))
                            Text("Set up another computer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "Generate a 6-digit pairing code and run the lightweight Host Agent on your Windows PC or MacBook.",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusGray,
                        )
                        if (pairingCode == null) {
                            OutlinedButton(onClick = onGeneratePairingCode) {
                                Text("Generate Pairing Code")
                            }
                        } else {
                            Surface(
                                color = StatusGrayBg,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = pairingCode.code,
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = BrandBlue,
                                        )
                                        TextButton(onClick = {
                                            copyToClipboard(context, "Pairing code", pairingCode.code)
                                        }) {
                                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Copy code")
                                        }
                                    }
                                    Text(
                                        text = "Enter this code in the Remote Connect Host Agent on your PC or MacBook. Expires in 10 minutes.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusGray,
                                    )
                                }
                            }
                            TextButton(onClick = onGeneratePairingCode) {
                                Text("Generate new code")
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.displayName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename device") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameDevice(target.id, text)
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Remove ${target.displayName}?") },
            text = { Text("This revokes its pairing token from the relay. You can re-pair it anytime.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteDevice(target.id)
                    deleteTarget = null
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeviceRowItem(
    device: DeviceEntity,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val isMac = device.osPlatform.contains("darwin", ignoreCase = true) || device.osPlatform.contains("mac", ignoreCase = true)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (isMac) Icons.Default.LaptopMac else Icons.Default.Computer,
                contentDescription = null,
                tint = if (device.online) BrandBlue else StatusGray,
                modifier = Modifier.size(30.dp),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(if (device.online) StatusGreen else Color(0xFF9AA0A6)),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = device.displayName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = buildString {
                    append(if (device.online) "Online" else "Offline")
                    append(" • ")
                    append(device.hostname)
                    if (device.online && device.antigravityRunning) {
                        append(" • ${device.activeCount} active / ${device.totalCount} total")
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = StatusGray,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                device.providers.forEach { p ->
                    val highlighted = p == "antigravity" && device.online && device.antigravityRunning
                    Surface(
                        color = if (highlighted) StatusGreenBg else StatusGrayBg,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = p.replaceFirstChar { it.uppercase() },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (highlighted) StatusGreen else StatusGray,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        IconButton(onClick = onRename, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.Edit, contentDescription = "Rename", tint = StatusGray, modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = StatusGray, modifier = Modifier.size(18.dp))
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
