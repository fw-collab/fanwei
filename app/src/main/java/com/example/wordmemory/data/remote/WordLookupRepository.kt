package com.example.wordmemory.data.remote

/**
 * 在线查词 Repository。
 *
 * UI/ViewModel 不直接依赖 HTTP 客户端，后续替换成 Retrofit/OkHttp 也只改这一层。
 */
class WordLookupRepository(
    private val api: OnlineDictionaryApi = OnlineDictionaryApi(),
) {
    suspend fun lookup(word: String): Result<OnlineWordInfo> = api.lookup(word)
}
