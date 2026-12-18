package com.example.wordmemory.core.board

/**
 * 看板数据实现的注册点。
 *
 * 主 App 在 Application.onCreate() 中注册 AppBoardRepository：
 * - data_board_module 通过该 Locator 拿到接口实现；
 * - 模块不反向依赖 app；
 * - 独立启动且没有宿主注入时，看板使用 EmptyBoardRepository 显示空态。
 */
object BoardRepositoryLocator {

    @Volatile
    private var factory: (() -> BoardRepository)? = null

    fun install(factory: () -> BoardRepository) {
        this.factory = factory
    }

    fun createOrNull(): BoardRepository? = factory?.invoke()

    fun clear() {
        factory = null
    }
}
