package com.example.wordmemory.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

// 每个 Context 只创建一个 DataStore 实例，文件名为 reminder_settings.preferences_pb
private val Context.reminderDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "reminder_settings"
)

/**
 * 复习提醒设置的 DataStore 封装。
 *
 * 只保存一个 Boolean：
 * - reminder_enabled = true：打开提醒，启动每 2 小时的 WorkManager 检查；
 * - reminder_enabled = false：关闭提醒，取消对应 Worker。
 *
 * 默认值为 true，兼容升级前已有每日提醒的用户。
 */
class ReminderSettingsStore(context: Context) {

    private val dataStore = context.applicationContext.reminderDataStore

    val reminderEnabled: Flow<Boolean> = dataStore.data
        .catch { throwable ->
            // 首次读取或文件损坏时返回默认值，避免设置页崩溃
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
