package com.example.wordmemory.ui.setting

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.wordmemory.data.settings.ReminderSettingsStore
import com.example.wordmemory.notification.NotificationHelper
import com.example.wordmemory.work.ReminderScheduler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingUiState(
    val isLoading: Boolean = true,
    val reminderEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val errorMessage: String? = null,
)

/**
 * 设置页 ViewModel。
 *
 * DataStore 中保存提醒开关；监听开关状态变化后：
 * - true：ReminderScheduler.ensureScheduled() 启动每 2 小时 Worker；
 * - false：ReminderScheduler.cancel() 取消 Worker。
 */
class SettingViewModel(
    private val settingsStore: ReminderSettingsStore,
    // 只持有 Application Context，避免设置页重建时泄漏 Activity
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SettingUiState(
            notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext),
        )
    )
    val uiState: StateFlow<SettingUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private var settingsJob: Job? = null

    init {
        observeReminderSettings()
    }

    private fun observeReminderSettings() {
        settingsJob?.cancel()
        settingsJob = settingsStore.reminderEnabled
            .onEach { enabled ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        reminderEnabled = enabled,
                        errorMessage = null,
                    )
                }

                if (enabled) {
                    val scheduled = ReminderScheduler.ensureScheduled(appContext)
                    if (!scheduled) {
                        _events.emit("提醒任务调度失败，请稍后重试")
                    }
                } else {
                    ReminderScheduler.cancel(appContext)
                }
            }
            .catch { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "提醒设置读取失败：${throwable.message ?: "未知错误"}",
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    /** 开关点击后写入 DataStore；Flow 收到新值后自动启停 Worker。 */
    fun setReminderEnabled(enabled: Boolean) {
        if (_uiState.value.reminderEnabled == enabled) return

        viewModelScope.launch {
            try {
                settingsStore.setReminderEnabled(enabled)
            } catch (e: Exception) {
                _uiState.update { it.copy(reminderEnabled = !enabled) }
                _events.emit("保存提醒开关失败，请重试")
            }
        }
    }

    /** 权限弹窗或系统设置返回后刷新通知权限状态。 */
    fun refreshPermission() {
        _uiState.update {
            it.copy(notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext))
        }
    }

    fun onPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(notificationsEnabled = granted) }
    }

    /** DataStore 读取失败时重新订阅。 */
    fun retry() {
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        observeReminderSettings()
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appContext = context.applicationContext
                    return SettingViewModel(
                        settingsStore = ReminderSettingsStore(appContext),
                        appContext = appContext,
                    ) as T
                }
            }
        }
    }
}
