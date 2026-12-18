package com.example.wordmemory.core.ui

/**
 * 页面通用状态。
 *
 * 不绑定具体数据类型，列表页、详情页和看板都可以复用：
 * - Loading：正在读取数据；
 * - Empty：读取成功但没有数据；
 * - Success(data)：读取成功，data 是页面业务数据；
 * - Error(message)：数据库/IO 读取失败，message 用于错误态展示。
 */
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
