package me.rerere.rikkahub.data.repository

import kotlinx.coroutines.flow.Flow
import me.rerere.rikkahub.data.db.dao.RecurringTaskDAO
import me.rerere.rikkahub.data.db.entity.RecurringTaskEntity

class RecurringTaskRepository(
    private val dao: RecurringTaskDAO,
) {
    fun getAllFlow(): Flow<List<RecurringTaskEntity>> = dao.getAllFlow()

    fun getByAssistantFlow(assistantId: String): Flow<List<RecurringTaskEntity>> =
        dao.getByAssistantFlow(assistantId)

    suspend fun getAll(): List<RecurringTaskEntity> = dao.getAll()

    suspend fun getById(id: String): RecurringTaskEntity? = dao.getById(id)

    suspend fun upsert(task: RecurringTaskEntity) = dao.insert(task)

    suspend fun update(task: RecurringTaskEntity) = dao.update(task)

    suspend fun deleteById(id: String) = dao.deleteById(id)

    suspend fun disableById(id: String) = dao.disableById(id)

    suspend fun getDueTasks(nowMillis: Long = System.currentTimeMillis()): List<RecurringTaskEntity> =
        dao.getDueTasks(nowMillis)
}
