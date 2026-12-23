package com.example.wordmemory.ui.wordlist

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.wordmemory.data.local.AppDatabase
import com.example.wordmemory.data.local.entity.Word
import com.example.wordmemory.data.remote.InvalidWordException
import com.example.wordmemory.data.remote.OnlineWordInfo
import com.example.wordmemory.data.remote.WordLookupRepository
import com.example.wordmemory.data.remote.WordNotFoundException
import com.example.wordmemory.data.repository.WordRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

data class OnlineLookupUiState(
    val query: String = "",
    val isLoading: Boolean = false,
    val result: OnlineWordInfo? = null,
    val errorMessage: String? = null,
    val isSaving: Boolean = false,
    val saved: Boolean = false,
)

/**
 * 在线查词 ViewModel。
 *
 * 只有在线查词需要联网；查询结果先展示，用户确认后才会保存到本地 Room。
 */
class OnlineLookupViewModel(
    private val lookupRepository: WordLookupRepository,
    private val wordRepository: WordRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnlineLookupUiState())
    val uiState: StateFlow<OnlineLookupUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val events: SharedFlow<String> = _events.asSharedFlow()

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query, errorMessage = null) }
    }

    fun lookup(word: String) {
        val query = word.trim()
        val current = _uiState.value
        if (current.isLoading) return

        if (query.isBlank()) {
            _uiState.update {
                it.copy(query = query, errorMessage = "请输入英文单词", result = null, saved = false)
            }
            return
        }

        _uiState.update {
            it.copy(
                query = query,
                isLoading = true,
                result = null,
                errorMessage = null,
                saved = false,
            )
        }

        viewModelScope.launch {
            lookupRepository.lookup(query)
                .onSuccess { info ->
                    _uiState.update {
                        it.copy(isLoading = false, result = info, errorMessage = null)
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            result = null,
                            errorMessage = friendlyLookupMessage(throwable),
                        )
                    }
                }
        }
    }

    /** 把在线结果保存为本地单词，并同步创建初始复习记录。 */
    fun saveResult() {
        val info = _uiState.value.result ?: return
        if (_uiState.value.isSaving || _uiState.value.saved) return

        _uiState.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val word = Word(
                spelling = info.word,
                phonetic = info.phonetic,
                meaning = info.definitions.joinToString("；"),
                example = info.examples.firstOrNull(),
                memoryLevel = 0,
                nextReviewTime = System.currentTimeMillis(),
            )

            wordRepository.insert(word)
                .onSuccess {
                    _uiState.update { it.copy(isSaving = false, saved = true) }
                    _events.emit("已保存到单词本，并加入复习队列")
                }
                .onFailure { throwable ->
                    _uiState.update { it.copy(isSaving = false) }
                    val message = if (throwable is SQLiteConstraintException) {
                        "这个单词已经在单词本里了"
                    } else {
                        "保存失败，请重试"
                    }
                    _events.emit(message)
                }
        }
    }

    private fun friendlyLookupMessage(throwable: Throwable): String {
        return when (throwable) {
            is WordNotFoundException -> "没有查到这个词，请检查拼写"
            is InvalidWordException -> throwable.message ?: "请输入英文单词"
            is UnknownHostException, is ConnectException -> "网络不可用，请检查网络后重试"
            is SocketTimeoutException -> "请求超时，请检查网络后重试"
            is IOException -> "网络请求失败，请稍后重试"
            else -> "查询失败，请稍后重试"
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val db = AppDatabase.getInstance(context.applicationContext)
                    return OnlineLookupViewModel(
                        lookupRepository = WordLookupRepository(),
                        wordRepository = WordRepository(db),
                    ) as T
                }
            }
        }
    }
}
