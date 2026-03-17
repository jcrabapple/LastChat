package me.rerere.rikkahub.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.R
import me.rerere.rikkahub.RouteActivity
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findModelById
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.db.entity.RecurringTaskEntity
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.RecurringTaskRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.uuid.Uuid

private const val TAG = "RecurringTaskWorker"
const val RECURRING_TASK_NOTIFICATION_CHANNEL_ID = "recurring_tasks"
const val RECURRING_TASK_WORK_NAME = "recurring_task_executor"
const val RECURRING_TASK_WORK_INTERVAL_MINUTES = 15L

class RecurringTaskWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params), KoinComponent {

    private val settingsStore: SettingsStore by inject()
    private val recurringTaskRepository: RecurringTaskRepository by inject()
    private val conversationRepository: ConversationRepository by inject()
    private val providerManager: me.rerere.ai.provider.ProviderManager by inject()

    override suspend fun doWork(): Result {
        return try {
            val now = System.currentTimeMillis()
            val dueTasks = recurringTaskRepository.getDueTasks(now)
            if (dueTasks.isEmpty()) return Result.success()

            val settings = settingsStore.settingsFlow.first { !it.init }

            for (task in dueTasks) {
                runCatching { processTask(task, settings, now) }
                    .onFailure { e -> Log.w(TAG, "Failed to process recurring task ${task.id}: ${e.message}") }
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "RecurringTaskWorker failed", e)
            Result.retry()
        }
    }

    private suspend fun processTask(
        task: RecurringTaskEntity,
        settings: me.rerere.rikkahub.data.datastore.Settings,
        now: Long,
    ) {
        val assistantId = runCatching { Uuid.parse(task.assistantId) }.getOrElse {
            Log.w(TAG, "Invalid assistantId ${task.assistantId} for task ${task.id}, disabling")
            recurringTaskRepository.disableById(task.id)
            return
        }

        val assistant = settings.getAssistantById(assistantId)
        if (assistant == null) {
            Log.w(TAG, "Assistant ${task.assistantId} not found for task ${task.id}, disabling")
            recurringTaskRepository.disableById(task.id)
            return
        }

        // Build conversation history context
        val conversationId = runCatching { Uuid.parse(task.conversationId) }.getOrNull()
        val conversation = conversationId?.let { conversationRepository.getConversationById(it) }
        val history = conversation?.currentMessages
            ?.takeLast(6)
            ?.joinToString("\n") { "${it.role}: ${it.toText()}" }
            ?.takeIf { it.isNotBlank() }
            ?: "No recent chat history."

        val prompt = buildPrompt(assistant.name, task, history, now)

        val modelId = assistant.chatModelId ?: settings.chatModelId
        val model = settings.findModelById(modelId) ?: run {
            Log.w(TAG, "Model not found for task ${task.id}, skipping")
            return
        }
        val provider = model.findProvider(settings.providers) ?: run {
            Log.w(TAG, "Provider not found for task ${task.id}, skipping")
            return
        }
        val providerHandler = runCatching { providerManager.getProviderByType(provider) }.getOrElse {
            Log.w(TAG, "Failed to get provider for task ${task.id}: ${it.message}")
            return
        }

        val content = runCatching {
            providerHandler.generateText(
                providerSetting = provider,
                messages = listOf(UIMessage.user(prompt)),
                params = TextGenerationParams(model = model, temperature = 0.7f, thinkingBudget = 0)
            ).choices.firstOrNull()?.message?.toContentText()?.trim()
        }.getOrElse {
            Log.w(TAG, "Generation failed for task ${task.id}: ${it.message}")
            null
        }

        if (content.isNullOrBlank()) {
            Log.w(TAG, "Empty content for task ${task.id}, skipping notification")
        } else {
            sendNotification(
                title = task.label,
                content = content,
                conversationId = conversationId,
            )
        }

        // Advance next run time, increment run count
        val newRunCount = task.runCount + 1
        val maxRunsReached = task.maxRuns > 0 && newRunCount >= task.maxRuns
        recurringTaskRepository.update(
            task.copy(
                nextRunAtMillis = now + task.intervalMinutes * 60_000L,
                lastRunAtMillis = now,
                runCount = newRunCount,
                isEnabled = !maxRunsReached,
            )
        )
        if (maxRunsReached) {
            Log.d(TAG, "Task ${task.id} reached max runs (${task.maxRuns}), disabling")
        }
    }

    private fun buildPrompt(
        assistantName: String,
        task: RecurringTaskEntity,
        history: String,
        now: Long,
    ): String {
        val runOrdinal = task.runCount + 1
        return """
            You are $assistantName.
            You have a recurring task that just triggered.

            Task: "${task.label}"
            Task description: "${task.description}"
            This is run #$runOrdinal.

            Recent chat history:
            $history

            Generate a concise, natural notification message for this recurring task.
            - Be direct and actionable.
            - Keep it under 2 sentences.
            - Do NOT include quotes, prefixes, or labels. Just the message text.
        """.trimIndent()
    }

    private fun sendNotification(title: String, content: String, conversationId: Uuid?) {
        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(
            NotificationChannel(
                RECURRING_TASK_NOTIFICATION_CHANNEL_ID,
                "Recurring Tasks",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )

        val intent = Intent(applicationContext, RouteActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            conversationId?.let { putExtra("conversationId", it.toString()) }
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        if (ActivityCompat.checkSelfPermission(
                applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val notification = NotificationCompat.Builder(applicationContext, RECURRING_TASK_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }
}
