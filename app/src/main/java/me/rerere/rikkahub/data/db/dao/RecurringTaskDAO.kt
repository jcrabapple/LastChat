package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import me.rerere.rikkahub.data.db.entity.RecurringTaskEntity

@Dao
interface RecurringTaskDAO {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: RecurringTaskEntity)

    @Update
    suspend fun update(task: RecurringTaskEntity)

    @Query("DELETE FROM recurring_tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM recurring_tasks ORDER BY created_at_millis DESC")
    fun getAllFlow(): Flow<List<RecurringTaskEntity>>

    @Query("SELECT * FROM recurring_tasks WHERE assistant_id = :assistantId ORDER BY created_at_millis DESC")
    fun getByAssistantFlow(assistantId: String): Flow<List<RecurringTaskEntity>>

    @Query("SELECT * FROM recurring_tasks WHERE is_enabled = 1 AND next_run_at_millis <= :nowMillis")
    suspend fun getDueTasks(nowMillis: Long): List<RecurringTaskEntity>

    @Query("SELECT * FROM recurring_tasks WHERE id = :id")
    suspend fun getById(id: String): RecurringTaskEntity?

    @Query("UPDATE recurring_tasks SET is_enabled = 0 WHERE id = :id")
    suspend fun disableById(id: String)

    @Query("SELECT * FROM recurring_tasks ORDER BY created_at_millis DESC")
    suspend fun getAll(): List<RecurringTaskEntity>
}
