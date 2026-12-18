# 全局 UiState 与 StateLayout 四态封装

## 1. UiState 密封类

文件：`core_ui/src/main/java/com/example/wordmemory/core/ui/UiState.kt`

```kotlin
sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data object Empty : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
```

四个状态统一表达：

- `Loading`：刚开始读取或重新加载；
- `Empty`：读取成功但列表为空；
- `Success(data)`：读取成功，`data` 携带页面细节状态；
- `Error(message)`：Room/IO 读取失败，`message` 用于错误态展示。

## 2. StateLayout.setState()

文件：`core_ui/src/main/java/com/example/wordmemory/core/ui/StateLayout.kt`

```kotlin
fun setState(
    state: UiState<*>,
    emptyTitle: CharSequence? = null,
    emptyMessage: CharSequence? = null,
    emptyActionText: CharSequence? = null,
    onEmptyAction: (() -> Unit)? = null,
    onRetry: (() -> Unit)? = null,
) {
    when (state) {
        UiState.Loading -> showLoading()
        UiState.Empty -> showEmpty(
            title = emptyTitle ?: context.getString(R.string.core_ui_empty_title),
            message = emptyMessage ?: context.getString(R.string.core_ui_empty_message),
            actionText = emptyActionText,
            onAction = onEmptyAction,
        )
        is UiState.Error -> showError(state.message) { onRetry?.invoke() }
        is UiState.Success<*> -> showContent()
    }
}
```

StateLayout 内含：

- 加载进度条 `ProgressBar`；
- 空态视图 `ic_state_empty + 标题 + 描述 + 可选操作按钮`；
- 错误视图 `标题 + 错误信息 + “重新加载”按钮`；
- 业务内容容器：XML 中直接写在 StateLayout 内的子 View；
- 覆盖层 `stateOverlay`，成功时隐藏，失败/空/加载时显示并置顶。

## 3. 页面 ViewModel 暴露 UiState

四个 ViewModel 都采用：

```kotlin
private val _uiState = MutableStateFlow(具体 UiState())

/** 业务细节状态，供 Fragment 渲染列表/卡片/图表 */
val contentState: StateFlow<具体 UiState> = _uiState.asStateFlow()

/** 通用页面状态，供 StateLayout.setState() */
val uiState: StateFlow<UiState<具体 UiState>> = contentState
    .map { state -> toUiState(state) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)
```

这样既满足“ViewModel 用 StateFlow 暴露 UiState”，也不影响页面原有的细节字段（刷新中、提交中、统计数字等）。

### 3.1 单词本

```kotlin
val uiState: StateFlow<UiState<WordListUiState>> = contentState
    .map { state ->
        val errorMessage = state.errorMessage
        when {
            state.isSeeding -> UiState.Loading
            state.isLoading && state.words.isEmpty() -> UiState.Loading
            errorMessage != null -> UiState.Error(errorMessage)
            state.words.isEmpty() -> UiState.Empty
            else -> UiState.Success(state)
        }
    }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)
```

### 3.2 复习

```kotlin
when {
    errorMessage != null -> UiState.Error(errorMessage)
    state.isLoading && state.queue.isEmpty() -> UiState.Loading
    state.queue.isEmpty() -> UiState.Empty
    else -> UiState.Success(state)
}
```

复习页 Empty 时使用“本轮复习完成”文案，并保留本轮统计。

### 3.3 错题本

```kotlin
when {
    errorMessage != null -> UiState.Error(errorMessage)
    state.isLoading && state.items.isEmpty() -> UiState.Loading
    state.items.isEmpty() -> UiState.Empty
    else -> UiState.Success(state)
}
```

### 3.4 数据看板

```kotlin
when {
    errorMessage != null -> UiState.Error(errorMessage)
    state.isLoading -> UiState.Loading
    state.isEmpty -> UiState.Empty
    else -> UiState.Success(state)
}
```

## 4. 页面接入示例

### 4.1 单词本

[WordListFragment.kt](app/src/main/java/com/example/wordmemory/ui/wordlist/WordListFragment.kt)

```kotlin
private fun renderState(state: UiState<WordListUiState>) {
    if (state is UiState.Loading && viewModel.contentState.value.isSeeding) {
        binding.stateLayout.showLoading("正在导入 CET-4 词库…")
        return
    }

    binding.stateLayout.setState(
        state = state,
        emptyTitle = getString(R.string.word_list_empty_title),
        emptyMessage = getString(R.string.word_list_empty_desc),
        emptyActionText = getString(R.string.word_add_first),
        onEmptyAction = { showWordDialog(null) },
        onRetry = { viewModel.retry() },
    )

    if (state is UiState.Success) {
        renderContent(state.data)
    }
}
```

### 4.2 复习

[ReviewFragment.kt](app/src/main/java/com/example/wordmemory/ui/review/ReviewFragment.kt)

```kotlin
when (state) {
    UiState.Loading -> binding.stateLayout.setState(state)
    UiState.Empty -> binding.stateLayout.setState(
        state = state,
        emptyTitle = getString(R.string.review_complete_title),
        emptyMessage = getString(R.string.review_complete_desc),
    )
    is UiState.Error -> binding.stateLayout.setState(
        state = state,
        onRetry = { viewModel.refreshQueue() },
    )
    is UiState.Success -> binding.stateLayout.setState(state)
}
```

### 4.3 错题本

[WrongBookFragment.kt](app/src/main/java/com/example/wordmemory/ui/wrongbook/WrongBookFragment.kt)

```kotlin
binding.stateLayout.setState(
    state = state,
    emptyTitle = getString(R.string.wrong_empty_title),
    emptyMessage = getString(R.string.wrong_empty_desc),
    onRetry = { viewModel.retry() },
)
```

### 4.4 看板

[BoardMainActivity.kt](data_board_module/src/main/java/com/example/wordmemory/board/BoardMainActivity.kt)

```kotlin
when (state) {
    UiState.Loading -> binding.stateLayout.setState(state)
    UiState.Empty -> binding.stateLayout.setState(
        state = state,
        emptyTitle = getString(R.string.board_empty_title),
        emptyMessage = getString(R.string.board_empty_desc),
    )
    is UiState.Error -> binding.stateLayout.setState(
        state = state,
        onRetry = { viewModel.refresh() },
    )
    is UiState.Success -> {
        binding.stateLayout.setState(state)
        renderContent(state.data)
    }
}
```

主 App 数据 Tab 的 [HomeStatFragment.kt](app/src/main/java/com/example/wordmemory/ui/stat/HomeStatFragment.kt) 使用同样的四态映射。

## 5. 重试逻辑

| 页面 | 重试动作 |
|---|---|
| 单词本 | `viewModel.retry()` 取消旧 Flow，重新订阅数据库 |
| 复习 | `viewModel.refreshQueue()` 错误时重新订阅，重新计算当前时间 |
| 错题本 | `viewModel.retry()` 取消旧 Flow，重新订阅 |
| 看板 | `viewModel.refresh()` 重新执行 6 个统计查询 |

所有重试都会先回到 Loading，再根据结果切到 Success/Empty/Error，不会崩溃。

## 6. 构建与运行验证

```text
:core_ui:compileDebugKotlin     BUILD SUCCESSFUL
:app:assembleDebug              BUILD SUCCESSFUL
:app:testDebugUnitTest          BUILD SUCCESSFUL
:data_board_module:assembleDebug BUILD SUCCESSFUL
```

模拟器验证四个页面正常显示：

- 单词本：160 个单词列表 + 下拉刷新；
- 复习：剩余 157 个单词卡片；
- 错题本：1 个错词；
- 数据看板：统计卡片 + 柱状图 + 饼图。

空态/错误态由 `UiState.Empty` / `UiState.Error` 驱动，重试按钮回调到各 ViewModel。
