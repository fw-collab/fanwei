package com.example.wordmemory.board

import com.example.wordmemory.core.board.BoardRepository
import com.example.wordmemory.data.local.entity.ReviewRecord

/**
 * 没有主 App 注入时的降级实现。
 *
 * 独立运行 data_board_module 或宿主尚未注册 BoardRepository 时返回全 0，
 * 看板会进入空态而不是抛出异常。
 */
class EmptyBoardRepository : BoardRepository {

    override suspend fun getTotalWordCount(): Int = 0
    override suspend fun getTodayReviewCount(): Int = 0
    override suspend fun getTodayCorrectCount(): Int = 0
    override suspend fun getWrongTotal(): Int = 0
    override suspend fun getMemoryLevelCounts(): Map<Int, Int> = emptyMap()
    override suspend fun getRecentReviews(startMillis: Long, endMillis: Long): List<ReviewRecord> = emptyList()
    override suspend fun getAllReviewRecords(): Result<List<ReviewRecord>> = Result.success(emptyList())
}
