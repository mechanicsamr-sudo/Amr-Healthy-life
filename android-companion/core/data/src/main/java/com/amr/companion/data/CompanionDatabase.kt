package com.amr.companion.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * v1: conversations, messages (Phase 1-2).
 * v2: memories + full-text index, conversations.memoryCursor (Phase 3). Generated migration keeps all data.
 * v3: tasks (Phase 5), memories.owner. Generated migration keeps all data.
 *
 * Transcripts from Listening mode are in a separate, encrypted database ([AudioDatabase]).
 */
@Database(
    entities = [ConversationEntity::class, MessageEntity::class, MemoryEntity::class, MemoryFts::class, TaskEntity::class],
    version = 3,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class CompanionDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun memories(): MemoryDao
    abstract fun tasks(): TaskDao

    companion object {
        fun create(context: Context): CompanionDatabase =
            Room.databaseBuilder(context, CompanionDatabase::class.java, "companion.db").build()
    }
}
