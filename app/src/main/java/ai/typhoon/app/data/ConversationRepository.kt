package ai.typhoon.app.data

import ai.typhoon.app.core.model.ChatMessage
import ai.typhoon.app.core.model.Conversation
import ai.typhoon.app.core.model.Role
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.core.util.TimeProvider
import ai.typhoon.app.data.db.ConversationDao
import ai.typhoon.app.data.db.ConversationEntity
import ai.typhoon.app.data.db.MessageDao
import ai.typhoon.app.data.db.MessageEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Owns conversation + message persistence and turn ordering. */
@Singleton
class ConversationRepository @Inject constructor(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val time: TimeProvider,
) {
    fun observeConversations(): Flow<List<Conversation>> =
        conversationDao.observeAll().map { rows ->
            rows.map { Conversation(it.id, it.title, it.createdAt, it.updatedAt) }
        }

    fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        messageDao.observeForConversation(conversationId).map { rows -> rows.map { it.toModel() } }

    /** Returns the newest conversation, creating "New conversation" if none exists. */
    suspend fun currentOrCreate(): Conversation {
        conversationDao.latest()?.let { return it.toModel() }
        return create()
    }

    suspend fun create(title: String = "New conversation"): Conversation {
        val now = time.nowMillis()
        val id = conversationDao.insert(ConversationEntity(title = title, createdAt = now, updatedAt = now))
        return Conversation(id, title, now, now)
    }

    suspend fun addMessage(message: ChatMessage): ChatMessage {
        val row = message.copy(timestamp = if (message.timestamp == 0L) time.nowMillis() else message.timestamp)
        val id = messageDao.insert(
            MessageEntity(
                conversationId = row.conversationId,
                role = row.role.name.lowercase(),
                content = row.content,
                toolName = row.toolName,
                metadata = row.metadata,
                timestamp = row.timestamp,
                isError = row.isError,
            ),
        )
        conversationDao.touch(row.conversationId, row.timestamp)
        return row.copy(id = id)
    }

    /** Auto-title a fresh conversation from the user's first message. */
    suspend fun ensureTitle(conversationId: Long, firstUserMessage: String) {
        val conversation = conversationDao.byId(conversationId) ?: return
        if (conversation.title != "New conversation") return
        if (messageDao.count(conversationId) > 1) return
        val title = TextUtils.truncate(firstUserMessage.trim().replace('\n', ' '), 48)
            .ifBlank { "New conversation" }
        conversationDao.rename(conversationId, title, time.nowMillis())
    }

    /** Newest-first slice of the transcript used as model context. */
    suspend fun contextWindow(conversationId: Long, limit: Int = 16): List<ChatMessage> =
        messageDao.recentContext(conversationId, limit).map { it.toModel() }.reversed()

    suspend fun messages(conversationId: Long): List<ChatMessage> =
        messageDao.forConversation(conversationId).map { it.toModel() }

    suspend fun deleteConversation(conversationId: Long) = conversationDao.delete(conversationId)

    suspend fun deleteAll() {
        messageDao.deleteAll()
        conversationDao.deleteAll()
    }

    private fun ConversationEntity.toModel() = Conversation(id, title, createdAt, updatedAt)

    private fun MessageEntity.toModel() = ChatMessage(
        id = id,
        conversationId = conversationId,
        role = when (role.lowercase()) {
            "user" -> Role.USER
            "assistant" -> Role.ASSISTANT
            "tool" -> Role.TOOL
            else -> Role.SYSTEM
        },
        content = content,
        toolName = toolName,
        metadata = metadata,
        timestamp = timestamp,
        isError = isError,
    )
}
