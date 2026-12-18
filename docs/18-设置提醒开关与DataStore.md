# 设置页复习提醒开关（DataStore + WorkManager + 通知）

## 1. 依赖

`app/build.gradle.kts`：

```kotlin
implementation("androidx.datastore:datastore-preferences:1.1.7")
implementation("androidx.work:work-runtime-ktx:2.10.0")
```

## 2. DataStore 配置

文件：`app/src/main/java/com/example/wordmemory/data/settings/ReminderSettingsStore.kt`

```kotlin
private val Context.reminderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "reminder_settings"
)

class ReminderSettingsStore(context: Context) {

    private val dataStore = context.applicationContext.reminderDataStore

    val reminderEnabled: Flow<Boolean> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) {
                emit(emptyPreferences())
            } else {
                throw throwable
            }
        }
        .map { preferences ->
            preferences[KEY_REMINDER_ENABLED] ?: true
        }

    suspend fun setReminderEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_REMINDER_ENABLED] = enabled
        }
    }

    private companion object {
        val KEY_REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
    }
}
```

Key：`reminder_enabled`，默认 `true`，文件：

```text
files/datastore/reminder_settings.preferences_pb
```

## 3. SettingViewModel

文件：`app/src/main/java/com/example/wordmemory/ui/setting/SettingViewModel.kt`

```kotlin
data class SettingUiState(
    val isLoading: Boolean = true,
    val reminderEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val errorMessage: String? = null,
)

class SettingViewModel(
    private val settingsStore: ReminderSettingsStore,
    private val appContext: Context,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingUiState())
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
                val notificationsEnabled =
                    NotificationHelper.areNotificationsEnabled(appContext)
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

    fun refreshPermission() {
        _uiState.update {
            it.copy(notificationsEnabled = NotificationHelper.areNotificationsEnabled(appContext))
        }
    }
}
```

要点：

- 开关点击后写 DataStore；
- Flow 发出新值后，`true` 启动 Worker，`false` 取消 Worker；
- ViewModel 只持有 Application Context；
- 所有读写都在 `viewModelScope` 中，页面销毁自动取消。

## 4. ReminderScheduler

文件：`app/src/main/java/com/example/wordmemory/work/ReminderScheduler.kt`

```kotlin
object ReminderScheduler {

    const val WORK_NAME = "review_reminder_2h"
    private const val LEGACY_WORK_NAME = "daily_review_reminder"

    @Synchronized
    fun ensureScheduled(context: Context): Boolean {
        return try {
            val workManager = WorkManager.getInstance(context)
            // 清理旧版本每日任务，避免重复通知
            workManager.cancelUniqueWork(LEGACY_WORK_NAME)

            val request = PeriodicWorkRequestBuilder<ReviewReminderWorker>(
                2,
                TimeUnit.HOURS,
            )
                .addTag(WORK_NAME)
                .build()

            workManager.enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    fun cancel(context: Context) {
        try {
            val workManager = WorkManager.getInstance(context)
            workManager.cancelUniqueWork(WORK_NAME)
            workManager.cancelUniqueWork(LEGACY_WORK_NAME)
        } catch (e: Exception) {
            // 忽略调度异常
        }
    }
}
```

- 周期：2 小时；
- 唯一任务名：`review_reminder_2h`；
- `UPDATE` 保证同名任务只有一个；
- 旧的 `daily_review_reminder` 会被清理；
- 关闭开关调用 `cancel()`。

## 5. ReviewReminderWorker

文件：`app/src/main/java/com/example/wordmemory/work/ReviewReminderWorker.kt`

```kotlin
class ReviewReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val dueWords = AppDatabase.getInstance(applicationContext)
                .reviewRecordDao()
                .getDueWords(System.currentTimeMillis())

            if (dueWords.isNotEmpty()) {
                NotificationHelper.showReviewReminder(applicationContext, dueWords.size)
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
```

没有到期单词不发通知；数据库异常交给 WorkManager 退避重试。

## 6. NotificationHelper

文件：`app/src/main/java/com/example/wordmemory/notification/NotificationHelper.kt`

```kotlin
const val CHANNEL_ID = "review_reminder"
const val EXTRA_OPEN_REVIEW = "open_review"

val contentIntent = Intent(context, MainActivity::class.java).apply {
    putExtra(EXTRA_OPEN_REVIEW, true)
    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
        Intent.FLAG_ACTIVITY_CLEAR_TOP or
        Intent.FLAG_ACTIVITY_SINGLE_TOP
}
```

通知内容：

```text
标题：该复习单词了
正文：今天有 N 个单词待复习，点开继续。
```

通知点击后 `MainActivity.handleOpenReviewIntent()` 把底部导航切到复习页：

```kotlin
Binding.bottomNav.selectedItemId = R.id.reviewFragment
```

## 7. 权限申请与降级

文件：`app/src/main/java/com/example/wordmemory/ui/setting/SettingFragment.kt`

打开开关时：

- 实时检查 `POST_NOTIFICATIONS`，权限状态不写入 DataStore；
- 未授权直接弹系统权限申请（`ActivityResultContracts.RequestPermission()`）；
- 只有开关打开且权限已授权时才启动 Worker；
- 已有通知权限时直接写 DataStore 并启动 Worker；
- 用户拒绝后 Worker 保持取消，设置页显示开关旁“未授权”和提示：

```text
通知权限未开启，可在复习页手动查看待复习
```

同时提供“去开启通知”跳转系统通知设置。首页使用同一文案显示降级条。

## 8. 启动时恢复

`WordMemoryApplication.onCreate()`：

```kotlin
applicationScope.launch {
    val reminderEnabled =
        ReminderSettingsStore(applicationContext).reminderEnabled.first()
    if (reminderEnabled) {
        ReminderScheduler.ensureScheduled(applicationContext)
    } else {
        ReminderScheduler.cancel(applicationContext)
    }
}
```

进程重启后读取 DataStore，按保存的开关状态恢复 Worker。

## 9. 验证

已验证：

```text
设置页显示复习提醒开关
开关关闭后写入 DataStore
重启 App 后开关状态保留
打开开关弹出系统权限申请
拒绝权限后不启动 Worker，开关旁显示“未授权”
设置页显示降级文案“通知权限未开启，可在复习页手动查看待复习”
DataStore 文件：files/datastore/reminder_settings.preferences_pb
```

构建：

```text
:app:assembleDebug       BUILD SUCCESSFUL
:app:testDebugUnitTest   BUILD SUCCESSFUL
:data_board_module:assembleDebug BUILD SUCCESSFUL
```
