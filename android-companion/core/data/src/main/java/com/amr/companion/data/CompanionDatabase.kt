package com.amr.companion.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [ConversationEntity::class, MessageEntity::class], version = 1, exportSchema = false)
abstract class CompanionDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao

    companion object {
        fun create(context: Context): CompanionDatabase =
            Room.databaseBuilder(context, CompanionDatabase::class.java, "companion.db").build()
    }
}
