package com.multirestro.app.staff_dash.billing_screens.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.multirestro.app.staff_dash.billing_screens.model.CashierBillingOrderModel
import com.multirestro.app.staff_dash.billing_screens.repo.CashierBillingRepository
import com.multirestro.app.staff_dash.billing_screens.uiState.CashierBillingUiState
import com.multirestro.app.staff_dash.waiter_screens.table.models.TableFilterData
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class CashierBillingViewModel(
    private val repository: CashierBillingRepository = CashierBillingRepository()
) : ViewModel() {

    companion object {
        private const val TAG = "CashierBillingVM"
    }

    private val _uiState = MutableStateFlow(CashierBillingUiState(isLoading = true))
    val uiState: StateFlow<CashierBillingUiState> = _uiState.asStateFlow()

    private var rawOrdersList: List<CashierBillingOrderModel> = emptyList()
    private var currentFilter: String = "All"
    private var currentSearchQuery: String = ""

    init {
        applyFilters()
    }

    private var collectionJob: Job? = null

    /**
     * Force re-triggers the real-time billing orders stream (e.g. for SwipeRefresh & Retry)
     */
    fun forceRefresh(managerId: String) {
        if (managerId.isEmpty()) return
        Log.d(TAG, "forceRefresh: Re-triggering billing stream for manager: $managerId")
        collectionJob?.cancel()
        _uiState.value = CashierBillingUiState(isRefreshing = true)
        startListeningOrders(managerId)
    }

    fun startListeningOrders(managerId: String) {
        if (managerId.isEmpty()) return
        
        if (collectionJob?.isActive == true) {
            Log.d(TAG, "Billing stream already active. Skipping restart.")
            return
        }

        if (rawOrdersList.isEmpty()) {
            _uiState.value = CashierBillingUiState(isLoading = true)
        }

        collectionJob = viewModelScope.launch {
            repository.streamBillingOrders(managerId)
                .catch { e ->
                    Log.e(TAG, "Error in orders flow stream", e)
                    _uiState.value = CashierBillingUiState(isLoading = false, isRefreshing = false, errorMessage = e.message ?: "Failed to load orders")
                }
                .collect { orders ->
                    rawOrdersList = orders
                    applyFilters()
                }
        }
    }

    fun setFilter(filterName: String) {
        currentFilter = filterName
        applyFilters()
    }

    fun searchOrders(query: String) {
        currentSearchQuery = query.trim()
        applyFilters()
    }

    private fun applyFilters() {
        val rejectedOrders = rawOrdersList.filter { order ->
            val status = order.orderStatus.uppercase()
            status == "REJECTED" || status == "CANCELLED"
        }

        // 1. Initial Data Source: Include active orders and completed orders (excluding rejected/cancelled)
        val relevantOrders = rawOrdersList.filter { order ->
            val status = order.orderStatus.uppercase()
            status != "REJECTED" && status != "CANCELLED"
        }

        // Calculate counts for chips
        val countAll = relevantOrders.count { it.orderStatus.uppercase() != "COMPLETED" }
        val countPending = relevantOrders.count { 
            val s = it.orderStatus.uppercase()
            s != "PAID" && s != "COMPLETED"
        }
        val countServed = relevantOrders.count { 
            val s = it.orderStatus.uppercase()
            s == "SERVED" || s == "BILLING"
        }
        val countTakeAway = relevantOrders.count { 
            val t = it.orderType.uppercase()
            val s = it.orderStatus.uppercase()
            (t == "TAKE_AWAY" || t == "DELIVERY") && (s != "COMPLETED")
        }
        val countPaid = relevantOrders.count { 
            val s = it.orderStatus.uppercase()
            s == "PAID" || s == "COMPLETED"
        }
        val countRejected = rejectedOrders.size

        // Ensure these are ALWAYS created even if relevantOrders is empty
        val computedFilters = listOf(
            TableFilterData("1", "All ($countAll)", currentFilter == "All"),
            TableFilterData("2", "Pending Bill ($countPending)", currentFilter == "Pending Bill"),
            TableFilterData("3", "Served ($countServed)", currentFilter == "Served"),
            TableFilterData("4", "Take Away ($countTakeAway)", currentFilter == "Take Away"),
            TableFilterData("5", "Paid Bills ($countPaid)", currentFilter == "Paid Bills"),
            TableFilterData("6", "Rejected ($countRejected)", currentFilter == "Rejected")
        )

        var filtered = when (currentFilter) {
            "Pending Bill" -> relevantOrders.filter { 
                val s = it.orderStatus.uppercase()
                s != "PAID" && s != "COMPLETED"
            }
            "Served" -> relevantOrders.filter { 
                val s = it.orderStatus.uppercase()
                s == "SERVED" || s == "BILLING"
            }
            "Take Away" -> relevantOrders.filter { 
                val t = it.orderType.uppercase()
                val s = it.orderStatus.uppercase()
                (t == "TAKE_AWAY" || t == "DELIVERY") && (s != "COMPLETED")
            }
            "Paid Bills" -> relevantOrders.filter { 
                val s = it.orderStatus.uppercase()
                s == "PAID" || s == "COMPLETED"
            }
            "Rejected" -> rejectedOrders
            else -> relevantOrders.filter { it.orderStatus.uppercase() != "COMPLETED" }
        }

        filtered = filtered.sortedWith(compareByDescending<CashierBillingOrderModel> { it.orderStatus.uppercase() == "BILLING" }.thenByDescending { it.timestamp })

        if (currentSearchQuery.isNotEmpty()) {
            filtered = filtered.filter { it.tableName.contains(currentSearchQuery, true) || it.orderId.contains(currentSearchQuery, true) }
        }

        // Send state immediately so chips show up even with 0 orders
        _uiState.value = CashierBillingUiState(
            isLoading = false,
            isRefreshing = false,
            orders = filtered,
            selectedFilter = currentFilter,
            filters = computedFilters,
            errorMessage = null
        )
    }

    /**
     * Marks a takeaway order as handed over.
     */
    fun confirmPickup(order: CashierBillingOrderModel) {
        viewModelScope.launch {
            repository.confirmTakeawayPickup(order).collect { resource ->
                // The repository listener will automatically refresh the list
            }
        }
    }

    class Factory(
        private val repository: CashierBillingRepository = CashierBillingRepository()
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(CashierBillingViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return CashierBillingViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
