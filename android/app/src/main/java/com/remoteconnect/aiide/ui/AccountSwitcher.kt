package com.remoteconnect.aiide.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.remoteconnect.aiide.data.local.AccountEntity

private fun parseColorOrDefault(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(hex))
}.getOrDefault(BrandBlue)

@Composable
fun AccountAvatar(
    label: String,
    colorHex: String,
    sizeDp: Int = 34,
) {
    val initial = label.trim().firstOrNull()?.uppercase() ?: "?"
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(parseColorOrDefault(colorHex)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            color = Color.White,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun AccountSwitcherButton(
    accounts: List<AccountEntity>,
    activeEmail: String,
    onSwitchAccount: (String) -> Unit,
    onPickDeviceGoogleAccount: () -> Unit,
    onAddManualAccount: (String, String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    val active = accounts.find { it.email.equals(activeEmail, ignoreCase = true) }

    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, CardBorder, RoundedCornerShape(24.dp))
                .clickable { expanded = true }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (active != null) {
                AccountAvatar(label = active.displayName, colorHex = active.avatarColorHex, sizeDp = 28)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = active.displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge,
                )
            } else {
                Icon(Icons.Default.AccountCircle, contentDescription = "Accounts", tint = BrandBlue)
                Spacer(Modifier.width(4.dp))
                Text("Accounts", style = MaterialTheme.typography.labelLarge)
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.width(280.dp),
        ) {
            Text(
                text = "Switch Google Account",
                style = MaterialTheme.typography.labelMedium,
                color = StatusGray,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            HorizontalDivider()
            accounts.forEach { acc ->
                val isSelected = acc.email.equals(activeEmail, ignoreCase = true)
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                AccountAvatar(acc.displayName, acc.avatarColorHex, sizeDp = 32)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = acc.displayName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = acc.email,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = StatusGray,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (acc.onlineCount > 0) {
                                Surface(
                                    color = StatusGreenBg,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(
                                        text = "${acc.onlineCount} on",
                                        color = StatusGreen,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            if (isSelected) {
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.Default.Check, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    onClick = {
                        expanded = false
                        onSwitchAccount(acc.email)
                    },
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.AccountCircle, contentDescription = null, tint = BrandBlue) },
                text = { Text("Pick Google account on phone") },
                onClick = {
                    expanded = false
                    onPickDeviceGoogleAccount()
                },
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Add account by email") },
                onClick = {
                    expanded = false
                    showManualDialog = true
                },
            )
        }
    }

    if (showManualDialog) {
        var email by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text("Add Google Account") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Display name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddManualAccount(email, name)
                        showManualDialog = false
                    },
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) { Text("Cancel") }
            },
        )
    }
}
