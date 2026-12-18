package com.example.wordmemory.core.board

import com.example.wordmemory.data.local.entity.ReviewRecord

/**
 * 看板统计结果。
 *
 * 这是主 App 与 data_board_module 之间共享的数据模型，
 * 不包含任何 UI/图表类型，避免 core 反向依赖看板模块。
 */
data class BoardDashboard(
    val totalWords: Int,
    val todayReviews: Int,
    val accuracy: Double?,
    val wrongTotal: Int,
    val levelCounts: Map<Int, Int>,
    /** 近 7 天（含今天）的复习记录，由看板 ViewModel 聚合成柱状图。 */
    val reviewsLast7Days: List<ReviewRecord>,
)
