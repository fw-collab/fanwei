package com.example.wordmemory.ui.wordlist

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.wordmemory.data.local.AppDatabase
import com.example.wordmemory.data.local.dao.WordDao
import com.example.wordmemory.notification.NotificationHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReminderUiState(
    val dueCount: Int = 0,
    val notificationsEnabled: Boolean = true,
)

/**
 * 首页提醒状态 ViewModel。
 *
 * 只负责统计待复习数量和通知权限状态；
 * 提醒开关与 WorkManager 的启停由设置页 SettingViewModel 控制。
 */
class ReminderViewModel(
    // 只持有 Application Context，避免持有 Activity 造成内存泄漏
    private val appContext: Context,
    private val wordDao: WordDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReminderUiState(
            notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext),
        )
    )
    val uiState: StateFlow<ReminderUiState> = _uiState.asStateFlow()

    init {
        observeDueCount()
    }

    private fun observeDueCount() {
        wordDao.observeAll()
            .onEach { words ->
                val now = System.currentTimeMillis()
                val due = words.count { word ->
                    val nextReviewTime = word.nextReviewTime
                    nextReviewTime != null && nextReviewTime <= now
                }
                _uiState.update {
                    it.copy(
                        dueCount = due,
                        notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext),
                    )
                }
            }
            .catch { throwable ->
                _uiState.update {
                    it.copy(
                        notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext),
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    /** 通知权限结果回调。 */
    fun onPermissionResult(granted: Boolean) {
        _uiState.update {
            it.copy(notificationsEnabled = granted)
        }
    }

    /** 页面重新可见时刷新待复习数量和权限状态。 */
    fun refresh() {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val due = wordDao.getDueWords(now).size
            _uiState.update {
                it.copy(
                    dueCount = due,
                    notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext),
                )
            }
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val db = AppDatabase.getInstance(context.applicationContext)
                    return ReminderViewModel(
                        appContext = context.applicationContext,
                        wordDao = db.wordDao(),
                    ) as T
                }
            }
        }
    }
}
