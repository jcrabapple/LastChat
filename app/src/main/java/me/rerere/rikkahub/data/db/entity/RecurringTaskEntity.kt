package me.rerere.rikkahub.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A recurring task that the AI has scheduled to run periodically.
 * Each task stores a prompt/reason the AI will use to generate a notification
 * when the task fires.
 */
@Entity(tableName = "recurring_tasks")
data class RecurringTaskEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String, // UUID string

    @ColumnInfo(name = "assistant_id")
    val assistantId: String,

    @ColumnInfo(name = "conversation_id")
    val conversationId: String,

    @ColumnInfo(name = "label")
    val label: String,

    @ColumnInfo(name = "description")
    val description: String,

    /** Repeat interval in minutes */
    @ColumnInfo(name = "interval_minutes")
    val intervalMinutes: Long,

    /** Epoch millis when this task should next fire */
    @ColumnInfo(name = "next_run_at_millis")
    val nextRunAtMillis: Long,

    @ColumnInfo(name = "is_enabled")
    val isEnabled: Boolean = true,

    @ColumnInfo(name = "created_at_millis")
    val createdAtMillis: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "last_run_at_millis")
    val lastRunAtMillis: Long = 0L,

    /** How many times this task has fired */
    @ColumnInfo(name = "run_count")
    val runCount: Int = 0,

    /** 0 = unlimited; stops after this many runs */
    @ColumnInfo(name = "max_runs")
    val maxRuns: Int = 0,
)
