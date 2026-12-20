package com.remoteconnect.aiide.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val email: String,
    val displayName: String,
    val avatarColorHex: String = "#1A73E8",
    val deviceCount: Int = 0,
    val onlineCount: Int = 0,
    val lastUsedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "devices")
data class DeviceEntity(
    @PrimaryKey val id: String,
    val accountEmail: String,
    val hostname: String,
    val displayName: String,
    val osPlatform: String,
    val online: Boolean,
    val antigravityRunning: Boolean,
    val activeCount: Int,
    val totalCount: Int,
    val providersCsv: String,
    val lastSeenAt: String,
) {
    val providers: List<String>
        get() = providersCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val deviceId: String,
    val projectId: String = "",
    val projectName: String = "",
    val title: String,
    val summary: String,
    val runState: String,
    val pinned: Boolean,
    val starred: Boolean,
    val archived: Boolean,
    val updateTime: String,
)
