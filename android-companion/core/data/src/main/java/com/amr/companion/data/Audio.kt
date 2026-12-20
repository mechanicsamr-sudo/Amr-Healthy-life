package com.amr.companion.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/** One run of Listening mode, from Start to Stop. */
@Entity(tableName = "listening_sessions")
data class ListeningSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    /** BCP-47 tag of the recognizer language, e.g. ar-EG. */
    val language: String,
    /** Which recognition path was used (see the voice module's LongFormRecognizer.Mode). */
    val engine: String = "",
    /** Why it stopped: user, schedule, limit, error, killed. */
    val endReason: String? = null,
    /** Total time recording was paused (phone calls). */
    val pausedMs: Long = 0,
)

/** Audio conversation status. */
object AudioStatus {
    const val OPEN = "open"            // still receiving speech
    const val CLOSED = "closed"        // ended, not summarised yet
    const val SUMMARISED = "summarised"
    const val SHORT = "short"          // too little text to summarise
    const val FAILED = "failed"        // summary request failed; can be retried
}

/**
 * Speech close together in time. A pause longer than the configured gap
 * starts a new audio conversation. Summarised by Claude when it ends.
 */
@Entity(
    tableName = "audio_conversations",
    foreignKeys = [ForeignKey(entity = ListeningSessionEntity::class, parentColumns = ["id"], childColumns = ["sessionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionId"), Index("startedAt")],
)
data class AudioConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val status: String = AudioStatus.OPEN,
    val title: String = "",
    val summary: String = "",
    val segmentCount: Int = 0,
    val wordCount: Int = 0,
    val failure: String = "",
    /** How many memory suggestions the summary produced. */
    val memoryAdded: Int = 0,
)

/** One recognised stretch of speech. Only text is stored; audio is never written anywhere. */
@Entity(
    tableName = "transcript_segments",
    foreignKeys = [ForeignKey(entity = AudioConversationEntity::class, parentColumns = ["id"], childColumns = ["conversationId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("conversationId"), Index("startedAt")],
)
data class TranscriptSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val text: String,
    val language: String,
    /** Recogniser confidence 0..1, or -1 when not given. */
    val confidence: Float = -1f,
    val searchText: String = "",
)

@Fts4(contentEntity = TranscriptSegmentEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "transcript_fts")
data class TranscriptFts(val searchText: String)

data class SegmentHit(val segment: TranscriptSegmentEntity, val conversationTitle: String)

@Dao
abstract class AudioDao {
    @Insert abstract suspend fun insertSession(s: ListeningSessionEntity): Long
    @Update abstract suspend fun updateSession(s: ListeningSessionEntity)
    @Query("SELECT * FROM listening_sessions WHERE id = :id") abstract suspend fun session(id: Long): ListeningSessionEntity?
    /** Sessions left open by a crash or a killed process. */
    @Query("SELECT * FROM listening_sessions WHERE endedAt IS NULL") abstract suspend fun openSessions(): List<ListeningSessionEntity>

    @Insert abstract suspend fun insertConversation(c: AudioConversationEntity): Long
    @Update abstract suspend fun updateConversation(c: AudioConversationEntity)
    @Query("SELECT * FROM audio_conversations WHERE id = :id") abstract suspend fun conversation(id: Long): AudioConversationEntity?
    @Query("SELECT * FROM audio_conversations WHERE status = 'open'") abstract suspend fun openConversations(): List<AudioConversationEntity>
    @Query("SELECT * FROM audio_conversations WHERE status IN ('closed','failed') ORDER BY startedAt") abstract suspend fun unsummarised(): List<AudioConversationEntity>
    @Query("SELECT * FROM audio_conversations ORDER BY startedAt DESC") abstract fun observeConversations(): Flow<List<AudioConversationEntity>>
    @Query("SELECT * FROM audio_conversations WHERE startedAt >= :from AND status = 'summarised' ORDER BY startedAt DESC LIMIT :limit")
    abstract suspend fun summarisedSince(from: Long, limit: Int): List<AudioConversationEntity>
    @Query("DELETE FROM audio_conversations WHERE id = :id") abstract suspend fun deleteConversation(id: Long)

    @Insert protected abstract suspend fun insertSegmentRaw(s: TranscriptSegmentEntity): Long
    suspend fun insertSegment(s: TranscriptSegmentEntity): Long = insertSegmentRaw(s.copy(searchText = SearchText.index(s.text)))
    @Query("SELECT * FROM transcript_segments WHERE conversationId = :cid ORDER BY startedAt") abstract suspend fun segments(cid: Long): List<TranscriptSegmentEntity>
    @Query("SELECT * FROM transcript_segments WHERE conversationId = :cid ORDER BY startedAt") abstract fun observeSegments(cid: Long): Flow<List<TranscriptSegmentEntity>>
    @Query("SELECT * FROM transcript_segments ORDER BY startedAt DESC LIMIT 1") abstract fun observeLastSegment(): Flow<TranscriptSegmentEntity?>

    @Query("""SELECT transcript_segments.* FROM transcript_segments JOIN transcript_fts ON transcript_segments.rowid = transcript_fts.rowid
              WHERE transcript_fts MATCH :match ORDER BY transcript_segments.startedAt DESC LIMIT 200""")
    abstract fun observeSearch(match: String): Flow<List<TranscriptSegmentEntity>>

    @Query("DELETE FROM listening_sessions") abstract suspend fun deleteAll()
    @Query("SELECT * FROM listening_sessions ORDER BY id") abstract suspend fun allSessions(): List<ListeningSessionEntity>
    @Query("SELECT * FROM audio_conversations ORDER BY id") abstract suspend fun allConversations(): List<AudioConversationEntity>
    @Query("SELECT * FROM transcript_segments ORDER BY id") abstract suspend fun allSegments(): List<TranscriptSegmentEntity>
}

/**
 * Transcripts are the most sensitive data in the app, so they are kept in
 * their own database encrypted with SQLCipher (AES-256). The 32-byte key is
 * random, created on first use and stored wrapped by the Android Keystore
 * (see SecretStore). Losing the key (e.g. after a device reset) makes the
 * transcripts unreadable; the main database is not affected.
 */
@Database(
    entities = [ListeningSessionEntity::class, AudioConversationEntity::class, TranscriptSegmentEntity::class, TranscriptFts::class],
    version = 1,
    exportSchema = true,
)
abstract class AudioDatabase : RoomDatabase() {
    abstract fun audio(): AudioDao

    companion object {
        const val FILE = "audio.db"

        fun create(context: Context, key: ByteArray): AudioDatabase {
            System.loadLibrary("sqlcipher")
            return Room.databaseBuilder(context, AudioDatabase::class.java, FILE)
                .openHelperFactory(SupportOpenHelperFactory(key))
                .build()
        }
    }
}
