# B4 单词记忆 + P2 数据看板

> 课程设计 · M1 仓库初始化 + 选题报审；M2 Room 数据层；M3 底部导航；M4 单词本 CRUD  
> 技术路线：Kotlin 原生 Android Studio，不使用 Flutter / React Native / uni-app 等跨平台框架。

## 1. 项目简介

**一句话定位：** 一套以“背—练—测—复盘”闭环为核心的 Kotlin 原生单词记忆 App，并用一个可独立启动的数据看板把学习过程可视化。

- **主 App（B4 单词记忆，`:app`）**：负责词库、学习计划、卡片学习、间隔复习、错题本、通知提醒与设置，是学习数据的唯一写入方；核心学习流程离线可用，另提供需要联网的“在线查词”。
- **伴生端（P2 数据看板，`:data_board_module`）**：Android Library 伴生模块，提供独立 `BoardLauncherActivity`；同 APK / 同进程读取主 App 的 Room 数据，只读展示学习概览、趋势、掌握度和 CSV 导出。
- **数据边界**：主 App 的 Room 数据库是唯一数据源；`core` 模块共享实体、DAO、`AppDatabase` 和 `BoardRepository` 只读接口；看板模块只依赖接口，不依赖 app，不另建库。

当前 B4 主 App 已完成 Room 数据层、底部导航骨架和单词本 CRUD：单词列表、下拉刷新、新增/编辑/删除、加载态/空态。P2 伴生端和复习/测验功能按后续里程碑补齐。

## 2. 功能清单

### 2.1 主 App：B4 单词记忆

| 编号 | 功能 | 说明 |
|---|---|---|
| B4-01 | 词库与单词管理 | 内置示例词库；单词增、删、改、查；按词书/首字母搜索；收藏与掌握状态标记 |
| B4-02 | 每日学习计划 | 设置每日新词数与复习数；自定义进度环展示今日完成进度与连续学习天数 |
| B4-03 | 卡片学习 | 单词/释义/音标/例句双面卡片；系统 TTS 发音；认识/不认识操作；翻转动画 |
| B4-04 | 间隔复习与错词本 | 简化 SM-2 间隔重复；到期复习队列；答错自动进入错词本；复习结果回写 |
| B4-05 | 测验 | 中英选择、拼写两种题型；随机组卷；交卷评分；错题与正确答案回顾 |
| B4-06 | 学习记录与统计 | 每日新学/复习数量、正确率、连续天数；按日查看历史记录 |
| B4-07 | 设置与数据管理 | 每日目标、TTS 开关、主题模式、学习数据重置、关于页面 |

> 当前已实现：Room 单词本列表、下拉刷新、新增/编辑/删除；复习卡片翻转、记住/忘记、自动下一张；错题本列表/详情与卡片分享；设置页 DataStore 提醒开关、每 2 小时 WorkManager、通知权限降级；底部“数据”打开 data_board_module 的看板；在线查词（Free Dictionary API）及离线错误降级；所有页面统一接入 StateLayout 四态。

### 2.2 伴生端：P2 数据看板

| 编号 | 功能 | 说明 |
|---|---|---|
| P2-01 | 独立启动 | `:data_board_module` 的 `BoardLauncherActivity` 声明 Launcher，可独立打开看板 |
| P2-02 | 今日概览 | 总词数、今日复习数、正确率、错题总数 |
| P2-03 | 学习趋势 | 近 7 天每日复习柱状图 |
| P2-04 | 掌握度分布 | 记忆等级六档饼图 |
| P2-05 | 只读、刷新、导出与空态 | 只读接口 + 加载/空/错误重试；CSV 导出到下载目录 |
| P2-06 | 错题卡片 | Canvas 生成 PNG，FileProvider + 系统分享 |

## 3. 技术栈

| 层次 | 选型 |
|---|---|
| 语言 | Kotlin 2.0+ |
| IDE / 构建 | Android Studio（Ladybug 及以上）、Gradle 9.6.0、AGP 9.4.0、Kotlin DSL |
| UI | XML + ViewBinding + Material 3 + RecyclerView + Navigation + 自定义 View |
| 架构 | MVVM + Repository + StateFlow/Flow；单词本、复习、错题本已接入 |
| 本地存储 | Room 2.8.5 + KSP；旧 StudyActivity 的 SharedPreferences 仅作为未使用原型保留 |
| 异步 | Repository 使用 `suspend` + `Dispatchers.IO`，DAO 列表使用 `Flow` |
| 算法 | 简化艾宾浩斯：5min–30d 共 9 级，答对升级、答错重置 |
| 后台任务 | WorkManager 2.10.0，设置页开关控制每 2 小时检查待复习单词 |
| 联网 | 仅“在线查词”使用 HttpURLConnection + org.json 访问 Free Dictionary API；失败不影响离线功能 |
| 系统通知 | NotificationChannel + Android 13+ POST_NOTIFICATIONS 动态权限 |
| 文件导出 | MediaStore.Downloads（Android 10+），CSV 复习记录导出 |
| 图片分享 | Canvas Bitmap 生成错题卡片 + FileProvider + 系统分享（位于看板模块） |
| 图表 | MPAndroidChart 3.1.0（柱状图/饼图） |
| 系统能力 | TextToSpeech、FileProvider、自定义 View、属性动画 |
| 测试 | JUnit4、AndroidX Test、Espresso、Room 内存数据库 |
| 版本控制 | Git + 根目录 `.gitignore` |
| 明确不用 | Flutter、React Native、uni-app、Compose Multiplatform、WebView 套壳 |

**环境基线：** `minSdk 24`、`compileSdk 37`、`targetSdk 37`、AGP 9.4.0、Gradle 9.6.0、JDK 17+（当前使用 Android Studio 自带 JBR）。

## 4. 主 App 与伴生模块的关系

### 4.1 模块划分

| 模块 | 类型 | 职责 | 启动方式 |
|---|---|---|---|
| `:app` | `com.android.application` | B4 全部业务；依赖 `:core`、`:core_ui`、`:data_board_module` | 主 Launcher；底部“数据”打开看板 |
| `:core` | `com.android.library` | Room 实体、DAO、`AppDatabase`、`BoardRepository` 只读接口与 Locator | 不单独启动 |
| `:core_ui` | `com.android.library` | StateLayout、ToastUtils、统一字体/间距/状态样式 | 不单独启动 |
| `:data_board_module` | `com.android.library` | `BoardLauncherActivity`、看板 UI、`BoardViewModel`、图表、CSV、错题卡片 | **第二个 Launcher 入口** |

> **关键说明：** `:data_board_module` 是 Android Library，以伴生模块形式合入同一个 APK。`BoardLauncherActivity` 在合并 Manifest 中声明 `MAIN` / `LAUNCHER`，桌面可单独打开看板；主 App 底部“数据”也启动同一个 Activity，不重复实现看板 UI。看板模块只依赖 `:core` 接口，不依赖 `:app`。

### 4.2 数据流

```text
:app APK（com.example.wordmemory，同一进程）
  ├─ MainActivity                 B4 单词记忆
  ├─ BoardLauncherActivity        P2 数据看板（独立 Launcher）
  │       │
  │       ▼
  │   BoardViewModel → core.BoardRepository（只读接口）
  │       ▲
  │       │ Application 注入
  │   BoardRepositoryLocator
  │       ▲
  └─ WordMemoryApplication → AppBoardRepository（app 实现）
              │
              ▼
       :core AppDatabase（Room，word_memory.db）
              ▲
              │
       B4 Repository / DAO
```

### 4.3 数据库访问方式

1. Room 仍是唯一数据源，数据库名 `word_memory.db`，由 `:core` 统一提供。
2. 主 App 和看板模块都依赖 `:core`，使用同一个 `AppDatabase` 类和同一个数据库文件。
3. `BoardRepository` 接口定义在 `:core`，主 App 的 `AppBoardRepository` 实现只读查询，并在 `WordMemoryApplication` 通过 `BoardRepositoryLocator` 注入。
4. 看板模块只消费接口，不直接访问 `AppDatabase`，因此不会反向依赖 app。
5. 看板与主 App 同 APK、同进程；桌面独立入口和底部“数据”入口共用 `BoardLauncherActivity`。
6. 如果未来要求看板作为独立 APK 安装，需要另行设计跨进程数据共享方案；当前按同 APK 伴生模块实现。

## 5. 仓库结构

```text
danci/
├─ app/                     # B4 主 App（底部“数据”跳转看板模块）
├─ core/                    # Room 实体、DAO、AppDatabase、BoardRepository 接口
├─ core_ui/                 # StateLayout、ToastUtils、统一 UI 规范
├─ data_board_module/       # P2 Android Library：BoardLauncherActivity + 看板 UI + 卡片分享
├─ docs/
│  ├─ 01-选题报审.md
│  ├─ 02-AndroidStudio项目初始化.md
│  ├─ 03-数据共享契约.md
│  ├─ 04-数据模型设计.md
│  ├─ 05-艾宾浩斯算法.md
│  ├─ 06-通知与定时提醒.md
│  ├─ 07-数据看板模块.md
│  ├─ 08-错题卡片分享.md
│  ├─ 09-统一状态与UI规范.md
│  ├─ 10-课程设计开发文档.md
│  ├─ 11-答辩PPT大纲与文案.md
│  ├─ 12-三分钟录屏脚本.md
│  ├─ 13-验收问答卷.md
│  ├─ 14-最终交付与验收自查.md
│  ├─ 15-内置CET4词库导入.md
│  ├─ 16-复习队列修复说明.md
│  ├─ 17-数据Tab看板实现.md
│  ├─ 18-设置提醒开关与DataStore.md
│  ├─ 19-全局UiState与StateLayout.md
│  └─ 20-看板模块抽取与core接口.md
├─ core/schemas/            # Room 导出的数据库 schema
├─ gradle/wrapper/          # Gradle Wrapper
├─ gradlew
├─ gradlew.bat
├─ settings.gradle.kts
├─ build.gradle.kts
├─ gradle.properties
├─ .gitignore
└─ README.md
```

当前 B4 主 App 已创建并可运行；M2 数据层、M3 底部导航、M4 单词本 CRUD、M5 艾宾浩斯算法、M6 复习卡片流程、M7 错题本、M7.5 通知与 WorkManager 提醒、M8 数据看板/图表/CSV、自选错题卡片分享、全局 StateLayout、M9 开发文档与答辩材料已完成。

### 运行 B4 主 App

1. Android Studio 打开 `D:\danci`（不是子目录）。
2. 等待 Gradle Sync 完成。
3. 运行配置选择 `app`。
4. 设备选择 `Pixel 5 (emulator-5554)`，点击 Run。

### 单独启动 P2 数据看板

桌面会出现第二个入口“数据看板”，直接点击即可；也可以在 Android Studio 中运行 `app` 后通过以下命令启动：

```bash
adb shell am start -n com.example.wordmemory/com.example.wordmemory.board.BoardLauncherActivity
```

## 6. 里程碑

| 阶段 | 内容 | 产出 |
|---|---|---|
| M1 | 仓库初始化、选题报审、模块与数据共享方案 | 本文档、报审文档、初始化步骤、`.gitignore` |
| M2 | Android Studio 工程骨架、B4 可运行原型、Room 三表、DAO、Database | B4 原型可运行；Room 数据层已完成；Provider 待补齐 |
| M3 | B4 主 App 底部导航（单词本/复习/错题本/数据/设置）、五个 Fragment 空壳、蓝橙主题 | 五 Tab 可切换的导航骨架 |
| M4 | WordRepository、WordListViewModel、单词列表、下拉刷新、新增/编辑/删除、空态/加载态 | 单词本基础 CRUD 完成 |
| M5 | EbbinghausUtil、0–8 级复习间隔、答对升级/答错重置、待复习队列查询、单元测试 | 简化艾宾浩斯算法完成 |
| M6 | 复习卡片翻转、记住/忘记分支、事务更新 Word + ReviewRecord、答错写入 WrongRecord、复习完成空态 | 复习主流程联调完成 |
| M7 | 错题本列表（按单词聚合错误次数/最近时间）、错题详情、移出错题本、列表→详情导航 | 错题展示管理完成 |
| M7.5 | Android 13+ 通知权限、每日 WorkManager 提醒、NotificationChannel、权限关闭降级提示 | 后台提醒与降级方案完成 |
| M8 | P2 `data_board_module`、独立 Launcher、共享 `core` Room、MPAndroidChart 柱状图/饼图、CSV 导出 | 看板骨架、图表与文件导出完成 |
| 自选 | 错题卡片 Bitmap 生成、FileProvider、系统分享 | 错题图片卡片分享完成 |
| 全局 | StateLayout 四态、统一 Toast/字体/间距、错误重试、ViewModel 生命周期 | 全局状态 UI 统一完成 |
| M9 | 课程开发文档、10 页答辩 PPT 文案、3 分钟录屏脚本、验收问答卷 | 答辩材料完成 |
| 最终 | 代码审查、注释补全、WorkManager/IO/横竖屏隐患修复、打包与交付自查 | 最终交付材料完成 |
| 词库 | assets CET-4 160 词、WordSeedImporter、首次启动导入、DataStore/SP 防重 | 内置词库完成 |
| 修复 | 种子词同步 ReviewRecord、ReviewDao INNER JOIN 队列、立即可复习 | 复习主流程修复完成 |
| 数据Tab | 底部“数据”启动 BoardLauncherActivity，看板 UI 统一由 data_board_module 提供 | 数据入口迁移完成 |
| 设置 | DataStore 提醒开关、每 2 小时 WorkManager、通知权限降级 | 设置页提醒完成 |
| 状态封装 | UiState 四态 + StateLayout.setState()，单词本/复习/错题本/看板接入 | 列表页状态统一 |
| 模块抽取 | `core_data` 更名 `core`、BoardRepository 接口/Locator、AppBoardRepository、BoardLauncherActivity、卡片分享迁入看板模块 | 独立伴生模块完成 |
| 联网 | 单词本“在线查词”弹窗；Free Dictionary API；结果确认后保存本地；网络失败降级 | 在线查词完成 |

## 7. 文档索引

- [选题报审（教师审核版）](docs/01-选题报审.md)
- [Android Studio 新建项目与模块配置步骤](docs/02-AndroidStudio项目初始化.md)
- [主 App 与伴生端数据共享契约](docs/03-数据共享契约.md)
- [里程碑 2：数据模型设计](docs/04-数据模型设计.md)
- [里程碑 5：艾宾浩斯遗忘曲线算法](docs/05-艾宾浩斯算法.md)
- [M7.5：通知权限与 WorkManager 复习提醒](docs/06-通知与定时提醒.md)
- [M8：P2 数据看板模块](docs/07-数据看板模块.md)
- [自选：错题卡片图片分享](docs/08-错题卡片分享.md)
- [统一状态与 UI 规范](docs/09-统一状态与UI规范.md)
- [课程设计开发文档（可直接导出 PDF）](docs/10-课程设计开发文档.md)
- [答辩 PPT 大纲与逐页文案](docs/11-答辩PPT大纲与文案.md)
- [3 分钟录屏演示脚本](docs/12-三分钟录屏脚本.md)
- [验收问答卷](docs/13-验收问答卷.md)
- [最终交付与验收自查](docs/14-最终交付与验收自查.md)
- [内置 CET-4 词库导入](docs/15-内置CET4词库导入.md)
- [复习队列修复说明](docs/16-复习队列修复说明.md)
- [数据 Tab 看板实现](docs/17-数据Tab看板实现.md)
- [设置页提醒开关与 DataStore](docs/18-设置提醒开关与DataStore.md)
- [全局 UiState 与 StateLayout](docs/19-全局UiState与StateLayout.md)
- [看板模块抽取与 core 接口](docs/20-看板模块抽取与core接口.md)
- [在线查词与联网说明](docs/21-在线查词与联网说明.md)
