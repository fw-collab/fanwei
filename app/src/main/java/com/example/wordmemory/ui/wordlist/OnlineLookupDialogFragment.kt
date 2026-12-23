package com.example.wordmemory.ui.wordlist

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.wordmemory.R
import com.example.wordmemory.core.ui.ToastUtils
import com.example.wordmemory.databinding.DialogOnlineLookupBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

/**
 * 在线查词弹窗。
 *
 * 只有这个功能需要联网；查询结果由用户确认后才保存到本地 Room。
 */
class OnlineLookupDialogFragment : DialogFragment() {

    private var _binding: DialogOnlineLookupBinding? = null
    private val binding get() = _binding!!

    private val viewModel: OnlineLookupViewModel by viewModels {
        OnlineLookupViewModel.factory(requireContext())
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        _binding = DialogOnlineLookupBinding.inflate(LayoutInflater.from(requireContext()))
        applyListeners()

        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.word_online_title)
            .setView(binding.root)
            .setNegativeButton(R.string.word_cancel, null)
            .create()
    }

    override fun onStart() {
        super.onStart()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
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

    private fun applyListeners() {
        binding.btnOnlineSearch.setOnClickListener {
            viewModel.lookup(binding.etOnlineQuery.text?.toString().orEmpty())
        }
        binding.btnOnlineSave.setOnClickListener {
            viewModel.saveResult()
        }
        binding.etOnlineQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                viewModel.lookup(binding.etOnlineQuery.text?.toString().orEmpty())
                true
            } else {
                false
            }
        }
    }

    private fun render(state: OnlineLookupUiState) {
        if (binding.etOnlineQuery.text?.toString() != state.query && state.query.isNotBlank()) {
            binding.etOnlineQuery.setText(state.query)
            binding.etOnlineQuery.setSelection(state.query.length)
        }

        binding.btnOnlineSearch.isEnabled = !state.isLoading
        binding.onlineProgress.isVisible = state.isLoading

        binding.onlineResultContainer.isVisible = state.result != null
        state.result?.let { info ->
            binding.tvOnlineWord.text = info.word
            binding.tvOnlinePhonetic.text = info.phonetic.ifBlank { "—" }
            binding.tvOnlineDefinitions.text = info.definitions.joinToString("\n")
            binding.tvOnlineExamples.isVisible = info.examples.isNotEmpty()
            binding.tvOnlineExamples.text = getString(
                R.string.word_online_examples_format,
                info.examples.joinToString("\n"),
            )
        }

        binding.btnOnlineSave.isVisible = state.result != null
        binding.btnOnlineSave.isEnabled = state.result != null &&
            !state.isSaving && !state.saved
        binding.btnOnlineSave.text = when {
            state.saved -> getString(R.string.word_online_saved)
            state.isSaving -> getString(R.string.word_online_saving)
            else -> getString(R.string.word_online_save)
        }

        val error = state.errorMessage
        binding.tvOnlineStatus.text = when {
            state.isLoading -> getString(R.string.word_online_loading)
            error != null -> error
            else -> getString(R.string.word_online_idle)
        }
        binding.tvOnlineStatus.isVisible = state.isLoading || error != null || state.result == null
    }

    override fun onDestroy() {
        _binding = null
        super.onDestroy()
    }
}
