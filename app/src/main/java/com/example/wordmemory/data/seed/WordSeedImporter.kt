package com.example.wordmemory.data.seed

import android.content.Context
import androidx.room.withTransaction
import com.example.wordmemory.data.local.AppDatabase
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
 * ReviewRecord 只记录用户真实完成复习的历史，不能为“导入”伪造一条复习记录。
 * 因此这里为每个新词写入 Word 的 memoryLevel=0、nextReviewTime=now+5min，
 * 复习队列（next_review_time <= now）会在 5 分钟后选中这些词。
 */
object WordSeedImporter {

    const val ASSET_NAME = "cet4_words.csv"
    const val INITIAL_REVIEW_DELAY_MS = 5 * 60 * 1000L

    private const val PREFS_NAME = "word_seed_prefs"
    private const val KEY_CET4_IMPORTED = "cet4_imported"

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

                    if (prefs.getBoolean(KEY_CET4_IMPORTED, false)) {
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
                            nextReviewTime = now + INITIAL_REVIEW_DELAY_MS,
                        )
                    }

                    // 批量插入放在一个事务里：要么全部写入，要么全部回滚
                    db.withTransaction {
                        wordDao.insertWords(words)
                    }

                    prefs.edit().putBoolean(KEY_CET4_IMPORTED, true).apply()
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
