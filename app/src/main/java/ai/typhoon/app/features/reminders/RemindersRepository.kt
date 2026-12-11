package ai.typhoon.app.features.reminders

import ai.typhoon.app.core.model.Reminder
import ai.typhoon.app.core.model.RepeatRule
import ai.typhoon.app.core.util.TimeProvider
import ai.typhoon.app.data.db.ReminderDao
import ai.typhoon.app.data.db.ReminderEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class RemindersRepository @Inject constructor(
    private val dao: ReminderDao,
    private val time: TimeProvider,
) {
    fun observeUpcoming(): Flow<List<Reminder>> =
        dao.observeUpcoming().map { rows -> rows.map { it.toModel() } }

    suspend fun insert(reminder: Reminder): Long = dao.insert(
        ReminderEntity(
            title = reminder.title,
            notes = reminder.notes,
            triggerAt = reminder.triggerAt,
            repeatRule = reminder.repeatRule.name,
            isDone = reminder.isDone,
            createdAt = if (reminder.createdAt == 0L) time.nowMillis() else reminder.createdAt,
        ),
    )

    suspend fun byId(id: Long): Reminder? = dao.byId(id)?.toModel()

    suspend fun dueNow(): List<Reminder> = dao.dueBy(time.nowMillis()).map { it.toModel() }

    suspend fun complete(id: Long) = dao.setDone(id, true)

    suspend fun reschedule(id: Long, nextTrigger: Long) = dao.reschedule(id, nextTrigger)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun eraseAll() = dao.deleteAll()

    private fun ReminderEntity.toModel() = Reminder(
        id = id,
        title = title,
        notes = notes,
        triggerAt = triggerAt,
        repeatRule = runCatching { RepeatRule.valueOf(repeatRule.uppercase()) }.getOrDefault(RepeatRule.NONE),
        isDone = isDone,
        createdAt = createdAt,
    )
}
