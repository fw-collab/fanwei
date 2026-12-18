package com.example.wordmemory.work

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.wordmemory.notification.NotificationHelper
import java.util.concurrent.TimeUnit

/**
 * 复习提醒调度器。
 *
 * 开关由设置页的 DataStore 状态控制：
 * - 打开：启动唯一周期任务，每 2 小时检查一次到期单词；
 * - 关闭：取消同一个唯一任务。
 *
 * 使用唯一任务名 + ExistingPeriodicWorkPolicy.UPDATE，避免重复调度；
 * 同时清理旧版本使用的 daily_review_reminder 任务，防止通知重复。
 */
object ReminderScheduler {

    const val WORK_NAME = "review_reminder_2h"
    private const val LEGACY_WORK_NAME = "daily_review_reminder"

    /** 打开开关时调用：确保每 2 小时检查任务存在。 */
    @Synchronized
    fun ensureScheduled(context: Context): Boolean {
        return try {
            // 没有通知权限时不允许启动 Worker，避免后台空跑
            if (!NotificationHelper.areNotificationsEnabled(context)) {
                return false
            }

            val workManager = WorkManager.getInstance(context)
            // 清理老版本的每日 20:00 任务，避免与新任务重复发通知
            workManager.cancelUniqueWork(LEGACY_WORK_NAME)

            val request = PeriodicWorkRequestBuilder<ReviewReminderWorker>(
                2,
                TimeUnit.HOURS,
            )
                .addTag(WORK_NAME)
                .build()

            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                // UPDATE 会替换同名的旧周期任务，不会产生多个 Worker
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
            true
        } catch (e: Exception) {
            // 调度失败不崩溃，设置页仍可用
            false
        }
    }

    /** 关闭开关时调用：取消每 2 小时检查和旧版本每日任务。 */
    fun cancel(context: Context) {
        try {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(WORK_NAME)
            workManager.cancelUniqueWork(LEGACY_WORK_NAME)
        } catch (e: Exception) {
            // 忽略 WorkManager 调度异常
        }
    }
}
