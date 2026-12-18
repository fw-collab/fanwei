package com.example.wordmemory.ui.wordlist

import android.Manifest
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.wordmemory.R
import com.example.wordmemory.core.ui.ToastUtils
import com.example.wordmemory.data.local.entity.Word
import com.example.wordmemory.databinding.DialogWordEditBinding
import com.example.wordmemory.databinding.FragmentWordListBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * 单词本列表页。
 *
 * 负责：
 * - RecyclerView 展示 Room 中的单词
 * - 下拉刷新
 * - 新增/编辑弹窗
 * - 空态和加载态切换
 *
 * 不包含复习算法，不直接操作 DAO。
 */
class WordListFragment : Fragment() {

    private var _binding: FragmentWordListBinding? = null
    private val binding get() = _binding!!

    private val viewModel: WordListViewModel by viewModels {
        WordListViewModel.factory(requireContext())
    }

    private val reminderViewModel: ReminderViewModel by viewModels {
        ReminderViewModel.factory(requireContext())
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        reminderViewModel.onPermissionResult(granted)
        if (!granted) {
            ToastUtils.show(requireContext(), R.string.notification_permission_off)
        }
    }

    private lateinit var adapter: WordListAdapter
    private var activeDialogBinding: DialogWordEditBinding? = null
    private var activeDialogWord: Word? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentWordListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = WordListAdapter(
            onEdit = { word -> showWordDialog(word) },
            onDelete = { word -> confirmDelete(word) },
        )
        binding.wordRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.wordRecycler.adapter = adapter

        binding.swipeRefresh.setColorSchemeResources(
            R.color.blue_primary,
            R.color.orange_primary,
        )
        binding.swipeRefresh.setOnRefreshListener { viewModel.refresh() }
        binding.fabAdd.setOnClickListener { showWordDialog(null) }
        binding.btnNotificationSettings.setOnClickListener { openNotificationSettings() }

        // 页面创建时确保每日提醒已调度；ViewModel + 唯一任务名双重防重复
        reminderViewModel.ensureReminderScheduled()
        askNotificationPermissionIfNeeded()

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
                launch {
                    reminderViewModel.uiState.collect { state -> renderReminder(state) }
                }
            }
        }

        // 横竖屏重建时恢复未提交的新增/编辑弹窗草稿
        restoreWordDialog(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        reminderViewModel.refresh()
    }

    private fun render(state: WordListUiState) {
        adapter.submitList(state.words)
        binding.tvCount.text = getString(R.string.word_list_count, state.words.size)
        binding.swipeRefresh.isRefreshing = state.isRefreshing

        when {
            state.isSeeding -> {
                binding.stateLayout.showLoading("正在导入 CET-4 词库…")
            }

            state.errorMessage != null -> {
                binding.stateLayout.showError(state.errorMessage) {
                    viewModel.retry()
                }
            }

            state.isLoading && state.words.isEmpty() -> {
                binding.stateLayout.showLoading()
            }

            state.words.isEmpty() -> {
                binding.stateLayout.showEmpty(
                    title = getString(R.string.word_list_empty_title),
                    message = getString(R.string.word_list_empty_desc),
                    actionText = getString(R.string.word_add_first),
                    onAction = { showWordDialog(null) },
                )
            }

            else -> {
                binding.stateLayout.showContent()
            }
        }
    }

    /**
     * 首页提醒条：
     * - 通知权限开启且有到期单词：显示数字；
     * - 通知权限关闭：显示降级文案和“去开启”按钮；
     * - 无到期且权限正常：隐藏。
     */
    private fun renderReminder(state: ReminderUiState) {
        val show = !state.notificationsEnabled || state.dueCount > 0
        binding.reminderCard.isVisible = show

        val hasDue = state.dueCount > 0
        binding.tvReminderBadge.isVisible = hasDue
        binding.tvReminderBadge.text = if (state.dueCount > 99) "99+" else state.dueCount.toString()

        binding.tvReminderTitle.text = if (hasDue) {
            getString(R.string.reminder_due_format, state.dueCount)
        } else {
            getString(R.string.reminder_title)
        }
        binding.tvReminderFallback.isVisible = !state.notificationsEnabled
        binding.btnNotificationSettings.isVisible = !state.notificationsEnabled
    }

    /** Android 13+ 先解释再请求；同一次安装只弹一次解释框。 */
    private fun askNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return

        val granted = ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return

        val prefs = requireContext().getSharedPreferences(
            "reminder_prefs",
            Context.MODE_PRIVATE,
        )
        if (prefs.getBoolean("notification_permission_prompted", false)) return
        prefs.edit().putBoolean("notification_permission_prompted", true).apply()

        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.notification_permission_title)
            .setMessage(R.string.notification_permission_message)
            .setNegativeButton(R.string.notification_permission_later, null)
            .setPositiveButton(R.string.notification_permission_allow) { _, _ ->
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .show()
    }

    /** 权限被拒后的降级入口：直接打开本应用的系统通知设置。 */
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

    /**
     * 新增或编辑单词。
     * existing 为 null 时是新增，否则是编辑。
     * draft 只在横竖屏重建恢复时使用。
     */
    private fun showWordDialog(existing: Word?, draft: WordDialogDraft? = null) {
        val dialogBinding = DialogWordEditBinding.inflate(layoutInflater)

        dialogBinding.etSpelling.setText(draft?.spelling ?: existing?.spelling.orEmpty())
        dialogBinding.etPhonetic.setText(draft?.phonetic ?: existing?.phonetic.orEmpty())
        dialogBinding.etMeaning.setText(draft?.meaning ?: existing?.meaning.orEmpty())

        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(
                if (existing == null) R.string.word_add_title else R.string.word_edit_title
            )
            .setView(dialogBinding.root)
            .setNegativeButton(R.string.word_cancel, null)
            .setPositiveButton(R.string.word_save, null)
            .create()

        activeDialogBinding = dialogBinding
        activeDialogWord = existing
        dialog.setOnDismissListener {
            if (activeDialogBinding === dialogBinding) {
                activeDialogBinding = null
                activeDialogWord = null
            }
        }

        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val spelling = dialogBinding.etSpelling.text?.toString()?.trim().orEmpty()
                val phonetic = dialogBinding.etPhonetic.text?.toString()?.trim().orEmpty()
                val meaning = dialogBinding.etMeaning.text?.toString()?.trim().orEmpty()

                var valid = true
                if (spelling.isEmpty()) {
                    dialogBinding.tilSpelling.error = getString(R.string.word_error_spelling)
                    valid = false
                } else {
                    dialogBinding.tilSpelling.error = null
                }
                if (meaning.isEmpty()) {
                    dialogBinding.tilMeaning.error = getString(R.string.word_error_meaning)
                    valid = false
                } else {
                    dialogBinding.tilMeaning.error = null
                }
                if (!valid) return@setOnClickListener

                if (existing == null) {
                    viewModel.addWord(spelling, phonetic, meaning)
                } else {
                    viewModel.updateWord(
                        existing.copy(
                            spelling = spelling,
                            phonetic = phonetic,
                            meaning = meaning,
                        )
                    )
                }
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val dialogBinding = activeDialogBinding ?: return

        outState.putBoolean(KEY_DIALOG_OPEN, true)
        outState.putString(KEY_DRAFT_SPELLING, dialogBinding.etSpelling.text?.toString().orEmpty())
        outState.putString(KEY_DRAFT_PHONETIC, dialogBinding.etPhonetic.text?.toString().orEmpty())
        outState.putString(KEY_DRAFT_MEANING, dialogBinding.etMeaning.text?.toString().orEmpty())

        activeDialogWord?.let { word ->
            outState.putLong(KEY_EXISTING_ID, word.id)
            outState.putString(KEY_EXISTING_SPELLING, word.spelling)
            outState.putString(KEY_EXISTING_PHONETIC, word.phonetic)
            outState.putString(KEY_EXISTING_MEANING, word.meaning)
            outState.putString(KEY_EXISTING_EXAMPLE, word.example)
            outState.putInt(KEY_EXISTING_MASTERY, word.masteryLevel)
            outState.putLong(KEY_EXISTING_CREATED_AT, word.createdAt)
            outState.putInt(KEY_EXISTING_MEMORY_LEVEL, word.memoryLevel)
            outState.putLong(KEY_EXISTING_NEXT_REVIEW, word.nextReviewTime ?: -1L)
        }
    }

    /** 横竖屏重建后恢复弹窗内容；不恢复校验错误状态。 */
    private fun restoreWordDialog(savedInstanceState: Bundle?) {
        if (savedInstanceState?.getBoolean(KEY_DIALOG_OPEN, false) != true) return

        val existingId = savedInstanceState.getLong(KEY_EXISTING_ID, -1L)
        val existing = if (existingId > 0) {
            Word(
                id = existingId,
                spelling = savedInstanceState.getString(KEY_EXISTING_SPELLING).orEmpty(),
                phonetic = savedInstanceState.getString(KEY_EXISTING_PHONETIC).orEmpty(),
                meaning = savedInstanceState.getString(KEY_EXISTING_MEANING).orEmpty(),
                example = savedInstanceState.getString(KEY_EXISTING_EXAMPLE),
                masteryLevel = savedInstanceState.getInt(KEY_EXISTING_MASTERY, 0),
                createdAt = savedInstanceState.getLong(KEY_EXISTING_CREATED_AT, 0L),
                memoryLevel = savedInstanceState.getInt(KEY_EXISTING_MEMORY_LEVEL, 0),
                nextReviewTime = savedInstanceState
                    .getLong(KEY_EXISTING_NEXT_REVIEW, -1L)
                    .takeIf { it >= 0 },
            )
        } else {
            null
        }

        showWordDialog(
            existing = existing,
            draft = WordDialogDraft(
                spelling = savedInstanceState.getString(KEY_DRAFT_SPELLING).orEmpty(),
                phonetic = savedInstanceState.getString(KEY_DRAFT_PHONETIC).orEmpty(),
                meaning = savedInstanceState.getString(KEY_DRAFT_MEANING).orEmpty(),
            ),
        )
    }

    private data class WordDialogDraft(
        val spelling: String,
        val phonetic: String,
        val meaning: String,
    )

    private companion object {
        const val KEY_DIALOG_OPEN = "word_dialog_open"
        const val KEY_DRAFT_SPELLING = "word_draft_spelling"
        const val KEY_DRAFT_PHONETIC = "word_draft_phonetic"
        const val KEY_DRAFT_MEANING = "word_draft_meaning"
        const val KEY_EXISTING_ID = "word_existing_id"
        const val KEY_EXISTING_SPELLING = "word_existing_spelling"
        const val KEY_EXISTING_PHONETIC = "word_existing_phonetic"
        const val KEY_EXISTING_MEANING = "word_existing_meaning"
        const val KEY_EXISTING_EXAMPLE = "word_existing_example"
        const val KEY_EXISTING_MASTERY = "word_existing_mastery"
        const val KEY_EXISTING_CREATED_AT = "word_existing_created_at"
        const val KEY_EXISTING_MEMORY_LEVEL = "word_existing_memory_level"
        const val KEY_EXISTING_NEXT_REVIEW = "word_existing_next_review"
    }

    private fun confirmDelete(word: Word) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.word_delete_title)
            .setMessage(getString(R.string.word_delete_message, word.spelling))
            .setNegativeButton(R.string.word_cancel, null)
            .setPositiveButton(R.string.word_delete_confirm) { _, _ ->
                viewModel.deleteWord(word)
            }
            .show()
    }

    override fun onDestroyView() {
        binding.wordRecycler.adapter = null
        // 避免 Fragment view 已销毁后还持有弹窗输入控件
        activeDialogBinding = null
        activeDialogWord = null
        _binding = null
        super.onDestroyView()
    }
}
