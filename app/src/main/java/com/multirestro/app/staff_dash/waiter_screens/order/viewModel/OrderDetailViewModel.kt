package com.multirestro.app.staff_dash.waiter_screens.order.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.multirestro.app.notifications.AppNotificationHelper
import com.multirestro.app.staff_dash.waiter_screens.order.models.ActiveOrderStatus
import com.multirestro.app.staff_dash.waiter_screens.order.models.OrderDetailExpansionUiState
import com.multirestro.app.staff_dash.waiter_screens.order.repo.OrderDetailRepository
import com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import com.multirestro.app.notifications.NotificationHelper
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

class OrderDetailViewModel(
    private val repository: OrderDetailRepository
) : ViewModel() {

    companion object {
        private const val TAG = "Order_Detail_Debug"
        private val memoryCache = java.util.concurrent.ConcurrentHashMap<String, OrderDetailExpansionUiState>()
    }

    class OrderDetailViewModelFactory(private val repository: OrderDetailRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(OrderDetailViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST") return OrderDetailViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel configuration")
        }
    }

    private val _uiState = MutableStateFlow(OrderDetailExpansionUiState())
    val uiState: StateFlow<OrderDetailExpansionUiState> = _uiState.asStateFlow()

    private var fetchJob: kotlinx.coroutines.Job? = null

    fun loadOrderSpecifications(
        managerId: String,
        orderId: String,
        docPath: String = "",
        preloadedTableName: String,
        preloadedStatus: String,
        preloadedTime: String
    ) {
        fetchJob?.cancel()

        val cacheKey = docPath.ifEmpty { orderId }
        val cachedState = memoryCache[cacheKey] ?: if (orderId.isNotEmpty()) memoryCache[orderId] else null

        if (cachedState != null && cachedState.items.isNotEmpty()) {
            Log.i(TAG, "⚡ [VIEWMODEL] Instant memory cache hit for key '$cacheKey'! Serving UI at 0ms.")
            _uiState.value = cachedState.copy(isLoading = false)
        } else {
            val initialStatus = try {
                ActiveOrderStatus.valueOf(preloadedStatus.uppercase())
            } catch (e: Exception) {
                ActiveOrderStatus.PREPARING
            }

            // Apply preloaded arguments immediately to prevent blank UI while fetching items
            _uiState.update {
                it.copy(
                    isLoading = true,
                    orderId = orderId,
                    tableName = preloadedTableName,
                    status = initialStatus,
                    timeStamp = preloadedTime
                )
            }
        }

        fetchJob = repository.fetchDetailedTicket(managerId, orderId, docPath, preloadedTableName).onEach { resource ->
            when (resource) {
                is ResourceUiState.Loading -> {
                    if (_uiState.value.items.isEmpty()) {
                        Log.d(TAG, "🏗️ [VIEWMODEL] Loading order details...")
                    }
                }
                is ResourceUiState.Success -> {
                    Log.i(TAG, "🏗️ [VIEWMODEL] Order details loaded successfully!")
                    if (cacheKey.isNotEmpty()) memoryCache[cacheKey] = resource.data
                    if (orderId.isNotEmpty()) memoryCache[orderId] = resource.data
                    _uiState.value = resource.data
                }
                is ResourceUiState.Error -> {
                    Log.e(TAG, "🏗️ [VIEWMODEL] Error loading details: ${resource.message}")
                    _uiState.update { it.copy(isLoading = false, errorMessage = resource.message) }
                }
                ResourceUiState.Idle -> {}
            }
        }.launchIn(viewModelScope)
    }

    fun finalizeOrderAsServed(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String,
        onCompletionSuccess: () -> Unit
    ) {
        // Optimistic UI update: Instantly update local state for 0ms lag
        val currentItems = _uiState.value.items.map { item ->
            if (!item.status.equals("REJECTED", ignoreCase = true)) {
                item.copy(status = "SERVED", orderedQuantity = item.quantity, readyQuantity = item.quantity)
            } else item
        }
        _uiState.update {
            it.copy(
                status = ActiveOrderStatus.SERVED,
                items = currentItems
            )
        }

        // Fire background update without setting full-page isLoading = true
        repository.updateOrderStatusToServed(managerId, floorId, tableId, orderDocId)
            .onEach { resource ->
                when (resource) {
                    is ResourceUiState.Success -> {
                        Log.i(TAG, "finalizeOrderAsServed: Firestore update confirmed.")
                        onCompletionSuccess()
                    }
                    is ResourceUiState.Error -> {
                        Log.e(TAG, "finalizeOrderAsServed: Error updating status: ${resource.message}")
                        _uiState.update { it.copy(errorMessage = resource.message) }
                    }
                    else -> {}
                }
            }
            .launchIn(viewModelScope)
    }

    fun serveSingleItem(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String,
        itemId: String,
        onCompletionSuccess: () -> Unit = {}
    ) {
        // Optimistic UI update: Instantly update item state to SERVED locally
        val updatedItems = _uiState.value.items.map { item ->
            if (item.id == itemId && !item.status.equals("REJECTED", ignoreCase = true)) {
                item.copy(status = "SERVED", readyQuantity = item.quantity, orderedQuantity = item.quantity)
            } else item
        }

        val activeNonRejected = updatedItems.filter { !it.status.equals("REJECTED", ignoreCase = true) }
        val allServed = activeNonRejected.isNotEmpty() && activeNonRejected.all { it.status.equals("SERVED", ignoreCase = true) }
        val newStatus = if (allServed) ActiveOrderStatus.SERVED else _uiState.value.status

        _uiState.update {
            it.copy(
                status = newStatus,
                items = updatedItems
            )
        }

        repository.updateSingleItemToServed(managerId, floorId, tableId, orderDocId, itemId)
            .onEach { resource ->
                when (resource) {
                    is ResourceUiState.Success -> onCompletionSuccess()
                    is ResourceUiState.Error -> _uiState.update { it.copy(errorMessage = resource.message) }
                    else -> {}
                }
            }
            .launchIn(viewModelScope)
    }

    fun finalizeOrderAsBilling(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String,
        onCompletionSuccess: () -> Unit
    ) {
        val tableName = uiState.value.tableName
        val orderId = uiState.value.orderId

        updateStatus(repository.updateOrderStatusToBilling(managerId, floorId, tableId, orderDocId)) {
            Log.d(TAG, "finalizeOrderAsBilling: Status updated to BILLING. Triggering notification logic.")
            
            val isCounter = tableId.isEmpty() || tableId == "COUNTER_ORDER" || tableId == "N/A" || floorId.isEmpty() || floorId == "N/A"
            val docPath = if (isCounter) {
                "restaurants/$managerId/active_orders/$orderDocId"
            } else {
                "restaurants/$managerId/res_floors/$floorId/floor_tables/$tableId/active_orders/$orderDocId"
            }

            // Fire notification asynchronously in background thread
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    AppNotificationHelper.notifyCashierOfBillRequest(managerId, docPath)
                } catch (e: Exception) {
                    Log.e(TAG, "finalizeOrderAsBilling: Notification failed", e)
                }
            }

            // Call completion IMMEDIATELY for instant UI navigation
            onCompletionSuccess()
        }
    }

    fun cancelActiveOrder(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String,
        reason: String = "",
        onCompletionSuccess: () -> Unit
    ) {
        Log.d(TAG, "cancelActiveOrder called for orderDocId: $orderDocId, reason: $reason")
        updateStatus(repository.cancelOrderAndReleaseTable(managerId, floorId, tableId, orderDocId, reason)) {
            onCompletionSuccess()
        }
    }

    private fun updateStatus(
        flow: kotlinx.coroutines.flow.Flow<ResourceUiState<Boolean>>,
        onCompletionSuccess: () -> Unit
    ) {
        flow.onEach { resource ->
            when (resource) {
                is ResourceUiState.Loading -> _uiState.update { it.copy(isLoading = true) }
                is ResourceUiState.Success -> {
                    // Note: We don't update local status here because we want the refresh from repo to handle it
                    // but for instant feedback we can:
                    _uiState.update { it.copy(isLoading = false) }
                    onCompletionSuccess()
                }
                is ResourceUiState.Error -> {
                    _uiState.update { it.copy(isLoading = false, errorMessage = resource.message) }
                }
                ResourceUiState.Idle -> {}
            }
        }.launchIn(viewModelScope)
    }
}
