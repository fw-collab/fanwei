package com.example.wordmemory.data.remote

/**
 * 在线词典返回的单词信息。
 *
 * 该功能仅做“查词/取英文释义”，不缓存到本地；
 * 用户点击“保存到单词本”后，才会写入 Room。
 */
data class OnlineWordInfo(
    val word: String,
    val phonetic: String,
    val definitions: List<String>,
    val examples: List<String>,
)

/** 词典中不存在该单词。 */
class WordNotFoundException(word: String) : Exception("Word not found: $word")

/** 输入不是合法英文单词。 */
class InvalidWordException(message: String) : Exception(message)
