package com.example.wordmemory

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.example.wordmemory.board.BoardLauncherActivity
import com.example.wordmemory.databinding.ActivityMainBinding
import com.example.wordmemory.notification.NotificationHelper

/**
 * 主 App 导航骨架。
 *
 * 只负责：
 * - 绑定 NavHostFragment
 * - 让 BottomNavigationView 跟随 NavController
 * - 提前创建通知通道
 *
 * 不在这里做数据库访问、不写业务逻辑。
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 提前创建通知通道，保证通知设置页能看到“复习提醒”
        NotificationHelper.createChannel(this)

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.navHostFragment) as NavHostFragment

        val navController = navHostFragment.navController
        binding.bottomNav.setupWithNavController(navController)

        // “数据”入口属于 data_board_module：直接打开伴生模块的看板页面，
        // 不在 app 内重复实现一套看板界面；返回后仍停留在原来的 Tab。
        binding.bottomNav.setOnItemSelectedListener { item ->
            if (item.itemId == R.id.homeStatFragment) {
                startActivity(Intent(this, BoardLauncherActivity::class.java))
                false
            } else {
                navController.navigate(item.itemId)
                true
            }
        }

        handleOpenReviewIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenReviewIntent(intent)
    }

    /** 通知点击携带 open_review=true 时，切换到底部导航的复习页。 */
    private fun handleOpenReviewIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(NotificationHelper.EXTRA_OPEN_REVIEW, false) == true) {
            binding.bottomNav.selectedItemId = R.id.reviewFragment
            intent.removeExtra(NotificationHelper.EXTRA_OPEN_REVIEW)
        }
    }
}
