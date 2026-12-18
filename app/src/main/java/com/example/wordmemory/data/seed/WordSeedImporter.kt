package com.example.wordmemory.data.seed

import android.content.Context
import android.content.SharedPreferences
import androidx.room.withTransaction
import com.example.wordmemory.data.local.AppDatabase
import com.example.wordmemory.data.local.dao.ReviewRecordDao
import com.example.wordmemory.data.local.dao.WordDao
import com.example.wordmemory.data.local.entity.ReviewRecord
import com.example.wordmemory.data.local.entity.Word
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

/** 内置词库导入阶段，供首页显示加载态。 */
sealed interface SeedImportState {
    data object Idle : SeedImportState
    data object Importing : SeedImportState
    data class Success(val importedCount: Int) : SeedImportState
    data class Failure(val message: String) : SeedImportState
}

/** 导入结果，应用层根据结果 Toast 提示。 */
sealed interface SeedImportResult {
    data class Success(val importedCount: Int, val skippedCount: Int) : SeedImportResult
    data class AlreadyImported(val existingCount: Int) : SeedImportResult
    data class Failure(val message: String) : SeedImportResult
}

/**
 * 内置 CET-4 词库导入工具。
 *
 * 词库文件：app/src/main/assets/cet4_words.csv
 * 列顺序：word, translation, phonetic, example
 *
 * 说明：当前项目中 memoryLevel / nextReviewTime 是 Word 的复习计划字段；
 * ReviewRecord 记录复习历史，同时 ReviewDao 的队列查询通过 INNER JOIN
 * 要求单词存在一条复习记录。
 *
 * 导入时因此会：
 * 1. 写入 Word：memoryLevel=0、nextReviewTime=now（立即可复习）；
 * 2. 为每个新词写入一条初始 ReviewRecord（quality=0 作为种子标记，不计入看板统计）。
 */
object WordSeedImporter {

    const val ASSET_NAME = "cet4_words.csv"

    private const val PREFS_NAME = "word_seed_prefs"
    private const val KEY_CET4_IMPORTED = "cet4_imported"
    private const val KEY_CET4_REVIEW_REPAIRED = "cet4_review_repaired"

    private val importMutex = Mutex()
    private val _state = MutableStateFlow<SeedImportState>(SeedImportState.Idle)
    val state: StateFlow<SeedImportState> = _state.asStateFlow()

    /**
     * 首次打开时导入词库。
     *
     * 防重复逻辑：
     * 1. SharedPreferences 中的 cet4_imported 为 true：直接跳过；
     * 2. Word 总数大于 0：视为已导入/已有用户词库，写标记后跳过；
     * 3. 只有“标记未导入且 Word 总数为 0”才真正执行 CSV 读取和批量写入。
     *
     * 所有数据库、文件操作都在 Dispatchers.IO 中执行。
     */
    suspend fun importIfNeeded(context: Context): SeedImportResult {
        return importMutex.withLock {
            withContext(Dispatchers.IO) {
                val appContext = context.applicationContext
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

                try {
                    val db = AppDatabase.getInstance(appContext)
                    val wordDao = db.wordDao()
                    val reviewRecordDao = db.reviewRecordDao()

                    if (prefs.getBoolean(KEY_CET4_IMPORTED, false)) {
                        // 旧版本导入的种子词没有 ReviewRecord，升级后做一次兼容修复
                        if (!prefs.getBoolean(KEY_CET4_REVIEW_REPAIRED, false)) {
                            repairLegacySeedIfNeeded(db, prefs, wordDao, reviewRecordDao)
                        }
                        return@withContext SeedImportResult.AlreadyImported(wordDao.countAll())
                    }

                    val existingCount = wordDao.countAll()
                    if (existingCount > 0) {
                        // 兼容旧版本用户：已有单词时不再注入示例词库
                        prefs.edit().putBoolean(KEY_CET4_IMPORTED, true).apply()
                        return@withContext SeedImportResult.AlreadyImported(existingCount)
                    }

                    _state.value = SeedImportState.Importing
                    val parsed = readCsv(appContext)
                    if (parsed.words.isEmpty()) {
                        throw IOException("词库文件为空或没有有效单词")
                    }

                    val now = System.currentTimeMillis()
                    val words = parsed.words.mapIndexed { index, seed ->
                        Word(
                            spelling = seed.word,
                            phonetic = seed.phonetic,
                            meaning = seed.translation,
                            example = seed.example.ifBlank { null },
                            masteryLevel = 0,
                            // 让 CSV 前面的词排在列表前面（列表按 created_at DESC 排序）
                            createdAt = now - index,
                            memoryLevel = 0,
                            // 种子词导入后立即可复习
                            nextReviewTime = now,
                        )
                    }

                    // Word 和 ReviewRecord 放在同一个事务中，避免出现“有词但没有复习记录”
                    db.withTransaction {
                        val wordIds = wordDao.insertWords(words)
                        val records = wordIds.map { wordId ->
                            ReviewRecord(
                                wordId = wordId,
                                reviewedAt = now,
                                result = false,
                                // quality=0 是种子初始记录标记，看板统计会排除
                                quality = 0,
                                durationSeconds = 0,
                            )
                        }
                        reviewRecordDao.insertAll(records)
                    }

                    prefs.edit()
                        .putBoolean(KEY_CET4_IMPORTED, true)
                        .putBoolean(KEY_CET4_REVIEW_REPAIRED, true)
                        .apply()
                    _state.value = SeedImportState.Success(words.size)
                    SeedImportResult.Success(
                        importedCount = words.size,
                        skippedCount = parsed.invalidLineCount,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val message = e.message ?: "未知错误"
                    _state.value = SeedImportState.Failure(message)
                    SeedImportResult.Failure(message)
                }
            }
        }
    }

    /**
     * 旧版本数据库只插入了 Word、没有插入 ReviewRecord。
     * 升级后如果发现没有任何复习记录，就为现有单词补一条初始记录，
     * 并把 nextReviewTime 调整为当前时间，让复习队列马上能查到。
     */
    private suspend fun repairLegacySeedIfNeeded(
        db: AppDatabase,
        prefs: SharedPreferences,
        wordDao: WordDao,
        reviewRecordDao: ReviewRecordDao,
    ) {
        val hasReviewRecords = reviewRecordDao.getAllOnce().isNotEmpty()
        if (!hasReviewRecords) {
            val words = wordDao.getAllOnce()
            if (words.isNotEmpty()) {
                val now = System.currentTimeMillis()
                db.withTransaction {
                    words.forEach { word ->
                        wordDao.update(word.copy(nextReviewTime = now))
                    }
                    reviewRecordDao.insertAll(
                        words.map { word ->
                            ReviewRecord(
                                wordId = word.id,
                                reviewedAt = now,
                                result = false,
                                quality = 0,
                                durationSeconds = 0,
                            )
                        }
                    )
                }
            }
        }
        prefs.edit().putBoolean(KEY_CET4_REVIEW_REPAIRED, true).apply()
    }

    private fun readCsv(context: Context): ParsedCsv {
        val words = mutableListOf<SeedWord>()
        val seenWords = mutableSetOf<String>()
        var invalidCount = 0
        var headerChecked = false

        context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { rawLine ->
                val line = rawLine.removePrefix("\uFEFF").trim()
                if (line.isEmpty()) return@forEach

                if (!headerChecked) {
                    headerChecked = true
                    if (line.startsWith("word,translation", ignoreCase = true)) {
                        return@forEach
                    }
                }

                // 字段顺序固定为 word,translation,phonetic,example。
                // limit=4 保证 example 为空时也能保留前四个字段。
                val parts = line.split(',', limit = 4)
                if (parts.size < 2) {
                    invalidCount++
                    return@forEach
                }

                val word = parts[0].trim()
                val translation = parts[1].trim()
                val phonetic = parts.getOrNull(2)?.trim().orEmpty()
                val example = parts.getOrNull(3)?.trim().orEmpty()

                // 校验必填字段；空单词、空释义、文件内重复词都跳过
                if (word.isEmpty() || translation.isEmpty()) {
                    invalidCount++
                    return@forEach
                }
                val key = word.lowercase(Locale.ROOT)
                if (!seenWords.add(key)) {
                    invalidCount++
                    return@forEach
                }

                words.add(
                    SeedWord(
                        word = word,
                        translation = translation,
                        phonetic = phonetic,
                        example = example,
                    )
                )
            }
        }
        return ParsedCsv(words, invalidCount)
    }

    private data class SeedWord(
        val word: String,
        val translation: String,
        val phonetic: String,
        val example: String,
    )

    private data class ParsedCsv(
        val words: List<SeedWord>,
        val invalidLineCount: Int,
    )
}
