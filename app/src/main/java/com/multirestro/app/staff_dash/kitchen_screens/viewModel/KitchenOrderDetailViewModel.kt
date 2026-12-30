package com.multirestro.app.staff_dash.kitchen_screens.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.notifications.AppNotificationHelper
import com.multirestro.app.staff_dash.kitchen_screens.repo.KitchenOrderDetailRepository
import com.multirestro.app.staff_dash.kitchen_screens.uistate.KitchenOrderDetailUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class KitchenOrderDetailViewModel(
    private val repository: KitchenOrderDetailRepository = KitchenOrderDetailRepository()
) : ViewModel() {

    companion object {
        private const val TAG = "KitchenOrderDetailVM"
    }

    private val _detailUiState = MutableStateFlow<KitchenOrderDetailUiState>(KitchenOrderDetailUiState.Loading)
    val detailUiState: StateFlow<KitchenOrderDetailUiState> = _detailUiState.asStateFlow()

    private val _statusUpdateAction = MutableStateFlow<Result<String>?>(null)
    val statusUpdateAction: StateFlow<Result<String>?> = _statusUpdateAction.asStateFlow()

    /**
     * Connects a dedicated real-time listener to a specific order document using its full path.
     */
    fun loadOrderDetails(docPath: String) {
        Log.i(TAG, "loadOrderDetails: Initializing real-time Firestore stream for path: $docPath")
        _detailUiState.value = KitchenOrderDetailUiState.Loading

        viewModelScope.launch {
            repository.getLiveOrderDetails(docPath)
                .catch { exception ->
                    Log.e(TAG, "loadOrderDetails: Error for path: $docPath", exception)
                    _detailUiState.value = KitchenOrderDetailUiState.Error(exception)
                }
                .collect { detailedData ->
                    if (detailedData != null) {
                        _detailUiState.value = KitchenOrderDetailUiState.Success(detailedData)
                    } else {
                        _detailUiState.value = KitchenOrderDetailUiState.Error(Exception("Order ticket not found."))
                    }
                }
        }
    }

    /**
     * Updates the ticket status in Firestore and syncs accepted item quantities.
     */
    fun updateTicketStatus(docPath: String, targetStatus: String, reason: String = "") {
        Log.i(TAG, "updateTicketStatus: Request for path: $docPath, New Status: $targetStatus")

        viewModelScope.launch {
            try {
                val currentState = _detailUiState.value
                if (currentState is KitchenOrderDetailUiState.Success && targetStatus.equals("Preparing", ignoreCase = true)) {
                    repository.updateOrderItemsAndStatus(docPath, targetStatus, reason)
                } else {
                    repository.updateOrderStatus(docPath, targetStatus, reason)
                }
                _statusUpdateAction.value = Result.success(targetStatus)

                if (targetStatus.equals("Rejected", ignoreCase = true) || targetStatus.equals("Cancelled", ignoreCase = true)) {
                    val restaurantId = (currentState as? KitchenOrderDetailUiState.Success)?.orderDetails?.restaurantId ?: ""
                    if (restaurantId.isNotEmpty()) {
                        AppNotificationHelper.notifyOrderRejected(restaurantId, docPath)
                        freeTableIfRejected(docPath, restaurantId)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "updateTicketStatus: Error for path: $docPath", e)
                _statusUpdateAction.value = Result.failure(e)
            }
        }
    }

    /**
     * Rejects specific items from the order and updates Firestore.
     */
    fun rejectSpecificItems(
        docPath: String,
        remainingItems: List<com.multirestro.app.staff_dash.kitchen_screens.model.OrderDetailItem>,
        reason: String
    ) {
        viewModelScope.launch {
            try {
                repository.updateOrderWithRejectedItems(
                    docPath,
                    remainingItems.map { it.itemId },
                    reason
                )

                _statusUpdateAction.value = Result.success("Items Rejected: $reason")

                val currentState = _detailUiState.value
                val restaurantId = (currentState as? KitchenOrderDetailUiState.Success)?.orderDetails?.restaurantId ?: ""
                if (restaurantId.isNotEmpty()) {
                    AppNotificationHelper.notifyOrderRejected(restaurantId, docPath)
                    if (remainingItems.isEmpty()) {
                        freeTableIfRejected(docPath, restaurantId)
                    }
                }
            } catch (e: Exception) {
                _statusUpdateAction.value = Result.failure(e)
            }
        }
    }

    private fun freeTableIfRejected(docPath: String, restaurantId: String) {
        if (docPath.isEmpty()) return
        try {
            val pathSegments = docPath.split("/")
            val floorIdx = pathSegments.indexOf("res_floors")
            val tableIdx = pathSegments.indexOf("floor_tables")
            if (floorIdx != -1 && tableIdx != -1 && floorIdx + 1 < pathSegments.size && tableIdx + 1 < pathSegments.size) {
                val floorId = pathSegments[floorIdx + 1]
                val tableId = pathSegments[tableIdx + 1]
                if (restaurantId.isNotEmpty() && floorId.isNotEmpty() && tableId.isNotEmpty()) {
                    Log.i(TAG, "🧹 Auto-freeing table $tableId on floor $floorId because order $docPath was rejected/cancelled.")
                    val tableRepo = com.multirestro.app.staff_dash.waiter_screens.table.repo.WaiterTableRepository()
                    tableRepo.updateTableStatus(
                        managerId = restaurantId,
                        floorId = floorId,
                        tableId = tableId,
                        newStatus = com.multirestro.app.staff_dash.waiter_screens.table.models.TableStatus.FREE
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "freeTableIfRejected: Error updating table status", e)
        }
    }

    fun resetStatusActionToken() {
        _statusUpdateAction.value = null
    }
}
