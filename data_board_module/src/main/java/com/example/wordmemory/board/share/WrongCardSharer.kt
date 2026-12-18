package com.example.wordmemory.board.share

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import com.example.wordmemory.board.R
import com.example.wordmemory.data.local.model.WrongWordItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 错题卡片分享工具。
 *
 * 详情页和错题列表都复用它：
 * 1. Dispatchers.Default 用 Canvas 生成 Bitmap；
 * 2. Dispatchers.IO 保存到 cache/wrong_cards 并通过 FileProvider 得到 URI；
 * 3. 主线程启动系统分享面板。
 *
 * 返回 ShareResult，由页面决定如何 Toast，避免工具类直接依赖页面生命周期。
 */
object WrongCardSharer {

    sealed interface ShareResult {
        data object Success : ShareResult
        data object NoShareApp : ShareResult
        data class Failure(val cause: Throwable) : ShareResult
    }

    suspend fun share(context: Context, item: WrongWordItem): ShareResult {
        return try {
            val appContext = context.applicationContext

            val bitmap = withContext(Dispatchers.Default) {
                WrongCardGenerator.generate(item)
            }
            val uri = withContext(Dispatchers.IO) {
                WrongCardGenerator.saveToCache(appContext, bitmap, item.wordId)
            }

            withContext(Dispatchers.Main) {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    // ClipData 显式授予读取 URI 的权限，兼容 Android 7+
                    clipData = ClipData.newRawUri("wrong_card", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(
                    sendIntent,
                    context.getString(R.string.board_share_chooser),
                )
                // Fragment 传入 Activity Context 时可直接启动；否则补 NEW_TASK
                if (context !is Activity) {
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            ShareResult.Success
        } catch (e: CancellationException) {
            throw e
        } catch (e: ActivityNotFoundException) {
            ShareResult.NoShareApp
        } catch (e: Exception) {
            ShareResult.Failure(e)
        }
    }
}
