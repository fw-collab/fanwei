package com.example.wordmemory.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/**
 * Free Dictionary API 客户端。
 *
 * 接口：GET https://api.dictionaryapi.dev/api/v2/entries/en/{word}
 * 仅使用 Android 自带的 HttpURLConnection + org.json，不额外引入 Retrofit/OkHttp。
 * 所有网络请求都在 Dispatchers.IO 中执行，超时和 HTTP 错误都会返回 Result.failure。
 */
class OnlineDictionaryApi {

    suspend fun lookup(word: String): Result<OnlineWordInfo> {
        val query = word.trim().lowercase(Locale.US)
        if (!query.matches(Regex("[a-zA-Z][a-zA-Z'\\-]{0,39}"))) {
            return Result.failure(InvalidWordException("请输入英文单词"))
        }

        return withContext(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val url = URL("https://api.dictionaryapi.dev/api/v2/entries/en/$encoded")
                connection = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 6_000
                    readTimeout = 8_000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "WordMemory/1.0 (Android)")
                }

                val code = connection.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@withContext Result.failure(WordNotFoundException(query))
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code")
                }

                val body = connection.inputStream.bufferedReader().use { it.readText() }
                Result.success(parseResponse(body, query))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun parseResponse(body: String, fallbackWord: String): OnlineWordInfo {
        val entries = JSONArray(body)
        if (entries.length() == 0) {
            throw WordNotFoundException(fallbackWord)
        }

        val entry = entries.getJSONObject(0)
        val word = entry.optString("word", fallbackWord).trim().ifBlank { fallbackWord }

        var phonetic = entry.optString("phonetic", "").trim()
        val phonetics = entry.optJSONArray("phonetics")
        if (phonetic.isBlank() && phonetics != null) {
            for (i in 0 until phonetics.length()) {
                val text = phonetics.optJSONObject(i)?.optString("text", "").orEmpty().trim()
                if (text.isNotBlank()) {
                    phonetic = text
                    break
                }
            }
        }

        val definitions = mutableListOf<String>()
        val examples = mutableListOf<String>()
        val meanings = entry.optJSONArray("meanings")
        if (meanings != null) {
            for (i in 0 until meanings.length()) {
                if (definitions.size >= 3) break
                val meaning = meanings.optJSONObject(i) ?: continue
                val partOfSpeech = meaning.optString("partOfSpeech", "").trim()
                val defs = meaning.optJSONArray("definitions") ?: continue
                for (j in 0 until defs.length()) {
                    if (definitions.size >= 3) break
                    val def = defs.optJSONObject(j) ?: continue
                    val definition = def.optString("definition", "").trim()
                    if (definition.isNotBlank()) {
                        definitions.add(
                            if (partOfSpeech.isBlank()) definition
                            else "$partOfSpeech: $definition"
                        )
                    }
                    val example = def.optString("example", "").trim()
                    if (example.isNotBlank() && examples.size < 3) {
                        examples.add(example)
                    }
                }
            }
        }

        if (definitions.isEmpty()) {
            throw JSONException("No definition")
        }

        return OnlineWordInfo(
            word = word,
            phonetic = phonetic,
            definitions = definitions,
            examples = examples,
        )
    }
}
