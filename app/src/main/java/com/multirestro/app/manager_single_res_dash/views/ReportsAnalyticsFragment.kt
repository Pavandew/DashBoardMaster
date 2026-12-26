package com.multirestro.app.manager_single_res_dash.views

import android.app.DatePickerDialog
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentReportsAnalyticsBinding
import com.multirestro.app.manager_single_res_dash.adapter.ReportKpiAdapter
import com.multirestro.app.manager_single_res_dash.models.ReportKpiModel
import com.multirestro.app.manager_single_res_dash.settings.repo.ReportsRepository
import com.multirestro.app.manager_single_res_dash.utils.DateFilterBottomSheet
import com.multirestro.app.manager_single_res_dash.settings.viewModel.ReportsViewModel
import com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class ReportsAnalyticsFragment : Fragment() {

    companion object {
        private const val TAG = "ReportsAnalytics"
    }

    private var _binding: FragmentReportsAnalyticsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ReportsViewModel by viewModels()
    private val sessionManager by lazy { SessionManager(requireContext()) }
    private val currencyFormatter by lazy { NumberFormat.getCurrencyInstance(Locale("en", "IN")) }

    private lateinit var kpiAdapter: ReportKpiAdapter
    private var activeTimeFilter = ReportsRepository.TimeFilter.TODAY

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentReportsAnalyticsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "Navigation: Entered ReportsAnalyticsFragment")

        setupToolbar()
        setupDateFilterPicker()
        setupKpiRecyclerView()
        setupActionButtons()
        observeReportData()

        val managerId = sessionManager.getRestaurantId()
        Log.d(TAG, "Initializing report screen for managerId: '$managerId'")
        viewModel.loadReportData(managerId, ReportsRepository.TimeFilter.TODAY)
    }

    private fun setupToolbar() {
        val toolbar = binding.reportsToolbar
        val context = requireContext()
        val whiteColor = ContextCompat.getColor(context, android.R.color.white)

        toolbar.customToolbar.setBackgroundColor(ContextCompat.getColor(context, R.color.bg_main))
        toolbar.tvToolbarTitle.text = "Report & History"
        toolbar.tvToolbarTitle.setTextColor(whiteColor)

        toolbar.toolbarImgMenu.setImageResource(R.drawable.ic_arrow_back_24dp)
        toolbar.toolbarImgMenu.setColorFilter(whiteColor)
        toolbar.llSubtitleContainer.visibility = View.GONE
        toolbar.toolbarImgNotification.visibility = View.GONE

        toolbar.toolbarImgMenu.setOnClickListener {
            Log.d(TAG, "Toolbar Back clicked - popping fragment stack")
            parentFragmentManager.popBackStack()
        }
    }

    private fun setupDateFilterPicker() {
        updateFilterButtonLabels(activeTimeFilter, "Today (${getFormattedDate(0)})")

        binding.btnDateFilterPicker.setOnClickListener {
            Log.d(TAG, "Opening DateFilterBottomSheet")
            val filterBottomSheet = DateFilterBottomSheet(activeTimeFilter) { selectedFilter, isCustom ->
                val managerId = sessionManager.getRestaurantId()

                if (isCustom) {
                    showDateRangePicker { startDisplay, endDisplay, startIso, endIso ->
                        Log.i(TAG, "Custom Date Range Selected: $startDisplay to $endDisplay ($startIso to $endIso)")
                        binding.tvActiveDateFilter.text = "Custom Range"
                        binding.tvActiveDateRange.text = "Showing report for: $startDisplay - $endDisplay"
                        viewModel.loadReportData(managerId, activeTimeFilter, startIso, endIso)
                    }
                } else {
                    activeTimeFilter = selectedFilter
                    val label = when (selectedFilter) {
                        ReportsRepository.TimeFilter.TODAY -> "Today (${getFormattedDate(0)})"
                        ReportsRepository.TimeFilter.WEEK -> "This Week (Last 7 Days)"
                        ReportsRepository.TimeFilter.MONTH -> "This Month (${getFormattedMonth()})"
                    }
                    updateFilterButtonLabels(selectedFilter, label)
                    viewModel.loadReportData(managerId, selectedFilter)
                }
            }
            filterBottomSheet.show(childFragmentManager, "DATE_FILTER_SHEET")
        }
    }

    private fun updateFilterButtonLabels(filter: ReportsRepository.TimeFilter, fullLabel: String) {
        val buttonText = when (filter) {
            ReportsRepository.TimeFilter.TODAY -> "Today"
            ReportsRepository.TimeFilter.WEEK -> "This Week"
            ReportsRepository.TimeFilter.MONTH -> "This Month"
        }
        binding.tvActiveDateFilter.text = buttonText
        binding.tvActiveDateRange.text = "Showing report for: $fullLabel"
    }

    private fun setupKpiRecyclerView() {
        kpiAdapter = ReportKpiAdapter(emptyList())
        binding.rvKpiCards.apply {
            layoutManager = GridLayoutManager(requireContext(), 2)
            adapter = kpiAdapter
        }
    }

    private fun observeReportData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.reportState.collect { state ->
                    when (state) {
                        is ResourceUiState.Loading -> {
                            Log.d(TAG, "UI Update: Loading report data...")
                        }
                        is ResourceUiState.Success -> {
                            val summary = state.data
                            Log.d(TAG, "UI Update: Displaying report metrics - Total Revenue: ₹${summary.totalRevenue}, Total Orders: ${summary.totalOrders}")

                            // 1. Update KPI RecyclerView items
                            val revenueSubtitle = if (summary.totalOrders > 0) "↑ Active period sales" else "No sales recorded"
                            val orderSubtitle = if (summary.totalOrders > 0) "↑ Completed orders" else "No orders completed"

                            val kpiList = listOf(
                                ReportKpiModel(
                                    title = "Total Collection",
                                    value = formatCurrency(summary.totalRevenue),
                                    subtitle = revenueSubtitle,
                                    iconRes = R.drawable.ic_sales_report_24dp,
                                    iconTintRes = R.color.green_growth
                                ),
                                ReportKpiModel(
                                    title = "Orders Completed",
                                    value = "${summary.totalOrders} Orders",
                                    subtitle = orderSubtitle,
                                    iconRes = R.drawable.ic_history_24dp,
                                    iconTintRes = R.color.accent_blue
                                ),
                                ReportKpiModel(
                                    title = "Avg Order Value",
                                    value = formatCurrency(summary.avgOrderValue),
                                    subtitle = "Per transaction",
                                    iconRes = R.drawable.ic_payments_24dp,
                                    iconTintRes = R.color.accent_purple
                                ),
                                ReportKpiModel(
                                    title = "Total Discounts",
                                    value = formatCurrency(summary.totalDiscounts),
                                    subtitle = "Applied on bills",
                                    iconRes = R.drawable.ic_discount_24dp,
                                    iconTintRes = R.color.accent_orange
                                )
                            )
                            kpiAdapter.updateKpis(kpiList)

                            // 2. Update Payment Breakdown sub-layout
                            val paymentCard = binding.cardPaymentBreakdown
                            val hasRevenue = summary.totalRevenue > 0
                            val cashPct = if (hasRevenue) ((summary.cashAmount / summary.totalRevenue) * 100).toInt() else 0
                            val upiPct = if (hasRevenue) ((summary.upiAmount / summary.totalRevenue) * 100).toInt() else 0
                            val cardPct = if (hasRevenue) ((summary.cardAmount / summary.totalRevenue) * 100).toInt() else 0

                            paymentCard.tvCashAmount.text = "${formatCurrency(summary.cashAmount)} ($cashPct%)"
                            paymentCard.pbCashPercentage.progress = cashPct

                            paymentCard.tvUpiAmount.text = "${formatCurrency(summary.upiAmount)} ($upiPct%)"
                            paymentCard.pbUpiPercentage.progress = upiPct

                            paymentCard.tvCardAmount.text = "${formatCurrency(summary.cardAmount)} ($cardPct%)"
                            paymentCard.pbCardPercentage.progress = cardPct

                            // 3. Update Order Channels sub-layout
                            val channelsCard = binding.cardOrderChannels
                            channelsCard.tvDineInSales.text = formatCurrency(summary.dineInSales)
                            channelsCard.tvDineInOrders.text = "${summary.dineInOrders} Orders"

                            channelsCard.tvTakeawaySales.text = formatCurrency(summary.takeawaySales)
                            channelsCard.tvTakeawayOrders.text = "${summary.takeawayOrders} Orders"

                            // 4. Update Tax & Summary sub-layout
                            val taxCard = binding.cardTaxSummary
                            taxCard.tvGrossSubtotal.text = formatCurrency(summary.grossSubtotal)
                            taxCard.tvTotalGst.text = formatCurrency(summary.totalGst)
                            taxCard.tvTotalDiscountSummary.text = "- ${formatCurrency(summary.totalDiscounts)}"
                            taxCard.tvNetCollection.text = formatCurrency(summary.totalRevenue)
                        }
                        is ResourceUiState.Error -> {
                            Log.e(TAG, "UI Update: Error loading reports: ${state.message}")
                            Toast.makeText(context, state.message, Toast.LENGTH_SHORT).show()
                        }
                        else -> {}
                    }
                }
            }
        }
    }

    private fun setupActionButtons() {
        val actions = binding.layoutReportActions

        actions.btnPrintReport.setOnClickListener {
            Log.i(TAG, "Action: 'Print Summary' button clicked")
            val state = viewModel.reportState.value
            if (state is com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState.Success) {
                val resName = sessionManager.getRestaurantName().ifEmpty { "MultiRestro Outlet" }
                val filterLabel = binding.tvActiveDateFilter.text.toString()
                com.multirestro.app.utils.ReportExportHelper.printReportSummary(
                    context = requireContext(),
                    reportSummary = state.data,
                    filterLabel = filterLabel,
                    restaurantName = resName
                )
            } else {
                Toast.makeText(requireContext(), "Please wait for report data to load", Toast.LENGTH_SHORT).show()
            }
        }

        actions.btnExportReport.setOnClickListener {
            Log.i(TAG, "Action: 'Export PDF' button clicked")
            val state = viewModel.reportState.value
            if (state is com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState.Success) {
                val resName = sessionManager.getRestaurantName().ifEmpty { "MultiRestro Outlet" }
                val filterLabel = binding.tvActiveDateFilter.text.toString()
                com.multirestro.app.utils.ReportExportHelper.exportReportToPdf(
                    context = requireContext(),
                    reportSummary = state.data,
                    filterLabel = filterLabel,
                    restaurantName = resName
                )
            } else {
                Toast.makeText(requireContext(), "Please wait for report data to load", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showDateRangePicker(onRangeSelected: (startDisplay: String, endDisplay: String, startIso: String, endIso: String) -> Unit) {
        Log.d(TAG, "Opening Start DatePickerDialog")
        val calendar = Calendar.getInstance()
        DatePickerDialog(
            requireContext(),
            { _, startYear, startMonth, startDay ->
                val startCal = Calendar.getInstance().apply { set(startYear, startMonth, startDay) }

                Log.d(TAG, "Opening End DatePickerDialog")
                DatePickerDialog(
                    requireContext(),
                    { _, endYear, endMonth, endDay ->
                        val endCal = Calendar.getInstance().apply { set(endYear, endMonth, endDay) }

                        if (endCal.before(startCal)) {
                            Toast.makeText(context, "End date cannot be before start date.", Toast.LENGTH_SHORT).show()
                            return@DatePickerDialog
                        }

                        val diffMillis = endCal.timeInMillis - startCal.timeInMillis
                        val diffDays = diffMillis / (1000 * 60 * 60 * 24)

                        if (diffDays > 90) {
                            Toast.makeText(context, "Maximum custom date range allowed is 3 months (90 days).", Toast.LENGTH_LONG).show()
                            return@DatePickerDialog
                        }

                        val displaySdf = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
                        val isoSdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

                        onRangeSelected(
                            displaySdf.format(startCal.time),
                            displaySdf.format(endCal.time),
                            isoSdf.format(startCal.time),
                            isoSdf.format(endCal.time)
                        )
                    },
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH)
                ).apply {
                    setTitle("Select End Date")
                    show()
                }
            },
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH),
            calendar.get(Calendar.DAY_OF_MONTH)
        ).apply {
            setTitle("Select Start Date")
            show()
        }
    }

    private fun formatCurrency(amount: Double): String {
        return try {
            val formatted = currencyFormatter.format(amount)
            if (!formatted.startsWith("₹")) "₹ $amount" else formatted.replace("₹", "₹ ")
        } catch (e: Exception) {
            "₹ $amount"
        }
    }

    private fun getFormattedDate(daysAgo: Int): String {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -daysAgo)
        val sdf = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault())
        return sdf.format(cal.time)
    }

    private fun getFormattedMonth(): String {
        val sdf = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        return sdf.format(Date())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Log.d(TAG, "onDestroyView called")
        _binding = null
    }
}
