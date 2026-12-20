package com.remoteconnect.aiide.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AccountEntity::class, DeviceEntity::class, ConversationEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class RemoteConnectDb : RoomDatabase() {
    abstract fun dao(): RemoteConnectDao

    companion object {
        @Volatile
        private var instance: RemoteConnectDb? = null

        fun getInstance(context: Context): RemoteConnectDb {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    RemoteConnectDb::class.java,
                    "remote_connect_ai_ide.db",
                ).fallbackToDestructiveMigration().build().also { instance = it }
            }
        }
    }
}
