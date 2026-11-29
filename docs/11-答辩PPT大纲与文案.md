# 项目答辩 PPT 大纲与逐页文案

> 项目：B4 单词记忆 + P2 数据看板  
> 建议页数：10 页（满足 8–12 页）  
> 比例：16:9  
> 主色：蓝色 `#1F5FBF`、橙色 `#F28A2E`，背景浅蓝白；不使用绿色  
> 演示前在屏幕角落固定水印：`学号：XXXXXXXX　姓名：XXX`

## 页面结构总览

| 页码 | 标题 | 目的 |
|---|---|---|
| 1 | 封面 | 题目、姓名、学号、技术路线 |
| 2 | 选题介绍 | 为什么做、解决什么问题 |
| 3 | 功能总览 | 主 App 与看板分别做什么 |
| 4 | 系统架构 | 模块拆分与 MVVM 分层 |
| 5 | 数据库设计 | ER、关键字段、迁移 |
| 6 | 主 App 核心 | 艾宾浩斯算法与复习事务 |
| 7 | 伴生看板 | 独立入口、统计、图表、CSV |
| 8 | 异常与权限 | StateLayout、通知降级、FileProvider |
| 9 | 测试效果 | 构建、单测、功能验证、边界 |
| 10 | 总结 | 亮点、不足、改进方向 |

---

## 第 1 页：封面

**页面文案**

```text
B4 单词记忆 + P2 数据看板

Kotlin 原生 Android 课程设计

学号：__________    姓名：__________
班级：__________    日期：2026.11

技术栈：Kotlin · Room · MVVM · WorkManager · MPAndroidChart
```

**版式建议**

- 左侧大标题，右侧放手机界面截图（单词本/复习卡片/看板三张拼图）
- 底部放一条蓝色/橙色细线，保持简洁
- 右上角或左下角固定水印：`学号 + 姓名`

**讲解词（约 20 秒）**

> 老师好，我是 XXX，学号 XXX。我的课程设计题目是“B4 单词记忆 + P2 数据看板”，使用 Kotlin 原生 Android Studio 开发。主 App 负责单词、复习、错题和提醒，看板负责学习数据统计和图表展示。

---

## 第 2 页：选题介绍

**页面文案**

```text
为什么要做单词记忆 App？

问题
- 单词背了忘，复习时机靠感觉
- 错题分散，缺少统一复盘
- 学习过程不可见，难以坚持

目标
- 用艾宾浩斯间隔把“复习”自动化
- 用错题本把“薄弱点”集中管理
- 用数据看板把“学习过程”可视化

范围
- 主 App：词库 / 复习 / 错题 / 提醒
- 看板：统计 / 图表 / CSV 导出
```

**版式建议**

- 左边“问题”，右边“目标”，底部一条流程箭头：

```text
添加单词 → 到期复习 → 答对升级/答错入错题 → 看板复盘
```

**讲解词（约 30 秒）**

> 我做这个题目的出发点是：单词 App 不能只做录入，还要解决“什么时候复习、错了怎么复盘、学习有没有效果”这三个问题。所以主 App 用艾宾浩斯算法安排复习，用错题本收集薄弱单词；再做一个独立看板，把总词数、今日复习、正确率和记忆等级分布展示出来。

---

## 第 3 页：功能总览

**页面文案**

```text
主 App（B4）
- 单词本：新增 / 编辑 / 删除 / 下拉刷新
- 复习：卡片翻转、记住 / 忘记
- 错题本：按单词聚合、详情、移出
- 提醒：Android 13+ 通知权限 + 每日 WorkManager
- 全局：加载 / 空 / 错误 / 成功四态

数据看板（P2）
- 独立 Launcher 入口“数据看板”
- 总单词数 / 今日复习 / 今日正确率 / 错题总数
- 近 7 天复习柱状图
- 记忆等级分布饼图
- 复习记录 CSV 导出

当前边界
- 数据页、设置页仍为空壳
- 学习计划、测验未纳入当前版本
```

**版式建议**

- 左右双栏：左“主 App”，右“看板”
- 每个功能用一个小图标或色块，不要堆长段落
- 右下角放两个桌面入口截图：`单词记忆`、`数据看板`

**讲解词（约 35 秒）**

> 功能分成两端。主 App 负责学习闭环：词库管理、复习卡片、记住和忘记、错题本、通知提醒。看板负责只读展示：四张统计卡片、7 天复习柱状图、记忆等级饼图，还能导出 CSV。当前数据页和设置页还是空壳，学习计划和测验没有放进这一版，避免文档和实现不一致。

---

## 第 4 页：系统架构

**页面文案**

```text
模块拆分
:app                 主 App：UI + ViewModel + Repository
:core_data           共享 Room 实体 / DAO / AppDatabase
:core_ui             StateLayout / Toast / 字体 / 间距
:data_board_module   看板：BoardMainActivity + 图表 + CSV

MVVM 分层
View（Activity / Fragment / XML / ViewBinding）
        ↓ StateFlow / SharedFlow
ViewModel（viewModelScope）
        ↓
Repository（suspend + Result + Flow）
        ↓
Room DAO（word_memory.db）

关键：看板与主 App 同 APK、同进程、同 UID
```

**版式建议**

- 左侧模块方块图；右侧 MVVM 自上而下箭头
- 用一条虚线标出“同进程共享 word_memory.db”
- 只放 8–10 个关键词，详细内容口头讲

**讲解词（约 40 秒）**

> 架构按 MVVM 分层：View 只收集 StateFlow，不直接碰 DAO；ViewModel 用 viewModelScope 启动协程；Repository 负责 IO 线程和异常封装；最底下是 Room。模块上我把 Room 抽到 core_data，把通用状态 UI 抽到 core_ui。看板是 data_board_module，通过 app 依赖它合入同一个 APK，所以两个 Activity 同进程，可以直接共享数据库。

---

## 第 5 页：数据库设计

**页面文案**

```text
三张表
words
- id / spelling（唯一，NOCASE）
- phonetic / meaning / example
- mastery_level / memory_level / next_review_time

review_records
- id / word_id（FK，CASCADE）
- reviewed_at / result / quality / duration_seconds

wrong_records
- id / word_id（FK，CASCADE）
- wrong_at / user_answer / correct_answer / question_type

关系
Word 1 ── N ReviewRecord
Word 1 ── N WrongRecord

版本
v1 → v2：新增 memory_level、next_review_time，并建索引
```

**版式建议**

- 中间放 3 个表卡片，用箭头连接
- 在 `words` 卡片上标出 `spelling UNIQUE`、`next_review_time INDEX`
- 底部放迁移 SQL：

```sql
ALTER TABLE words ADD COLUMN memory_level INTEGER NOT NULL DEFAULT 0;
ALTER TABLE words ADD COLUMN next_review_time INTEGER;
```

**讲解词（约 40 秒）**

> 数据库三张表：单词表、复习记录表、错题记录表。复习记录和错题记录都通过 word_id 外键关联单词，删除单词会级联删除。words 里有两个容易混淆的字段：mastery_level 是列表展示状态，memory_level 是艾宾浩斯等级 0 到 8，next_review_time 是下一次复习时间。M5 从 v1 升到 v2 时用 Migration 加列，没有重建数据库。

---

## 第 6 页：主 App 核心：艾宾浩斯算法

**页面文案**

```text
9 级标准间隔
0: 5min   1: 30min   2: 12h
3: 1d     4: 2d      5: 4d
6: 7d     7: 15d     8: 30d

规则
答对：level = min(level + 1, 8)
答错：level = 0
下一次复习 = now + intervals[newLevel]

例子
0 级答对 → 1 级 → 30 分钟后
3 级答错 → 0 级 → 5 分钟后
8 级答对 → 8 级 → 30 天后

复习写入事务
更新 Word（等级 + nextReviewTime + masteryLevel）
插入 ReviewRecord
答错时插入 WrongRecord
```

**版式建议**

- 左边放间隔表/阶梯图；右边放复习卡片截图
- 底部放一条事务代码或流程箭头
- 用橙色标“答错重置”，蓝色标“答对升级”

**讲解词（约 45 秒）**

> 核心算法是 EbbinghausUtil。等级 0 到 8 对应 5 分钟到 30 天。答对升一级，最高 8 级；答错直接回到 0 级，5 分钟后重新复习。下一次复习时间等于当前时间加新等级对应间隔。复习结果不是只改一个字段：我在 Room 事务里同时更新 Word、插入 ReviewRecord；如果答错，再插入 WrongRecord。这样不会出现等级改了但没有复习记录的情况。

---

## 第 7 页：伴生看板模块

**页面文案**

```text
独立入口
- BoardMainActivity 声明 MAIN + LAUNCHER
- 桌面第二个入口“数据看板”
- 独立 taskAffinity，单独任务打开

同进程读库
- app 依赖 data_board_module
- 两者依赖 core_data
- 同一个 AppDatabase / word_memory.db

统计
- COUNT(words)
- 今日 review_records
- 正确率 = 今日答对 / 今日复习
- COUNT(wrong_records)
- GROUP BY memory_level

可视化
- 近 7 天复习柱状图
- 记忆等级饼图
- CSV：review_records 六列全字段
```

**版式建议**

- 上半部分放看板首页截图（统计卡片 + 图表）
- 下半部分放“两个桌面图标”或模块依赖图
- 右下角放 CSV 文件路径截图

**讲解词（约 45 秒）**

> 看板是独立的 Gradle Module，声明了自己的 Launcher，桌面可以单独点开。它和主 App 不是两个 APK，而是同一个 APK 的两个入口，所以同进程、同 UID，可以直接用 core_data 里的 AppDatabase 读 word_memory.db。看板只读，统计总词数、今日复习、正确率、错题数和等级分布；图表用 MPAndroidChart；CSV 导出复习记录全部字段。

---

## 第 8 页：异常与权限处理

**页面文案**

```text
统一页面状态
StateLayout
- Loading / Empty / Error / Content
- 统一图标、标题、说明、重试按钮
- 单词本、复习、错题、详情、看板全部接入

通知权限（Android 13+）
- POST_NOTIFICATIONS
- 自定义解释框 → 系统权限框
- 拒绝后：不弹通知，首页显示红点和“请手动打开查看提醒”

文件与分享
- CSV：Android 10+ MediaStore，不申请存储权限
- 卡片分享：cache + FileProvider + ACTION_SEND
- IO / Intent 异常捕获，Toast 提示

防重复
- WorkManager 唯一任务名 + KEEP
- ViewModel 保存 workerScheduled
```

**版式建议**

- 左侧 StateLayout 错误态截图
- 右侧通知权限降级截图（红点 + 文案）
- 底部放 FileProvider 路径和 authority

**讲解词（约 40 秒）**

> 异常处理分三层：页面用 StateLayout 统一加载、空、错误和成功四态，错误都有重试；通知权限在 Android 13 以上先解释再申请，拒绝也不影响复习，首页显示待复习红点和手动开启提示；文件导出和卡片分享都走 FileProvider/MediaStore，IO 和分享异常都会捕获，不会崩溃。WorkManager 用唯一任务名和 KEEP 防重复。

---

## 第 9 页：测试效果

**页面文案**

```text
构建
:app:assembleDebug               BUILD SUCCESSFUL
:app:testDebugUnitTest           BUILD SUCCESSFUL
:data_board_module:assembleDebug BUILD SUCCESSFUL

单元测试
EbbinghausUtilTest：8 个用例全部通过
- 标准间隔 / 答对升级 / 答错重置
- 8 级封顶 / 0 级答对 / 3 级答错
- 到期边界

功能验证
- 单词新增 / 删除 / 空态
- 复习翻转 / 记住 / 忘记 / 完成空态
- 错题聚合 / 详情 / 移出
- 看板：3 词 / 今日复习 3 / 正确率 67% / 错题 2
- 柱状图 7 天数据 / 饼图 33.3%
- CSV 六列数据 / 错题卡片 1080×1350

权限验证
- 通知解释框 / 暂不开启降级
- 通知通道创建 / WorkManager 唯一任务
- MediaStore 导出无存储权限
```

**版式建议**

- 左侧测试结果表格；右侧放一张看板图表截图/CSV 截图
- 用“通过/已验证”标签，不写空泛的“测试良好”
- 底部小字注明：WorkManager 实际 20:00 通知需要等定时点，已验证任务入队和通道

**讲解词（约 40 秒）**

> 测试分构建、单元测试和模拟器功能验证。构建三个模块都成功；艾宾浩斯 8 个 JUnit 用例全部通过；模拟器上验证了新增删除、复习翻转、记住忘记、错题详情移出、看板统计和图表、CSV 导出、错题卡片分享。看板用 3 个单词、3 条今日复习、2 条错题测试，显示总数 3、复习 3、正确率 67%、错题 2。通知的实际 20:00 发送没有等到触发点，但任务入队和通知通道已经检查。

---

## 第 10 页：总结

**页面文案**

```text
已完成
- 单词本 → 复习 → 错题 → 提醒 → 看板的完整闭环
- 艾宾浩斯 9 级算法 + Room 事务
- 看板独立入口 + 同进程读库 + 图表/CSV
- StateLayout 统一兜底
- FileProvider 图片分享

技术收获
- Room 关系建模 / 迁移 / Flow
- MVVM + viewModelScope 协程
- WorkManager 周期任务
- 模块化与同进程数据共享

不足
- 数据页、设置页、测验未完成
- 看板是同 APK 第二 Launcher，不是独立 APK
- 艾宾浩斯是简化版，不是完整 SM-2

下一步
- 完成学习计划和测验
- 看板增加 30 天趋势
- 增加 Room 故障注入测试
```

**版式建议**

- 左侧“已完成/技术收获”，右侧“不足/下一步”
- 最后一行放 GitHub 地址或二维码
- 结尾不要堆感谢词，用一句项目定位收尾

**讲解词（约 30 秒）**

> 这个项目完成了从单词录入、到期复习、错题复盘、通知提醒到数据看板的闭环。技术上重点用了 Room 关系与迁移、MVVM 协程、WorkManager 和同进程跨模块读库。当前不足是数据页、设置页和测验未完成，看板也不是独立 APK，而是同一 APK 的第二个 Launcher。后续会把学习计划、测验和更完整的图表补上。谢谢老师。

---

## 答辩时间分配建议

| 环节 | 时间 |
|---|---|
| 封面 + 选题 | 1 分钟 |
| 功能与架构 | 2 分钟 |
| 艾宾浩斯 + 数据库 | 2.5 分钟 |
| 看板 + 异常权限 | 2 分钟 |
| 测试与总结 | 1.5 分钟 |
| 提问 | 剩余时间 |

## PPT 制作检查清单

- [ ] 页数 10 页，16:9
- [ ] 蓝色/橙色主色，无绿色
- [ ] 每页不超过 6 条要点，字号不小于 18pt
- [ ] 每页至少一个视觉元素：截图/流程图/表/代码片段
- [ ] 截图提前裁掉通知栏无关内容
- [ ] 封面、录屏画面带学号姓名水印
- [ ] 代码截图只保留关键 5–10 行
- [ ] 不把未实现功能写成已完成
