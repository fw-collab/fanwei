package com.example.wordmemory.ui.stat

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.wordmemory.R
import com.example.wordmemory.board.BoardUiState
import com.example.wordmemory.board.BoardViewModel
import com.example.wordmemory.board.CsvExportEvent
import com.example.wordmemory.core.ui.ToastUtils
import com.example.wordmemory.core.ui.UiState
import com.example.wordmemory.databinding.FragmentHomeStatBinding
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.PercentFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 主 App 的“数据”Tab。
 *
 * 与独立看板 BoardMainActivity 复用 BoardViewModel / BoardRepository：
 * 统计卡片、近 7 天柱状图、记忆等级饼图和 CSV 导出。
 */
class HomeStatFragment : Fragment() {

    private var _binding: FragmentHomeStatBinding? = null
    private val binding get() = _binding!!

    private val viewModel: BoardViewModel by viewModels {
        BoardViewModel.factory(requireContext())
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentHomeStatBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        configureBarChart(binding.barChart)
        configurePieChart(binding.pieChart)
        binding.btnExport.setOnClickListener { viewModel.exportCsv() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state -> renderState(state) }
                }
                launch {
                    viewModel.exportEvents.collect { event -> handleExportEvent(event) }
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
        viewModel.refresh()
    }

    private fun renderState(state: UiState<BoardUiState>) {
        val content = if (state is UiState.Success) state.data else viewModel.contentState.value

        binding.btnExport.isEnabled = !content.isExporting
        binding.btnExport.text = getString(
            if (content.isExporting) R.string.stat_exporting else R.string.stat_export
        )

        when (state) {
            UiState.Loading -> binding.stateLayout.setState(state)
            UiState.Empty -> binding.stateLayout.setState(
                state = state,
                emptyTitle = getString(R.string.stat_empty_title),
                emptyMessage = getString(R.string.stat_empty_desc),
            )
            is UiState.Error -> binding.stateLayout.setState(
                state = state,
                onRetry = { viewModel.refresh() },
            )
            is UiState.Success -> {
                binding.stateLayout.setState(state)
                renderContent(state.data)
            }
        }
    }

    private fun renderContent(state: BoardUiState) {
        binding.tvTotalWords.text = state.totalWords.toString()
        binding.tvTodayReviews.text = state.todayReviews.toString()
        binding.tvWrongTotal.text = state.wrongTotal.toString()
        binding.tvAccuracy.text = state.accuracy?.let { accuracy ->
            "${(accuracy * 100).roundToInt()}%"
        } ?: "—"

        renderCharts(state)
    }

    private fun configureBarChart(chart: BarChart) {
        chart.apply {
            description.isEnabled = false
            legend.isEnabled = false
            setDrawGridBackground(false)
            setDrawBarShadow(false)
            setDrawValueAboveBar(true)
            setScaleEnabled(false)
            setPinchZoom(false)

            axisRight.isEnabled = false
            axisLeft.apply {
                axisMinimum = 0f
                granularity = 1f
                textColor = ContextCompat.getColor(context, R.color.text_secondary)
                gridColor = ContextCompat.getColor(context, R.color.divider)
                axisLineColor = ContextCompat.getColor(context, R.color.divider)
            }
            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                setDrawGridLines(false)
                granularity = 1f
                textColor = ContextCompat.getColor(context, R.color.text_secondary)
                textSize = 9f
                labelRotationAngle = -35f
                axisLineColor = ContextCompat.getColor(context, R.color.divider)
                setAvoidFirstLastClipping(true)
            }
            setExtraOffsets(4f, 12f, 4f, 20f)
        }
    }

    private fun configurePieChart(chart: PieChart) {
        chart.apply {
            description.isEnabled = false
            setUsePercentValues(true)
            setDrawHoleEnabled(true)
            holeRadius = 55f
            transparentCircleRadius = 60f
            setHoleColor(Color.TRANSPARENT)
            setCenterText("记忆等级")
            setCenterTextSize(12f)
            setCenterTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setEntryLabelColor(ContextCompat.getColor(context, R.color.text_primary))
            setEntryLabelTextSize(10f)
            setExtraOffsets(8f, 8f, 8f, 8f)

            legend.apply {
                isEnabled = true
                textColor = ContextCompat.getColor(context, R.color.text_secondary)
                textSize = 10f
                form = Legend.LegendForm.CIRCLE
                orientation = Legend.LegendOrientation.HORIZONTAL
                horizontalAlignment = Legend.LegendHorizontalAlignment.CENTER
                verticalAlignment = Legend.LegendVerticalAlignment.BOTTOM
                isWordWrapEnabled = false
                xEntrySpace = 10f
                yEntrySpace = 0f
            }
        }
    }

    private fun renderCharts(state: BoardUiState) {
        val hasBarData = state.barEntries.isNotEmpty()
        binding.barChart.isVisible = hasBarData
        binding.tvBarEmpty.isVisible = !hasBarData

        if (hasBarData) {
            val barDataSet = BarDataSet(state.barEntries, "复习次数").apply {
                colors = chartColors()
                valueTextColor = ContextCompat.getColor(requireContext(), R.color.text_primary)
                valueTextSize = 10f
                valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String = value.toInt().toString()
                }
            }
            binding.barChart.xAxis.valueFormatter = IndexAxisValueFormatter(state.barLabels)
            binding.barChart.xAxis.labelCount = state.barLabels.size
            binding.barChart.data = BarData(barDataSet).apply { barWidth = 0.55f }
            binding.barChart.setFitBars(true)
            binding.barChart.invalidate()
            binding.barChart.animateY(450)
        }

        val hasPieData = state.pieEntries.isNotEmpty()
        binding.pieChart.isVisible = hasPieData
        binding.tvPieEmpty.isVisible = !hasPieData

        if (hasPieData) {
            val pieDataSet = PieDataSet(state.pieEntries, "").apply {
                colors = chartColors()
                setDrawValues(true)
                valueTextColor = Color.WHITE
                valueTextSize = 10f
                valueFormatter = PercentFormatter(binding.pieChart)
            }
            binding.pieChart.data = PieData(pieDataSet).apply {
                setValueTextColor(Color.WHITE)
            }
            binding.pieChart.highlightValues(null)
            binding.pieChart.invalidate()
            binding.pieChart.animateY(450)
        }
    }

    /** 蓝色主色 + 橙色强调，不使用绿色。 */
    private fun chartColors(): List<Int> {
        return listOf(
            Color.parseColor("#1F5FBF"),
            Color.parseColor("#F28A2E"),
            Color.parseColor("#4A7FD1"),
            Color.parseColor("#F5A95E"),
            Color.parseColor("#174A99"),
            Color.parseColor("#C96B16"),
        )
    }

    private fun handleExportEvent(event: CsvExportEvent) {
        when (event) {
            is CsvExportEvent.Success -> {
                val message = getString(
                    R.string.stat_export_success,
                    event.recordCount,
                    event.location,
                )
                ToastUtils.show(requireContext(), message)
                Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
                    .setAction(R.string.stat_export_view) { openCsv(event.uri) }
                    .show()
            }

            is CsvExportEvent.Failure -> {
                ToastUtils.show(
                    requireContext(),
                    getString(R.string.stat_export_failed, event.message),
                )
            }
        }
    }

    private fun openCsv(uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "text/csv")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(intent, getString(R.string.stat_export_chooser)))
        } catch (e: ActivityNotFoundException) {
            ToastUtils.show(requireContext(), R.string.stat_export_no_viewer)
        } catch (e: Exception) {
            ToastUtils.show(requireContext(), R.string.stat_export_no_viewer)
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
