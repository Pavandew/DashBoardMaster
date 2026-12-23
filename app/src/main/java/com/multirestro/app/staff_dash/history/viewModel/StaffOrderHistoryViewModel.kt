package com.multirestro.app.staff_dash.history.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.manager_single_res_dash.models.CompletedOrderHistoryModel
import com.multirestro.app.manager_single_res_dash.settings.repo.ReportsRepository
import com.multirestro.app.staff_dash.waiter_screens.table.models.TableFilterData
import com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class StaffOrderHistoryViewModel : ViewModel() {

    companion object {
        private const val TAG = "StaffOrderHistoryVM"
    }

    private val repository = ReportsRepository()

    private val _uiState = MutableStateFlow<ResourceUiState<List<CompletedOrderHistoryModel>>>(ResourceUiState.Loading)
    val uiState: StateFlow<ResourceUiState<List<CompletedOrderHistoryModel>>> = _uiState.asStateFlow()

    private val _filterChips = MutableStateFlow<List<TableFilterData>>(emptyList())
    val filterChips: StateFlow<List<TableFilterData>> = _filterChips.asStateFlow()

    private var masterOrdersList: List<CompletedOrderHistoryModel> = emptyList()
    private var currentFilter: String = "All"
    private var currentQuery: String = ""
    private var streamJob: Job? = null

    /**
     * Loads past 1 week (7 days) completed orders for operational staff
     */
    fun loadStaffOrderHistory(managerId: String) {
        if (managerId.isEmpty()) return
        Log.i(TAG, "loadStaffOrderHistory: Loading 1-week completed order history for managerId: '$managerId'")
        _uiState.value = ResourceUiState.Loading

        streamJob?.cancel()
        streamJob = viewModelScope.launch {
            repository.getReportSummaryStream(managerId, ReportsRepository.TimeFilter.WEEK)
                .catch { e ->
                    Log.e(TAG, "Error fetching 1-week staff order history", e)
                    _uiState.value = ResourceUiState.Error(e.message ?: "Failed to load order history")
                }
                .collect { summary ->
                    Log.d(TAG, "Received ${summary.completedOrders.size} orders for 1-week staff history.")
                    masterOrdersList = summary.completedOrders
                    applyFiltersAndSearch()
                }
        }
    }

    fun setFilterChip(filterName: String) {
        Log.d(TAG, "setFilterChip: '$filterName'")
        currentFilter = filterName
        applyFiltersAndSearch()
    }

    fun searchOrders(query: String) {
        currentQuery = query.trim().lowercase()
        applyFiltersAndSearch()
    }

    private fun applyFiltersAndSearch() {
        val countAll = masterOrdersList.size
        val countDineIn = masterOrdersList.count { it.orderType.contains("DINE", true) }
        val countTakeaway = masterOrdersList.count { it.orderType.contains("TAKE", true) || it.orderType.contains("DELIVERY", true) }
        val countPaid = masterOrdersList.count { it.paymentMethod.isNotEmpty() && !it.paymentMethod.equals("REJECTED", true) }
        val countRejected = masterOrdersList.count { it.paymentMethod.equals("REJECTED", true) || it.itemsSummary.contains("REJECTED", true) }

        _filterChips.value = listOf(
            TableFilterData("1", "All ($countAll)", currentFilter == "All"),
            TableFilterData("2", "Dine In ($countDineIn)", currentFilter == "Dine In"),
            TableFilterData("3", "Takeaway ($countTakeaway)", currentFilter == "Takeaway"),
            TableFilterData("4", "Paid ($countPaid)", currentFilter == "Paid"),
            TableFilterData("5", "Rejected ($countRejected)", currentFilter == "Rejected")
        )

        var filtered = when (currentFilter) {
            "Dine In" -> masterOrdersList.filter { it.orderType.contains("DINE", true) }
            "Takeaway" -> masterOrdersList.filter { it.orderType.contains("TAKE", true) || it.orderType.contains("DELIVERY", true) }
            "Paid" -> masterOrdersList.filter { it.paymentMethod.isNotEmpty() && !it.paymentMethod.equals("REJECTED", true) }
            "Rejected" -> masterOrdersList.filter { it.paymentMethod.equals("REJECTED", true) || it.itemsSummary.contains("REJECTED", true) }
            else -> masterOrdersList
        }

        if (currentQuery.isNotEmpty()) {
            filtered = filtered.filter { order ->
                order.orderId.lowercase().contains(currentQuery) ||
                order.tableName.lowercase().contains(currentQuery) ||
                order.customerPhone.contains(currentQuery) ||
                order.customerName.lowercase().contains(currentQuery) ||
                order.waiterName.lowercase().contains(currentQuery) ||
                order.cashierName.lowercase().contains(currentQuery) ||
                order.paymentMethod.lowercase().contains(currentQuery) ||
                order.itemsSummary.lowercase().contains(currentQuery)
            }
        }

        _uiState.value = ResourceUiState.Success(filtered)
    }
}
