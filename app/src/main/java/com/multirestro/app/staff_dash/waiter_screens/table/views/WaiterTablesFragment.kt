package com.multirestro.app.staff_dash.waiter_screens.table.views

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentWaiterTablesBinding
import com.multirestro.app.staff_dash.utils.TableDialogHelper
import com.multirestro.app.utils.NavigationUtils
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.master_dash.utils.SearchQueryManager
import com.multirestro.app.staff_dash.waiter_screens.WaiterHomeActivity
import com.multirestro.app.staff_dash.waiter_screens.table.adapter.FloorChipsAdapter
import com.multirestro.app.staff_dash.waiter_screens.table.adapter.TableCardsAdapter
import com.multirestro.app.staff_dash.waiter_screens.table.models.TableCardData
import androidx.fragment.app.activityViewModels
import com.multirestro.app.staff_dash.utils.StaffToolbarHelper
import com.multirestro.app.staff_dash.waiter_screens.table.repo.WaiterTableRepository
import com.multirestro.app.staff_dash.waiter_screens.table.repo.OrderTakingRepository
import com.multirestro.app.staff_dash.waiter_screens.table.viewModels.OrderTakingViewModel
import com.multirestro.app.staff_dash.waiter_screens.table.viewModels.WaiterTableViewModel
import com.multirestro.app.staff_dash.waiter_screens.table.models.TableStatus
import com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class WaiterTablesFragment : Fragment() {
    companion object {
        private const val TAG = "Table_Flow_Debug"
    }

    private var _binding: FragmentWaiterTablesBinding? = null
    private val binding get() = _binding!!

    private val sessionManager by lazy { SessionManager(requireContext()) }
    
    private val viewModel: WaiterTableViewModel by viewModels {
        WaiterTableViewModel.TableViewModelFactory(WaiterTableRepository())
    }

    // Shared ViewModel to store customer info before navigation
    private val orderTakingViewModel: OrderTakingViewModel by activityViewModels {
        OrderTakingViewModel.OrderViewModelFactory(OrderTakingRepository())
    }

    private lateinit var tableAdapter: TableCardsAdapter
    private lateinit var floorAdapter: FloorChipsAdapter
    private var searchManager: SearchQueryManager<TableCardData>? = null

    private val currentSearchList = mutableListOf<TableCardData>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        Log.d(TAG, "WaiterTablesFragment onCreateView layout inflation initiated.")
        _binding = FragmentWaiterTablesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "📱 WaiterTablesFragment onViewCreated lifecycle hook reached.")

        val managerId = sessionManager.getRestaurantId()
        val managerName = sessionManager.getUserName() ?: "Unknown Manager"
        Log.d(TAG, "WaiterTablesFragment Session Context: [ManagerName: $managerName | ID: $managerId]")

        setupToolbar()
        setUpRecyclerView()
        setupSearchEngine()
        setupSwipeRefreshAndRetry(managerId)
        observeViewModelData()
        setupFloorChips()

        // Load data on startup
        viewModel.loadDashboardData(managerId)
    }

    private fun setupSwipeRefreshAndRetry(managerId: String) {
        binding.swipeRefresh.setOnRefreshListener {
            Log.d(TAG, "📱 WaiterTablesFragment Swipe-to-refresh triggered.")
            viewModel.forceRefresh(managerId)
        }

        binding.includeErrorState.btnErrorRetry.setOnClickListener {
            Log.d(TAG, "📱 WaiterTablesFragment Retry button clicked.")
            binding.includeErrorState.layoutErrorContainer.visibility = View.GONE
            viewModel.forceRefresh(managerId)
        }
    }

    override fun onStart() {
        super.onStart()
        Log.v(TAG, "📱 WaiterTablesFragment onStart lifecycle visibility check triggered.")
        (activity as? WaiterHomeActivity)?.showBottomNavigation()
        (activity as? com.multirestro.app.staff_dash.billing_screens.CashierHomeActivity)?.showBottomNavigation()
    }

    private fun setupToolbar() {
        val toolbar = binding.waiterTablesToolbar
        StaffToolbarHelper.setupPrimaryHomeStaffToolbar(
            toolbar,
            sessionManager,
            getString(R.string.title_manage_tables)
        )

        if (parentFragmentManager.backStackEntryCount > 0) {
            toolbar.toolbarImgMenu.visibility = View.VISIBLE
            toolbar.toolbarImgMenu.setImageResource(R.drawable.ic_arrow_back_24dp)
            toolbar.toolbarImgMenu.setOnClickListener {
                parentFragmentManager.popBackStack()
            }
        } else {
            toolbar.toolbarImgMenu.visibility = View.GONE
        }
    }

    private fun setUpRecyclerView() {
        tableAdapter = TableCardsAdapter { table ->
            Log.d(TAG, "📱 WaiterTablesFragment Card Item selected: Table ${table.tableId}")
            navigateToOrderTaking(table)
        }
        binding.rvTableCards.adapter = tableAdapter
    }

    private fun setupFloorChips() {
        floorAdapter = FloorChipsAdapter { selectedChip ->
            Log.d(TAG, "📱 WaiterTablesFragment Floor chip clicked: Title = '${selectedChip.name}', ID = '${selectedChip.id}'")
            viewModel.setFloorFilter(selectedChip.id)
            _binding?.rvTableCards?.post {
                val b = _binding ?: return@post
                b.rvTableCards.scrollToPosition(0)
                b.appBarLayout.setExpanded(true, true)
            }
        }
        binding.rvFloorChips.adapter = floorAdapter
    }

    private fun observeViewModelData() {
        Log.d(TAG, "📱 WaiterTablesFragment Observing Unified UiState flow...")
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                var lastAutoScrolledFloorId: String? = null

                viewModel.uiState.collect { state ->
                    val b = _binding ?: return@collect

                    // 1. Loading & Swipe Refresh indicators
                    b.pbLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE
                    b.swipeRefresh.isRefreshing = state.isRefreshing

                    // 2. Error vs Content vs Empty state visibility
                    if (state.errorMessage != null) {
                        b.rvTableCards.visibility = View.GONE
                        b.includeEmptyState.root.visibility = View.GONE
                        b.includeErrorState.root.visibility = View.VISIBLE
                        b.includeErrorState.tvErrorStateMessage.text = state.errorMessage
                    } else {
                        b.includeErrorState.root.visibility = View.GONE

                        if (state.tables.isEmpty() && !state.isLoading) {
                            b.rvTableCards.visibility = View.GONE
                            b.includeEmptyState.root.visibility = View.VISIBLE
                            b.includeEmptyState.layoutEmptyContainer.visibility = View.VISIBLE

                            val searchActive = b.searchBar.etSearchOrder.text.isNotEmpty() || state.selectedFloorId != "ALL_FLOORS"

                            if (searchActive) {
                                b.includeEmptyState.tvEmptyStateTitle.text = "No Matching Tables Found"
                                b.includeEmptyState.tvEmptyStateMessage.text = "No tables match your search query or floor filter. Try resetting the filter."
                                b.includeEmptyState.btnEmptyAction.visibility = View.VISIBLE
                                b.includeEmptyState.btnEmptyAction.text = "Clear Filter"
                                b.includeEmptyState.btnEmptyAction.setOnClickListener {
                                    b.searchBar.etSearchOrder.setText("")
                                    viewModel.setFloorFilter("ALL_FLOORS")
                                }
                            } else {
                                b.includeEmptyState.tvEmptyStateTitle.text = "No Dining Tables Available"
                                b.includeEmptyState.tvEmptyStateMessage.text = "No dining tables have been created for this restaurant outlet yet."

                                val role = sessionManager.getRole().lowercase()
                                if (role.contains("owner") || role.contains("manager")) {
                                    b.includeEmptyState.btnEmptyAction.visibility = View.VISIBLE
                                    b.includeEmptyState.btnEmptyAction.text = "➕ Create Floors & Tables"
                                    b.includeEmptyState.btnEmptyAction.setOnClickListener {
                                        val containerId = com.multirestro.app.utils.NavigationUtils.getHostContainerId(activity)
                                        val targetContainer = if (containerId != 0) containerId else R.id.manager_fragmentContainer
                                        parentFragmentManager.beginTransaction()
                                            .replace(targetContainer, com.multirestro.app.manager_single_res_dash.views.TableManagementFragment())
                                            .addToBackStack("table_management")
                                            .commit()
                                    }
                                } else {
                                    b.includeEmptyState.btnEmptyAction.visibility = View.GONE
                                }
                            }
                        } else {
                            b.includeEmptyState.root.visibility = View.GONE
                            b.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                            b.rvTableCards.visibility = View.VISIBLE

                            tableAdapter.updateList(state.tables) {
                                _binding?.rvTableCards?.post {
                                    val currentBinding = _binding ?: return@post
                                    currentBinding.rvTableCards.scrollToPosition(0)
                                    currentBinding.appBarLayout.setExpanded(true, false)
                                }
                            }
                            currentSearchList.clear()
                            currentSearchList.addAll(state.tables)

                            if (b.searchBar.etSearchOrder.text.isNotEmpty()) {
                                searchManager?.refreshSearch()
                            }
                        }
                    }

                    // 3. Floors Chip List & Auto-Scroll
                    if (state.floors.isNotEmpty()) {
                        floorAdapter.submitList(state.floors)

                        val currentSelectedId = state.floors.find { it.isSelected }?.id
                        if (currentSelectedId != null && currentSelectedId != lastAutoScrolledFloorId) {
                            val selectedPos = state.floors.indexOfFirst { it.id == currentSelectedId }
                            if (selectedPos != -1) {
                                _binding?.rvFloorChips?.post {
                                    val currentBinding = _binding ?: return@post
                                    currentBinding.rvFloorChips.smoothScrollToPosition(selectedPos)
                                }
                            }
                            lastAutoScrolledFloorId = currentSelectedId
                        }
                    }
                }
            }
        }
    }

    private fun setupSearchEngine() {
        searchManager?.removeListener()
        searchManager = SearchQueryManager(
            searchEditText = binding.searchBar.etSearchOrder,
            originalList = currentSearchList,
            onResultFiltered = { filteredList ->
                Log.d(TAG, "📱 [SEARCH MANAGER] Filter constraint matched ${filteredList.size} matching table item results.")
                tableAdapter.updateList(filteredList)
            },
            filterRule = { table, query ->
                table.tableName.contains(query, ignoreCase = true) || table.tableId.contains(query, ignoreCase = true)
            }
        )
    }

    private fun navigateToOrderTaking(table: TableCardData) {
        when (table.status) {
            TableStatus.FREE -> {
                if (orderTakingViewModel.hasPrefilledCustomerDetails()) {
                    val managerId = sessionManager.getRestaurantId()
                    val custName = orderTakingViewModel.customerName.trim()
                    if (custName.isNotEmpty()) {
                        viewModel.updateTableStatus(managerId, table.floorId, table.tableId, TableStatus.OCCUPIED, custName)
                    }
                    proceedToOrderTaking(table)
                } else {
                    showCustomerInfoDialog(table)
                }
            }
            TableStatus.RESERVED -> showReservedTableDialog(table)
            else -> proceedToOrderTaking(table)
        }
    }

    private fun showCustomerInfoDialog(table: TableCardData) {
        val managerId = sessionManager.getRestaurantId()
        TableDialogHelper.showCustomerInfoDialog(
            context = requireContext(),
            inflater = layoutInflater,
            onStartOrder = { name, phone ->
                orderTakingViewModel.setCustomerDetails(name, phone, "DINE_IN")
                if (name.isNotEmpty()) {
                    viewModel.updateTableStatus(managerId, table.floorId, table.tableId, TableStatus.OCCUPIED, name)
                }
                proceedToOrderTaking(table)
            },
            onReserve = { name ->
                viewModel.updateTableStatus(managerId, table.floorId, table.tableId, TableStatus.RESERVED, name)
                Toast.makeText(requireContext(), "Table ${table.tableName} Reserved for $name", Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun showReservedTableDialog(table: TableCardData) {
        val managerId = sessionManager.getRestaurantId()
        TableDialogHelper.showReservedTableActionsDialog(
            context = requireContext(),
            inflater = layoutInflater,
            table = table,
            onStartOrder = {
                viewModel.updateTableStatus(managerId, table.floorId, table.tableId, TableStatus.OCCUPIED, table.customerName)
                proceedToOrderTaking(table)
            },
            onRelease = {
                viewModel.updateTableStatus(managerId, table.floorId, table.tableId, TableStatus.FREE)
                Toast.makeText(requireContext(), "Reservation Released", Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun proceedToOrderTaking(table: TableCardData) {
        // HIDE IMMEDIATELY to prevent flicker during fragment transition
        (activity as? WaiterHomeActivity)?.hideBottomNavigation()

        val orderTakingFragment = WaiterOrderTakingFragment().apply {
            arguments = Bundle().apply {
                putString("tableId", table.tableId)
                putString("tableName", table.tableName)
                putString("floorId", table.floorId)
                putInt("totalSeats", table.totalSeats)
                putString("status", table.status.name)
            }
        }
        val containerId = NavigationUtils.getHostContainerId(activity)
        if (containerId != 0) {
            parentFragmentManager.beginTransaction().apply {
                replace(containerId, orderTakingFragment, "WaiterOrderTakingFragment")
                addToBackStack("WaiterOrderTakingFragment")
                commit()
            }
        }
    }

    override fun onDestroyView() {
        Log.d(TAG, "📱 WaiterTablesFragment onDestroyView triggered. Cleaning up search engine components.")
        searchManager?.removeListener()
        super.onDestroyView()
        _binding = null
    }
}
