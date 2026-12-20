package com.remoteconnect.aiide.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RemoteConnectDao {
    @Query("SELECT * FROM accounts ORDER BY lastUsedAt DESC")
    fun observeAccounts(): Flow<List<AccountEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: AccountEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccounts(accounts: List<AccountEntity>)

    @Query("DELETE FROM accounts WHERE email = :email")
    suspend fun deleteAccount(email: String)

    @Query("SELECT * FROM devices WHERE accountEmail = :email ORDER BY online DESC, displayName ASC")
    fun observeDevices(email: String): Flow<List<DeviceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevices(devices: List<DeviceEntity>)

    @Query("DELETE FROM devices WHERE accountEmail = :email")
    suspend fun clearDevicesForAccount(email: String)

    @Query("DELETE FROM devices WHERE id = :deviceId")
    suspend fun deleteDevice(deviceId: String)

    @Query("SELECT * FROM conversations WHERE deviceId = :deviceId ORDER BY pinned DESC, updateTime DESC")
    fun observeConversations(deviceId: String): Flow<List<ConversationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversations(items: List<ConversationEntity>)

    @Query("DELETE FROM conversations WHERE deviceId = :deviceId")
    suspend fun clearConversationsForDevice(deviceId: String)

    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteConversation(conversationId: String)
}
