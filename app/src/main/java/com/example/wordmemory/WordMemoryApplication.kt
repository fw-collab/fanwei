package com.example.wordmemory

import android.app.Application
import com.example.wordmemory.core.board.BoardRepositoryLocator
import com.example.wordmemory.core.ui.ToastUtils
import com.example.wordmemory.data.board.AppBoardRepository
import com.example.wordmemory.data.local.AppDatabase
import com.example.wordmemory.data.seed.SeedImportResult
import com.example.wordmemory.data.seed.WordSeedImporter
import com.example.wordmemory.data.settings.ReminderSettingsStore
import com.example.wordmemory.notification.NotificationHelper
import com.example.wordmemory.work.ReminderScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用入口。
 *
 * 首次启动时在后台把 assets/cet4_words.csv 导入 Room；
 * 导入使用 IO 协程，不阻塞主线程，失败只 Toast，不影响用户手动添加单词。
 */
class WordMemoryApplication : Application() {

    // Application 进程级作用域：用于只执行一次的后台初始化任务
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()

        // 看板模块只依赖 core 接口，这里把主 App 的 Room 只读实现注入进去
        BoardRepositoryLocator.install {
            AppBoardRepository(AppDatabase.getInstance(applicationContext))
        }

        applicationScope.launch {
            // 进程启动时按 DataStore 中保存的开关 + 实时通知权限恢复提醒任务
            val reminderEnabled = ReminderSettingsStore(applicationContext).reminderEnabled.first()
            val canNotify = NotificationHelper.areNotificationsEnabled(applicationContext)
            if (reminderEnabled && canNotify) {
                ReminderScheduler.ensureScheduled(applicationContext)
            } else {
                ReminderScheduler.cancel(applicationContext)
            }
        }

        applicationScope.launch {
            when (val result = WordSeedImporter.importIfNeeded(applicationContext)) {
                is SeedImportResult.Success -> {
                    withContext(Dispatchers.Main) {
                        ToastUtils.show(
                            applicationContext,
                            "已导入 ${result.importedCount} 个 CET-4 单词",
                        )
                    }
                }

                is SeedImportResult.Failure -> {
                    // 导入失败不终止 App，用户仍然可以手动添加单词
                    withContext(Dispatchers.Main) {
                        ToastUtils.show(
                            applicationContext,
                            "词库导入失败：${result.message}",
                        )
                    }
                }

                is SeedImportResult.AlreadyImported -> Unit
            }
        }
    }
}
