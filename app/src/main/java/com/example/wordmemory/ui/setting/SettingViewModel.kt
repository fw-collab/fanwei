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
 * DataStore 中只保存“提醒开关”偏好；
 * 通知权限不写入 DataStore，每次收集开关、权限回调、页面恢复时都实时检查。
 *
 * 只有“开关打开 + 通知权限已授权”时才启动每 2 小时 Worker；
 * 其他情况一律取消 Worker。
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
                // 权限状态实时读取，不存入 DataStore
                val notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        reminderEnabled = enabled,
                        notificationsEnabled = notificationsEnabled,
                        errorMessage = null,
                    )
                }
                syncReminder(enabled, notificationsEnabled)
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

    /** 开关和权限联动：只有两者都为 true 才启动 Worker。 */
    private fun syncReminder(enabled: Boolean, notificationsEnabled: Boolean) {
        if (!enabled || !notificationsEnabled) {
            ReminderScheduler.cancel(appContext)
            return
        }

        if (!ReminderScheduler.ensureScheduled(appContext)) {
            _events.tryEmit("提醒任务调度失败，请稍后重试")
        }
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

    /** 权限弹窗或系统设置返回后刷新通知权限状态，并同步 Worker。 */
    fun refreshPermission() {
        val notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext)
        _uiState.update { it.copy(notificationsEnabled = notificationsEnabled) }
        syncReminder(_uiState.value.reminderEnabled, notificationsEnabled)
    }

    fun onPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(notificationsEnabled = granted) }
        syncReminder(_uiState.value.reminderEnabled, granted)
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
