package ai.typhoon.app.data

import ai.typhoon.app.core.model.Note
import ai.typhoon.app.core.util.TimeProvider
import ai.typhoon.app.data.db.NoteDao
import ai.typhoon.app.data.db.NoteEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class NotesRepository @Inject constructor(
    private val dao: NoteDao,
    private val time: TimeProvider,
) {
    fun observeAll(): Flow<List<Note>> = dao.observeAll().map { rows -> rows.map { it.toModel() } }

    suspend fun add(title: String, body: String, tags: String = ""): Note {
        val now = time.nowMillis()
        val entity = NoteEntity(
            title = title.trim().take(120).ifBlank { "Untitled note" },
            body = body.trim(),
            tags = tags,
            createdAt = now,
            updatedAt = now,
        )
        val id = dao.insert(entity)
        return entity.copy(id = id).toModel()
    }

    suspend fun appendToLatest(text: String): Note? {
        val latest = dao.latest() ?: return null
        val separator = if (latest.body.isBlank()) "" else "\n"
        val updated = latest.copy(body = latest.body + separator + text.trim(), updatedAt = time.nowMillis())
        dao.update(updated)
        return updated.toModel()
    }

    suspend fun search(query: String): List<Note> = dao.search(query).map { it.toModel() }

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun eraseAll() = dao.deleteAll()

    private fun NoteEntity.toModel() = Note(id, title, body, tags, createdAt, updatedAt)
}
