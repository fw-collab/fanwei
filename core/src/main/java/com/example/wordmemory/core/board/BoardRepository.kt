package com.example.wordmemory.core.board

import com.example.wordmemory.data.local.entity.ReviewRecord
import kotlinx.coroutines.CancellationException
import java.util.Calendar

/**
 * 看板模块依赖的只读数据接口。
 *
 * 接口放在 core，由 app 模块的 AppBoardRepository 实现；
 * data_board_module 只依赖接口，不依赖 app，也不直接操作 Room。
 * 所有方法都是只读查询，不包含 insert/update/delete。
 */
interface BoardRepository {

    /** 总词数。 */
    suspend fun getTotalWordCount(): Int

    /** 今日复习量（quality > 0 的真实复习记录）。 */
    suspend fun getTodayReviewCount(): Int

    /** 今日答对数量，用于计算正确率。 */
    suspend fun getTodayCorrectCount(): Int

    /** 错题总数（WrongRecord 明细行数）。 */
    suspend fun getWrongTotal(): Int

    /** 记忆等级分布：level -> 单词数，key 范围 0..8。 */
    suspend fun getMemoryLevelCounts(): Map<Int, Int>

    /** 指定时间区间内的复习明细，[startMillis, endMillis)。 */
    suspend fun getRecentReviews(startMillis: Long, endMillis: Long): List<ReviewRecord>

    /** 全部复习记录，供 CSV 导出；失败时返回 Result.failure。 */
    suspend fun getAllReviewRecords(): Result<List<ReviewRecord>>

    /**
     * 看板一次加载所需的聚合结果。
     *
     * 默认实现只调用上面的只读方法，主 App 也可以自行覆盖；
     * 聚合逻辑放在 core，保证看板模块只消费统计结果。
     */
    suspend fun loadDashboard(): Result<BoardDashboard> {
        return try {
            val (todayStart, tomorrowStart) = todayRange()
            val totalWords = getTotalWordCount()
            val todayReviews = getTodayReviewCount()
            val todayCorrect = getTodayCorrectCount()
            val wrongTotal = getWrongTotal()
            val levelCounts = getMemoryLevelCounts()
            val recentReviews = getRecentReviews(dayStart(offsetDays = -6), tomorrowStart)

            Result.success(
                BoardDashboard(
                    totalWords = totalWords,
                    todayReviews = todayReviews,
                    accuracy = if (todayReviews > 0) {
                        todayCorrect.toDouble() / todayReviews
                    } else {
                        null
                    },
                    wrongTotal = wrongTotal,
                    levelCounts = levelCounts,
                    reviewsLast7Days = recentReviews,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun todayRange(): Pair<Long, Long> {
        return dayStart(offsetDays = 0) to dayStart(offsetDays = 1)
    }

    private fun dayStart(offsetDays: Int): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, offsetDays)
        }.timeInMillis
    }
}
