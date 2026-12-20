package com.amr.companion.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * v1: conversations, messages (Phase 1-2).
 * v2: memories + full-text index, conversations.memoryCursor (Phase 3). Generated migration keeps all data.
 */
@Database(
    entities = [ConversationEntity::class, MessageEntity::class, MemoryEntity::class, MemoryFts::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class CompanionDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun memories(): MemoryDao

    companion object {
        fun create(context: Context): CompanionDatabase =
            Room.databaseBuilder(context, CompanionDatabase::class.java, "companion.db").build()
    }
}
