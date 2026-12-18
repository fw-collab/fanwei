# 主 App“数据”Tab 看板实现

> **模块抽取更新：** 本文描述的 `HomeStatFragment` 已删除，主 App 底部“数据”现在直接启动 `data_board_module` 的 `BoardLauncherActivity`；看板 UI 只保留一份。接口注入与模块拆分见 [20-看板模块抽取与core接口.md](20-看板模块抽取与core接口.md)。本文保留实现过程记录。

## 1. 功能入口

`MainActivity` 底部导航“数据” → `HomeStatFragment`。

主 App 的“数据”Tab 与独立看板 `BoardMainActivity` 复用同一套：

- `BoardViewModel`
- `BoardRepository`
- `CsvExporter`
- MPAndroidChart

## 2. 依赖配置

`settings.gradle.kts`：

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}
```

`data_board_module/build.gradle.kts`：

```kotlin
implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
```

`app/build.gradle.kts`：

```kotlin
implementation(project(":data_board_module"))
implementation("com.github.PhilJay:MPAndroidChart:v3.1.0")
```

## 3. BoardViewModel 聚合查询

文件：`data_board_module/src/main/java/com/example/wordmemory/board/BoardViewModel.kt`

### 3.1 加载统计

```kotlin
fun refresh() {
    if (loading) return
    loading = true
    _uiState.update { it.copy(isLoading = true, errorMessage = null) }

    viewModelScope.launch {
        repository.loadDashboard()
            .onSuccess { dashboard ->
                val (barEntries, barLabels) = buildBarData(dashboard.reviewsLast7Days)
                val pieEntries = buildPieEntries(dashboard.levelCounts)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = null,
                        totalWords = dashboard.totalWords,
                        todayReviews = dashboard.todayReviews,
                        accuracy = dashboard.accuracy,
                        wrongTotal = dashboard.wrongTotal,
                        levelCounts = dashboard.levelCounts,
                        barEntries = barEntries,
                        barLabels = barLabels,
                        pieEntries = pieEntries,
                    )
                }
            }
            .onFailure { throwable ->
                val message = throwable.localizedMessage ?: "数据库读取失败"
                _uiState.update {
                    it.copy(isLoading = false, errorMessage = message)
                }
                _events.emit("学习数据读取失败：$message")
            }
        loading = false
    }
}
```

### 3.2 近 7 天柱状图聚合

```kotlin
private fun buildBarData(reviews: List<ReviewRecord>): Pair<List<BarEntry>, List<String>> {
    if (reviews.isEmpty()) return emptyList<BarEntry>() to emptyList()

    val dayKeyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    val labelFormat = SimpleDateFormat("MM/dd", Locale.getDefault())
    val countsByDay = reviews.groupingBy {
        dayKeyFormat.format(Date(it.reviewedAt))
    }.eachCount()

    val entries = mutableListOf<BarEntry>()
    val labels = mutableListOf<String>()
    val today = Calendar.getInstance()

    for (offset in 6 downTo 0) {
        val day = (today.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -offset)
        }
        val key = dayKeyFormat.format(day.time)
        labels.add(labelFormat.format(day.time))
        entries.add(BarEntry((6 - offset).toFloat(), (countsByDay[key] ?: 0).toFloat()))
    }
    return entries to labels
}
```

### 3.3 记忆等级饼图六档聚合

```kotlin
private fun buildPieEntries(levelCounts: Map<Int, Int>): List<PieEntry> {
    val categories = listOf(
        "未学" to listOf(0),
        "初识" to listOf(1),
        "短期" to listOf(2, 3),
        "中期" to listOf(4, 5),
        "熟练" to listOf(6, 7),
        "长期" to listOf(8),
    )
    return categories.mapNotNull { (label, levels) ->
        val count = levels.sumOf { level -> levelCounts[level] ?: 0 }
        if (count <= 0) null else PieEntry(count.toFloat(), label)
    }
}
```

## 4. HomeStatFragment 图表绑定

文件：`app/src/main/java/com/example/wordmemory/ui/stat/HomeStatFragment.kt`

```kotlin
private val viewModel: BoardViewModel by viewModels {
    BoardViewModel.factory(requireContext())
}

override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
    super.onViewCreated(view, savedInstanceState)

    configureBarChart(binding.barChart)
    configurePieChart(binding.pieChart)
    binding.btnExport.setOnClickListener { viewModel.exportCsv() }

    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { viewModel.uiState.collect { render(it) } }
            launch { viewModel.exportEvents.collect { handleExportEvent(it) } }
            launch { viewModel.events.collect { ToastUtils.show(requireContext(), it) } }
        }
    }
}

private fun render(state: BoardUiState) {
    val errorMessage = state.errorMessage
    when {
        state.isLoading -> binding.stateLayout.showLoading()
        errorMessage != null -> binding.stateLayout.showError(errorMessage) {
            viewModel.refresh()
        }
        state.isEmpty -> binding.stateLayout.showEmpty(
            title = getString(R.string.stat_empty_title),
            message = getString(R.string.stat_empty_desc),
        )
        else -> binding.stateLayout.showContent()
    }

    if (state.isLoading || errorMessage != null || state.isEmpty) return

    binding.tvTotalWords.text = state.totalWords.toString()
    binding.tvTodayReviews.text = state.todayReviews.toString()
    binding.tvWrongTotal.text = state.wrongTotal.toString()
    binding.tvAccuracy.text = state.accuracy?.let { "${(it * 100).roundToInt()}%" } ?: "—"
    renderCharts(state)
}
```

### 4.1 柱状图绑定

```kotlin
val barDataSet = BarDataSet(state.barEntries, "复习次数").apply {
    colors = chartColors() // 蓝橙配色
    valueTextColor = ContextCompat.getColor(requireContext(), R.color.text_primary)
    valueTextSize = 10f
    valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = value.toInt().toString()
    }
}
binding.barChart.xAxis.valueFormatter = IndexAxisValueFormatter(state.barLabels)
binding.barChart.xAxis.labelCount = state.barLabels.size
binding.barChart.data = BarData(barDataSet).apply { barWidth = 0.55f }
binding.barChart.setFitBars(true)
binding.barChart.invalidate()
binding.barChart.animateY(450)
```

### 4.2 饼图绑定

```kotlin
val pieDataSet = PieDataSet(state.pieEntries, "").apply {
    colors = chartColors()
    setDrawValues(true)
    valueTextColor = Color.WHITE
    valueTextSize = 10f
    valueFormatter = PercentFormatter(binding.pieChart)
}
binding.pieChart.data = PieData(pieDataSet)
binding.pieChart.highlightValues(null)
binding.pieChart.invalidate()
binding.pieChart.animateY(450)
```

没有数据时：

- `barEntries` 为空：隐藏 BarChart，显示“近 7 天还没有复习记录”；
- `pieEntries` 为空：隐藏 PieChart，显示“还没有单词数据”；
- 整页无单词：StateLayout 空态“还没有学习数据”。

## 5. CsvExporter 工具类

文件：`data_board_module/src/main/java/com/example/wordmemory/board/export/CsvExporter.kt`

```kotlin
class CsvExporter(private val context: Context) {

    suspend fun export(records: List<ReviewRecord>): Result<CsvExportInfo> {
        return withContext(Dispatchers.IO) {
            try {
                val fileName = "review_records_${
                    SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                }.csv"
                val csv = buildCsv(records)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    exportToMediaStore(fileName, csv, records.size)
                } else {
                    exportToAppDownload(fileName, csv, records.size)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun exportToMediaStore(
        fileName: String,
        csv: String,
        recordCount: Int,
    ): Result<CsvExportInfo> {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/csv")
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                "${Environment.DIRECTORY_DOWNLOADS}/WordMemory",
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("MediaStore 创建文件失败")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                output.write(csv.toByteArray(Charsets.UTF_8))
            } ?: throw IOException("无法打开 CSV 输出流")

            resolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)

            return Result.success(
                CsvExportInfo(
                    uri = uri,
                    fileName = fileName,
                    location = "${Environment.DIRECTORY_DOWNLOADS}/WordMemory/$fileName",
                    recordCount = recordCount,
                )
            )
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
```

导出字段：

```text
id,word_id,reviewed_at,result,quality,duration_seconds
```

- Android 10+ 使用 MediaStore，不需要存储权限；
- 保存目录 `Download/WordMemory/`；
- 导出成功 Toast，Snackbar 提供“查看”；
- IO 异常捕获并返回 `Result.failure`。

## 6. 验证结果

模拟器截图验证：

```text
总词数：160
今日复习：2
正确率：50%
错题总数：1
```

- 近 7 天柱状图显示 7 天，包括今天 2 条；
- 记忆等级饼图显示“未学 / 初识”两个有数据的档位（无数据档位不绘制零扇区）；
- 蓝色/橙色配色；
- 数据 Tab 可以滚动到饼图和只读提示；
- 独立看板 `BoardMainActivity` 仍可单独启动。
