package com.example.wordmemory.data.board

import com.example.wordmemory.core.board.BoardRepository
import com.example.wordmemory.data.local.AppDatabase
import com.example.wordmemory.data.local.entity.ReviewRecord
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 主 App 对 BoardRepository 的实现。
 *
 * data_board_module 只依赖 core 中的接口；
 * 真正的 Room 查询留在 app 层，通过 BoardRepositoryLocator 注入给看板模块。
 * 所有方法只读，不修改 Word/ReviewRecord/WrongRecord。
 */
class AppBoardRepository(private val db: AppDatabase) : BoardRepository {

    private val wordDao = db.wordDao()
    private val reviewRecordDao = db.reviewRecordDao()
    private val wrongRecordDao = db.wrongRecordDao()

    override suspend fun getTotalWordCount(): Int = withContext(Dispatchers.IO) {
        wordDao.countAll()
    }

    override suspend fun getTodayReviewCount(): Int = withContext(Dispatchers.IO) {
        val (start, end) = todayRange()
        reviewRecordDao.countBetween(start, end)
    }

    override suspend fun getTodayCorrectCount(): Int = withContext(Dispatchers.IO) {
        val (start, end) = todayRange()
        reviewRecordDao.countCorrectBetween(start, end)
    }

    override suspend fun getWrongTotal(): Int = withContext(Dispatchers.IO) {
        wrongRecordDao.countAll()
    }

    override suspend fun getMemoryLevelCounts(): Map<Int, Int> = withContext(Dispatchers.IO) {
        wordDao.countByMemoryLevel()
            .associate { it.level to it.count }
            .toSortedMap()
    }

    override suspend fun getRecentReviews(
        startMillis: Long,
        endMillis: Long,
    ): List<ReviewRecord> = withContext(Dispatchers.IO) {
        reviewRecordDao.getBetween(startMillis, endMillis)
    }

    override suspend fun getAllReviewRecords(): Result<List<ReviewRecord>> {
        return withContext(Dispatchers.IO) {
            try {
                Result.success(reviewRecordDao.getAllOnce())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun todayRange(): Pair<Long, Long> {
        return dayStart(offsetDays = 0) to dayStart(offsetDays = 1)
    }

    private fun dayStart(offsetDays: Int): Long {
        return java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
            add(java.util.Calendar.DAY_OF_YEAR, offsetDays)
        }.timeInMillis
    }
}
