package com.multirestro.app.staff_dash.billing_screens.views

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.multirestro.app.manager_single_res_dash.views.ManagerDashboardFragment
import com.multirestro.app.staff_dash.billing_screens.CashierHomeActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentCashierBillingBinding
import com.multirestro.app.utils.NavigationUtils
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.staff_dash.billing_screens.adapter.CashierBillingAdapter
import com.multirestro.app.staff_dash.billing_screens.model.CashierBillingOrderModel
import com.multirestro.app.staff_dash.billing_screens.uiState.CashierBillingUiState
import com.multirestro.app.staff_dash.billing_screens.viewmodel.CashierBillingViewModel
import com.multirestro.app.staff_dash.waiter_screens.table.adapter.FloorChipsAdapter
import kotlinx.coroutines.launch

class CashierBillingFragment : Fragment() {

    companion object {
        private const val TAG = "CashierBillingFragment"
    }

    private var _binding: FragmentCashierBillingBinding? = null
    private val binding get() = _binding!!

    private val sessionManager by lazy { SessionManager(requireContext()) }
    private val viewModel: CashierBillingViewModel by viewModels {
        CashierBillingViewModel.Factory()
    }

    private lateinit var ordersAdapter: CashierBillingAdapter
    private lateinit var filterAdapter: FloorChipsAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        Log.d(TAG, "onCreateView: Inflating layout for Billing screen")
        _binding = FragmentCashierBillingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "onViewCreated: Initializing Billing dashboard")

        val managerId = sessionManager.getRestaurantId()

        setupToolbar()
        setupAdapters()
        setupSearch()
        setupSwipeRefreshAndRetry(managerId)
        setupBackPress()
        observeViewModel()

        Log.d(TAG, "Fetching billing orders for Manager ID: $managerId")
        viewModel.startListeningOrders(managerId)
    }

    private fun setupSwipeRefreshAndRetry(managerId: String) {
        binding.swipeRefresh.setOnRefreshListener {
            Log.d(TAG, "Swipe-to-refresh triggered on Cashier Settlement Center")
            viewModel.forceRefresh(managerId)
        }

        binding.includeErrorState.btnErrorRetry.setOnClickListener {
            Log.d(TAG, "Retry button clicked on Cashier Settlement Center")
            binding.includeErrorState.layoutErrorContainer.visibility = View.GONE
            viewModel.forceRefresh(managerId)
        }
    }

    private fun setupToolbar() {
        com.multirestro.app.staff_dash.utils.StaffToolbarHelper.setupPrimaryHomeStaffToolbar(
            binding.billingToolbar,
            sessionManager,
            getString(R.string.title_settlement_center)
        )
        binding.billingToolbar.apply {
            toolbarImgNotification.visibility = View.VISIBLE
            toolbarImgNotification.setImageResource(R.drawable.ic_history_24dp)
            toolbarImgNotification.contentDescription = "Order History"
            toolbarImgNotification.setOnClickListener {
                Log.d(TAG, "Opening StaffOrderHistoryFragment for 1-week order history")
                val historyFragment = com.multirestro.app.staff_dash.history.views.StaffOrderHistoryFragment()
                val containerId = NavigationUtils.getHostContainerId(activity)
                if (containerId != 0) {
                    parentFragmentManager.beginTransaction()
                        .replace(containerId, historyFragment)
                        .addToBackStack("staff_order_history_flow")
                        .commit()
                }
            }

            if (parentFragmentManager.backStackEntryCount > 0) {
                toolbarImgMenu.visibility = View.VISIBLE
                toolbarImgMenu.setImageResource(R.drawable.ic_arrow_back_24dp)
                toolbarImgMenu.setOnClickListener {
                    handleBackPress()
                }
            } else {
                toolbarImgMenu.visibility = View.GONE
                toolbarImgMenu.setOnClickListener(null)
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
        } else {
            val cashierActivity = activity as? CashierHomeActivity
            if (cashierActivity != null) {
                cashierActivity.openBills()
            } else {
                val containerId = NavigationUtils.getHostContainerId(activity)
                if (containerId != 0) {
                    parentFragmentManager.beginTransaction()
                        .replace(containerId, ManagerDashboardFragment())
                        .commit()
                }
            }
        }
    }

    private fun setupAdapters() {
        ordersAdapter = CashierBillingAdapter(
            onGenerateBillClicked = { order ->
                Log.i(TAG, "Order selected for settlement: ${order.orderId} (Table: ${order.tableName})")
                navigateToSettlement(order)
            },
            onConfirmHandoverClicked = { order ->
                Log.i(TAG, "Confirming handover for order: ${order.orderId}")
                viewModel.confirmPickup(order)
            }
        )
        binding.rvCashierBillingList.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = ordersAdapter
        }

        filterAdapter = FloorChipsAdapter { chip ->
            // Extract the original name from label "Name (Count)"
            val originalName = if (chip.name.contains(" (")) {
                chip.name.substringBefore(" (").trim()
            } else {
                chip.name
            }
            Log.d(TAG, "Filter chip clicked: $originalName")
            viewModel.setFilter(originalName)
        }
        binding.rvCashierFilterChips.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
            adapter = filterAdapter
        }
    }

    private fun setupSearch() {
        binding.searchBar.etSearchOrder.addTextChangedListener { text ->
            val query = text?.toString() ?: ""
            Log.v(TAG, "Searching billing orders with query: '$query'")
            viewModel.searchOrders(query)
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    val currentBinding = _binding ?: return@collect

                    currentBinding.pbBillingLoading.visibility = if (state.isLoading && !state.isRefreshing) View.VISIBLE else View.GONE
                    currentBinding.swipeRefresh.isRefreshing = state.isRefreshing

                    if (state.errorMessage != null) {
                        currentBinding.rvCashierBillingList.visibility = View.GONE
                        currentBinding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                        currentBinding.includeErrorState.layoutErrorContainer.visibility = View.VISIBLE
                        currentBinding.includeErrorState.tvErrorStateMessage.text = state.errorMessage
                    } else {
                        currentBinding.includeErrorState.layoutErrorContainer.visibility = View.GONE

                        if (state.orders.isEmpty()) {
                            currentBinding.rvCashierBillingList.visibility = View.GONE
                            currentBinding.includeEmptyState.layoutEmptyContainer.visibility = View.VISIBLE
                            currentBinding.includeEmptyState.tvEmptyStateTitle.text = "No Bills to Settle"
                            currentBinding.includeEmptyState.tvEmptyStateMessage.text = "There are no pending or active bills in Settlement Center currently."
                        } else {
                            currentBinding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                            currentBinding.rvCashierBillingList.visibility = View.VISIBLE
                        }

                        ordersAdapter.submitList(state.orders) {
                            val activeBinding = _binding ?: return@submitList
                            if (state.orders.isNotEmpty()) {
                                activeBinding.rvCashierBillingList.post {
                                    _binding?.rvCashierBillingList?.scrollToPosition(0)
                                }
                            }
                        }
                        filterAdapter.submitList(state.filters)
                    }
                }
            }
        }
    }

    private fun navigateToSettlement(order: CashierBillingOrderModel) {
        Log.d(TAG, "Navigating to CashierSettleBillFragment for order ${order.orderId}")
        val settlementFragment = CashierSettleBillFragment.newInstance(order)
        val containerId = NavigationUtils.getHostContainerId(activity)
        if (containerId != 0) {
            parentFragmentManager.beginTransaction()
                .replace(containerId, settlementFragment)
                .addToBackStack("settlement_flow")
                .commit()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
