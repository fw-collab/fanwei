package com.example.wordmemory.ui.wrongbook

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.wordmemory.R
import com.example.wordmemory.board.share.WrongCardSharer
import com.example.wordmemory.core.ui.ToastUtils
import com.example.wordmemory.core.ui.UiState
import com.example.wordmemory.data.local.model.WrongWordItem
import com.example.wordmemory.databinding.FragmentWrongBookBinding
import kotlinx.coroutines.launch

/**
 * 错题本列表页。
 *
 * 列表按单词聚合错题记录，点击进入详情；移除操作在详情页完成。
 */
class WrongBookFragment : Fragment() {

    private var _binding: FragmentWrongBookBinding? = null
    private val binding get() = _binding!!

    private val viewModel: WrongBookViewModel by viewModels {
        WrongBookViewModel.factory(requireContext())
    }

    private lateinit var adapter: WrongBookAdapter
    private var isSharing = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentWrongBookBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = WrongBookAdapter(
            onClick = { item ->
                findNavController().navigate(
                    R.id.action_wrongBook_to_wrongDetail,
                    bundleOf("wordId" to item.wordId),
                )
            },
            onShare = { item -> shareCard(item) },
        )
        binding.wrongRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.wrongRecycler.adapter = adapter

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> renderState(state) }
                }
                launch {
                    viewModel.events.collect { message ->
                        ToastUtils.show(requireContext(), message)
                    }
                }
            }
        }
    }

    private fun renderState(state: UiState<WrongBookUiState>) {
        binding.stateLayout.setState(
            state = state,
            emptyTitle = getString(R.string.wrong_empty_title),
            emptyMessage = getString(R.string.wrong_empty_desc),
            onRetry = { viewModel.retry() },
        )

        if (state is UiState.Success) {
            renderContent(state.data)
        }
    }

    private fun renderContent(state: WrongBookUiState) {
        adapter.submitList(state.items)
        binding.tvCount.text = getString(R.string.wrong_book_count, state.items.size)
    }

    /** 列表页直接生成并分享当前错题的图片。 */
    private fun shareCard(item: WrongWordItem) {
        if (isSharing) return
        val activityContext = requireContext()
        isSharing = true
        adapter.setSharing(true)

        viewLifecycleOwner.lifecycleScope.launch {
            try {
                when (val result = WrongCardSharer.share(activityContext, item)) {
                    WrongCardSharer.ShareResult.Success -> Unit
                    WrongCardSharer.ShareResult.NoShareApp ->
                        ToastUtils.show(activityContext, R.string.wrong_share_no_app)
                    is WrongCardSharer.ShareResult.Failure ->
                        ToastUtils.show(activityContext, R.string.wrong_share_failed)
                }
            } finally {
                isSharing = false
                adapter.setSharing(false)
            }
        }
    }

    override fun onDestroyView() {
        binding.wrongRecycler.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
