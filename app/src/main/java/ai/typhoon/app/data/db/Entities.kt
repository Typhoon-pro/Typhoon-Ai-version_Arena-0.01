package ai.typhoon.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isArchived: Boolean = false,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId"), Index("timestamp")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    /** One of: user, assistant, tool, system. */
    val role: String,
    /** Stored encrypted at rest by SQLCipher; plain text in the DAO layer. */
    val content: String,
    val toolName: String? = null,
    val metadata: String? = null,
    val timestamp: Long,
    val isError: Boolean = false,
)

@Entity(tableName = "memories", indices = [Index("category"), Index("lastUsedAt")])
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val category: String,
    val source: String,
    val confidence: Float,
    val createdAt: Long,
    val lastUsedAt: Long,
)

@Entity(tableName = "notes", indices = [Index("updatedAt")])
data class NoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val tags: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(tableName = "reminders", indices = [Index("triggerAt")])
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val notes: String,
    val triggerAt: Long,
    val repeatRule: String,
    val isDone: Boolean = false,
    val createdAt: Long,
)

@Entity(tableName = "audit_log", indices = [Index("timestamp")])
data class AuditEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: String,
    val detail: String,
    val timestamp: Long,
)
