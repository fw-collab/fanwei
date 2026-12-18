package com.example.wordmemory.ui.setting

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.wordmemory.R
import com.example.wordmemory.core.ui.ToastUtils
import com.example.wordmemory.databinding.FragmentSettingBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * 设置页。
 *
 * 复习提醒开关使用 DataStore 持久化：
 * - 打开：SettingViewModel 监听 DataStore 后启动每 2 小时的 ReviewReminderWorker；
 * - 关闭：取消同一个 Worker；
 * - Android 13+ 打开开关时请求 POST_NOTIFICATIONS，拒绝后仍然可用，并显示降级提示。
 */
class SettingFragment : Fragment() {

    private var _binding: FragmentSettingBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SettingViewModel by viewModels {
        SettingViewModel.factory(requireContext())
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onPermissionResult(granted)
        if (!granted) {
            ToastUtils.show(requireContext(), R.string.notification_permission_off)
        }
    }

    private var isRendering = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentSettingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.switchReminder.setOnCheckedChangeListener { _, checked ->
            if (isRendering) return@setOnCheckedChangeListener
            if (checked == viewModel.uiState.value.reminderEnabled) return@setOnCheckedChangeListener

            // 先写 DataStore，Flow 收到后由 SettingViewModel 启停 Worker
            viewModel.setReminderEnabled(checked)
            if (checked) {
                requestNotificationPermissionIfNeeded()
            }
        }

        binding.btnOpenNotificationSettings.setOnClickListener {
            openNotificationSettings()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> render(state) }
                }
                launch {
                    viewModel.events.collect { message ->
                        ToastUtils.show(requireContext(), message)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermission()
    }

    private fun render(state: SettingUiState) {
        isRendering = true
        binding.switchReminder.isChecked = state.reminderEnabled
        binding.switchReminder.isEnabled = !state.isLoading
        isRendering = false

        // 通知权限关闭时，设置页显示降级提示；开关仍然可以正常使用
        binding.permissionBanner.isVisible = !state.notificationsEnabled

        when {
            state.isLoading -> binding.stateLayout.showLoading()
            state.errorMessage != null -> binding.stateLayout.showError(state.errorMessage) {
                viewModel.retry()
            }
            else -> binding.stateLayout.showContent()
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val granted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) return

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.setting_notification_dialog_title)
            .setMessage(R.string.setting_notification_dialog_message)
            .setNegativeButton(R.string.setting_notification_dialog_later, null)
            .setPositiveButton(R.string.setting_notification_dialog_allow) { _, _ ->
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .show()
    }

    private fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, requireContext().packageName)
            }
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${requireContext().packageName}"),
            )
        }
        startActivity(intent)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
