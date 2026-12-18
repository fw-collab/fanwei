# 看板模块抽取与 core 接口解耦

## 1. 最终模块结构

```text
:app                主 App：单词本 / 复习 / 错题本 / 设置
:core               共享数据层：Room 实体、DAO、AppDatabase、看板只读接口
:core_ui            共享 UI：StateLayout、ToastUtils、统一资源
:data_board_module  伴生看板：BoardLauncherActivity、BoardViewModel、图表、CSV、错题卡片
```

`settings.gradle.kts`：

```kotlin
include(":app")
include(":core")
include(":core_ui")
include(":data_board_module")
```

依赖方向：

```text
:app ───────────────▶ :data_board_module
  │                        │
  ├──────────────▶ :core ◀─┘
  └──────────────▶ :core_ui

:data_board_module 不依赖 :app
```

## 2. core 模块

`core`（原 `core_data` 重命名）包含：

```text
core/src/main/java/com/example/wordmemory/
├─ data/local/AppDatabase.kt
├─ data/local/entity/Word.kt
├─ data/local/entity/ReviewRecord.kt
├─ data/local/entity/WrongRecord.kt
├─ data/local/dao/WordDao.kt
├─ data/local/dao/ReviewRecordDao.kt
├─ data/local/dao/WrongRecordDao.kt
├─ data/local/model/WrongWordItem.kt
└─ core/board/
   ├─ BoardDashboard.kt
   ├─ BoardRepository.kt
   └─ BoardRepositoryLocator.kt
```

### 2.1 看板只读接口

`BoardRepository` 只暴露看板需要的只读方法：

```kotlin
interface BoardRepository {
    suspend fun getTotalWordCount(): Int
    suspend fun getTodayReviewCount(): Int
    suspend fun getTodayCorrectCount(): Int
    suspend fun getWrongTotal(): Int
    suspend fun getMemoryLevelCounts(): Map<Int, Int>
    suspend fun getRecentReviews(startMillis: Long, endMillis: Long): List<ReviewRecord>
    suspend fun getAllReviewRecords(): Result<List<ReviewRecord>>
}
```

接口中提供默认的 `loadDashboard()`，把上述方法聚合为 `BoardDashboard`；不包含任何写方法。

### 2.2 主 App 实现

`app/src/main/java/com/example/wordmemory/data/board/AppBoardRepository.kt`：

```kotlin
class AppBoardRepository(private val db: AppDatabase) : BoardRepository {
    override suspend fun getTotalWordCount(): Int = withContext(Dispatchers.IO) {
        wordDao.countAll()
    }
    // 其他只读查询同理，全部在 Dispatchers.IO 执行
}
```

### 2.3 注入方式

`BoardRepositoryLocator` 位于 core，主 App 在 `WordMemoryApplication.onCreate()` 注册实现：

```kotlin
BoardRepositoryLocator.install {
    AppBoardRepository(AppDatabase.getInstance(applicationContext))
}
```

看板模块创建 ViewModel 时读取：

```kotlin
val repository = BoardRepositoryLocator.createOrNull()
    ?: EmptyBoardRepository()
```

没有宿主注入时使用 `EmptyBoardRepository`，看板显示空态而不崩溃。

## 3. 看板模块

### 3.1 独立入口

`data_board_module/src/main/AndroidManifest.xml`：

```xml
<activity
    android:name=".BoardLauncherActivity"
    android:exported="true"
    android:label="@string/board_title"
    android:icon="@drawable/board_icon"
    android:launchMode="singleTop"
    android:taskAffinity="com.example.wordmemory.board"
    android:theme="@style/Theme.WordMemory.Board">
    <intent-filter>
        <action android:name="android.intent.action.MAIN" />
        <category android:name="android.intent.category.LAUNCHER" />
    </intent-filter>
</activity>
```

- 桌面生成第二个入口“数据看板”；
- `BoardLauncherActivity` 可直接打开看板；
- 同一 Activity 也被主 App 底部“数据”Tab 复用。

### 3.2 主 App 数据入口

`MainActivity` 拦截底部导航的“数据”项，不再使用 app 内的重复看板 Fragment：

```kotlin
binding.bottomNav.setOnItemSelectedListener { item ->
    if (item.itemId == R.id.homeStatFragment) {
        startActivity(Intent(this, BoardLauncherActivity::class.java))
        false
    } else {
        navController.navigate(item.itemId)
        true
    }
}
```

原来的 `HomeStatFragment` 和 `fragment_home_stat.xml` 已删除，避免两套看板 UI。

### 3.3 看板模块内容

```text
data_board_module/
├─ BoardLauncherActivity.kt    看板页面 + 加载/空/错误/重试
├─ BoardViewModel.kt           统计聚合、柱状图/饼图数据、CSV 导出
├─ EmptyBoardRepository.kt     无宿主注入时的空实现
├─ export/CsvExporter.kt       MediaStore CSV 导出
└─ share/
   ├─ WrongCardGenerator.kt    Canvas 错题卡片
   ├─ WrongCardSharer.kt       系统分享
   └─ WrongCardFileProvider.kt cache 目录 FileProvider
```

看板只依赖 `:core` 接口和 `:core_ui`，不依赖 `:app`，也不直接调用 Room DAO。

## 4. 资源隔离

看板资源统一使用 `board_` 前缀：

```text
board_title / board_refresh / board_export / ...
board_bg / board_blue / board_orange / ...
activity_board_main / item_board_level / board_icon
board_file_paths / board_wrong_card_paths
```

不与主 App 的 `blue_primary`、`surface`、`ic_chart` 等资源冲突。

## 5. 错题卡片迁移

错题卡片代码从 app 迁移到 board：

- `WrongCardGenerator` → `board.share`
- `WrongCardSharer` → `board.share`
- `WrongCardFileProvider` → `board.share`
- `provider_paths.xml` → `board_wrong_card_paths.xml`

app 的错误详情/列表页通过 `com.example.wordmemory.board.share.WrongCardSharer` 调用；app 不再保留 FileProvider 配置。

## 6. 验证

```text
主 App 点击“数据” → BoardLauncherActivity 打开，数据显示：
总单词数 160 / 今日复习 4 / 正确率 75% / 错题总数 1

错题列表“分享卡片” → 系统分享面板弹出，cache/wrong_cards 生成 PNG

:app:assembleDebug                BUILD SUCCESSFUL
:app:testDebugUnitTest            BUILD SUCCESSFUL
:data_board_module:assembleDebug  BUILD SUCCESSFUL
```

依赖检查：

```text
data_board_module/build.gradle.kts
  implementation(project(":core"))
  implementation(project(":core_ui"))
  // 没有 project(":app")

data_board_module 源码中没有 com.example.wordmemory.ui / MainActivity / AppDatabase 导入
```
