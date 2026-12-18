package com.restroone.app.staff_dash.history.views

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.firebase.Timestamp
import com.restroone.app.R
import com.restroone.app.databinding.FragmentStaffOrderHistoryBinding
import com.restroone.app.manager_single_res_dash.adapter.ClosedOrdersAdapter
import com.restroone.app.staff_dash.billing_screens.model.CashierBillingOrderModel
import com.restroone.app.staff_dash.billing_screens.repo.CashierBillingRepository
import com.restroone.app.staff_dash.billing_screens.views.CashierSettleBillFragment
import com.restroone.app.staff_dash.history.viewModel.StaffOrderHistoryViewModel
import com.restroone.app.staff_dash.waiter_screens.table.adapter.FloorChipsAdapter
import com.restroone.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import com.restroone.app.utils.NavigationUtils
import com.restroone.app.utils.SessionManager
import kotlinx.coroutines.launch

class StaffOrderHistoryFragment : Fragment() {

    companion object {
        private const val TAG = "StaffOrderHistoryFrag"
    }

    private var _binding: FragmentStaffOrderHistoryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: StaffOrderHistoryViewModel by viewModels()
    private val sessionManager by lazy { SessionManager(requireContext()) }

    private lateinit var closedOrdersAdapter: ClosedOrdersAdapter
    private lateinit var filterAdapter: FloorChipsAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStaffOrderHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "onViewCreated: Initializing 1-Week Staff Order History")

        val managerId = sessionManager.getRestaurantId()

        setupToolbar()
        setupAdapters()
        setupSearch()
        setupSwipeRefreshAndRetry(managerId)
        setupBackPress()
        observeViewModel()

        Log.d(TAG, "Fetching 1-week completed order history for Manager ID: $managerId")
        viewModel.loadStaffOrderHistory(managerId)
    }

    private fun setupToolbar() {
        binding.staffHistoryToolbar.apply {
            tvToolbarTitle.text = "1-Week Order History"
            llSubtitleContainer.visibility = View.VISIBLE
            tvToolbarSubtitle.text = "Past 7 Days settled & completed orders"
            tvToolbarStatusTag.visibility = View.GONE
            toolbarImgNotification.visibility = View.GONE
            toolbarImgMenu.visibility = View.VISIBLE
            toolbarImgMenu.setImageResource(R.drawable.ic_arrow_back_24dp)
            toolbarImgMenu.setOnClickListener {
                handleBackPress()
            }
        }
    }

    private fun setupBackPress() {
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    handleBackPress()
                }
            }
        )
    }

    private fun handleBackPress() {
        if (parentFragmentManager.backStackEntryCount > 0) {
            parentFragmentManager.popBackStack()
        }
    }

    private fun setupSwipeRefreshAndRetry(managerId: String) {
        binding.swipeRefresh.setOnRefreshListener {
            Log.d(TAG, "Swipe-to-refresh triggered on Staff Order History")
            viewModel.loadStaffOrderHistory(managerId)
        }

        binding.includeErrorState.btnErrorRetry.setOnClickListener {
            Log.d(TAG, "Retry button clicked on Staff Order History")
            binding.includeErrorState.layoutErrorContainer.visibility = View.GONE
            viewModel.loadStaffOrderHistory(managerId)
        }
    }

    private fun setupAdapters() {
        closedOrdersAdapter = ClosedOrdersAdapter { clickedOrder ->
            Log.d(TAG, "Staff History Order clicked: ${clickedOrder.orderId}, Path: ${clickedOrder.docPath}")

            val cachedOrder = CashierBillingRepository.getCachedOrder(clickedOrder.docPath, clickedOrder.orderId)

            val cashierOrder = cachedOrder ?: CashierBillingOrderModel(
                orderId = clickedOrder.orderId,
                tableName = clickedOrder.tableName.ifEmpty { "Table" },
                orderType = clickedOrder.orderType,
                orderStatus = "PAID",
                docPath = clickedOrder.docPath,
                subtotal = clickedOrder.subtotal,
                discountAmount = clickedOrder.discount,
                grandTotal = clickedOrder.grandTotal,
                paymentMethod = clickedOrder.paymentMethod,
                timestamp = clickedOrder.timestamp ?: Timestamp.now(),
                paidAt = clickedOrder.timestamp,
                customerName = clickedOrder.customerName,
                customerPhone = clickedOrder.customerPhone,
                waiterName = clickedOrder.waiterName,
                cashierName = clickedOrder.cashierName
            )

            val settleFragment = CashierSettleBillFragment.newInstance(cashierOrder)

            val containerId = NavigationUtils.getHostContainerId(activity)
            if (containerId != 0) {
                parentFragmentManager.beginTransaction()
                    .replace(containerId, settleFragment)
                    .addToBackStack(null)
                    .commit()
            }
        }

        binding.rvStaffOrderHistory.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = closedOrdersAdapter
        }

        filterAdapter = FloorChipsAdapter { chip ->
            val originalName = if (chip.name.contains(" (")) {
                chip.name.substringBefore(" (").trim()
            } else {
                chip.name
            }
            Log.d(TAG, "Filter chip clicked: $originalName")
            viewModel.setFilterChip(originalName)
        }

        binding.rvStaffFilterChips.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            adapter = filterAdapter
        }
    }

    private fun setupSearch() {
        binding.searchBar.etSearchOrder.addTextChangedListener { text ->
            val query = text?.toString() ?: ""
            Log.v(TAG, "Searching staff history with query: '$query'")
            viewModel.searchOrders(query)
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        val currentBinding = _binding ?: return@collect
                        when (state) {
                            is ResourceUiState.Loading -> {
                                currentBinding.pbStaffHistoryLoading.visibility = View.VISIBLE
                                currentBinding.rvStaffOrderHistory.visibility = View.GONE
                                currentBinding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                                currentBinding.includeErrorState.layoutErrorContainer.visibility = View.GONE
                            }
                            is ResourceUiState.Error -> {
                                currentBinding.pbStaffHistoryLoading.visibility = View.GONE
                                currentBinding.swipeRefresh.isRefreshing = false
                                currentBinding.rvStaffOrderHistory.visibility = View.GONE
                                currentBinding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                                currentBinding.includeErrorState.layoutErrorContainer.visibility = View.VISIBLE
                                currentBinding.includeErrorState.tvErrorStateMessage.text = state.message
                            }
                            is ResourceUiState.Success -> {
                                currentBinding.pbStaffHistoryLoading.visibility = View.GONE
                                currentBinding.swipeRefresh.isRefreshing = false
                                currentBinding.includeErrorState.layoutErrorContainer.visibility = View.GONE

                                val orders = state.data
                                if (orders.isEmpty()) {
                                    currentBinding.rvStaffOrderHistory.visibility = View.GONE
                                    currentBinding.includeEmptyState.layoutEmptyContainer.visibility = View.VISIBLE
                                    currentBinding.includeEmptyState.tvEmptyStateTitle.text = "No 1-Week Orders"
                                    currentBinding.includeEmptyState.tvEmptyStateMessage.text = "No past completed orders found in the last 7 days."
                                } else {
                                    currentBinding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                                    currentBinding.rvStaffOrderHistory.visibility = View.VISIBLE
                                }

                                closedOrdersAdapter.submitList(orders)
                            }
                            else -> {}
                        }
                    }
                }

                launch {
                    viewModel.filterChips.collect { chips ->
                        if (chips.isNotEmpty()) {
                            filterAdapter.submitList(chips)
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
