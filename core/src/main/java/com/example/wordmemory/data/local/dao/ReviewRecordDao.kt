package com.example.wordmemory.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.wordmemory.data.local.entity.ReviewRecord
import com.example.wordmemory.data.local.entity.Word
import kotlinx.coroutines.flow.Flow

/**
 * 复习记录 DAO。
 *
 * 只负责写入复习记录和读取历史，不包含复习间隔算法。
 */
@Dao
interface ReviewRecordDao {

    /** 插入一条复习记录，返回自增主键。 */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(record: ReviewRecord): Long

    /** 批量插入复习记录。 */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(records: List<ReviewRecord>): List<Long>

    /** 查询所有复习记录，按复习时间倒序。 */
    @Query("SELECT * FROM review_records ORDER BY reviewed_at DESC")
    fun observeAll(): Flow<List<ReviewRecord>>

    /** 一次性读取全部复习记录，供 CSV 导出。 */
    @Query("SELECT * FROM review_records ORDER BY reviewed_at ASC")
    suspend fun getAllOnce(): List<ReviewRecord>

    /** 复习记录总数，供旧版种子数据修复使用。 */
    @Query("SELECT COUNT(*) FROM review_records")
    suspend fun countAll(): Int

    /**
     * 待复习队列：复习记录 INNER JOIN 单词表。
     *
     * 条件：单词已排入复习计划且 next_review_time <= 当前时间；
     * GROUP BY 防止一个单词有多条复习记录时重复返回；
     * 按 next_review_time 升序，最紧急的排在最前。
     */
    @Query(
        "SELECT w.* FROM words w " +
            "INNER JOIN review_records r ON r.word_id = w.id " +
            "WHERE w.next_review_time IS NOT NULL " +
            "AND w.next_review_time <= :now " +
            "GROUP BY w.id " +
            "ORDER BY w.next_review_time ASC"
    )
    fun observeDueWords(now: Long): Flow<List<Word>>

    /** 一次性查询待复习队列，供 Worker 或刷新使用。 */
    @Query(
        "SELECT w.* FROM words w " +
            "INNER JOIN review_records r ON r.word_id = w.id " +
            "WHERE w.next_review_time IS NOT NULL " +
            "AND w.next_review_time <= :now " +
            "GROUP BY w.id " +
            "ORDER BY w.next_review_time ASC"
    )
    suspend fun getDueWords(now: Long): List<Word>

    /** 查询某个单词的全部复习记录，按复习时间倒序。 */
    @Query("SELECT * FROM review_records WHERE word_id = :wordId ORDER BY reviewed_at DESC")
    fun observeByWord(wordId: Long): Flow<List<ReviewRecord>>

    /** 查询某个时间区间的复习记录，用于看板近 7 天趋势；排除种子导入的初始记录。 */
    @Query(
        "SELECT * FROM review_records " +
            "WHERE reviewed_at >= :startInclusive AND reviewed_at < :endExclusive " +
            "AND quality > 0 " +
            "ORDER BY reviewed_at ASC"
    )
    suspend fun getBetween(startInclusive: Long, endExclusive: Long): List<ReviewRecord>

    /** 指定时间区间内的复习次数，用于今日复习统计；quality=0 是导入初始记录，不计入。 */
    @Query(
        "SELECT COUNT(*) FROM review_records " +
            "WHERE reviewed_at >= :startInclusive AND reviewed_at < :endExclusive " +
            "AND quality > 0"
    )
    suspend fun countBetween(startInclusive: Long, endExclusive: Long): Int

    /** 指定时间区间内答对的复习次数，用于计算正确率。 */
    @Query(
        "SELECT COUNT(*) FROM review_records " +
            "WHERE reviewed_at >= :startInclusive AND reviewed_at < :endExclusive " +
            "AND quality > 0 AND result = 1"
    )
    suspend fun countCorrectBetween(startInclusive: Long, endExclusive: Long): Int
}
