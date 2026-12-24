package com.multirestro.app.staff_dash.kitchen_screens.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.notifications.AppNotificationHelper
import com.multirestro.app.staff_dash.kitchen_screens.model.KitchenOrderDetailData
import com.multirestro.app.staff_dash.kitchen_screens.model.OrderDetailItem
import com.multirestro.app.staff_dash.kitchen_screens.repo.KitchenPreparationDetailRepository
import com.multirestro.app.staff_dash.kitchen_screens.uistate.KitchenOrderDetailUiState
import com.multirestro.app.notifications.NotificationHelper
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class KitchenPreparationDetailViewModel(
    private val repository: KitchenPreparationDetailRepository = KitchenPreparationDetailRepository()
) : ViewModel() {

    companion object {
        private const val TAG = "KitchenPrepDetailVM"
    }

    private val _rawOrderData = MutableStateFlow<KitchenOrderDetailData?>(null)
    val detailUiState: StateFlow<KitchenOrderDetailUiState> = _rawOrderData.map { data ->
        if (data == null) {
            KitchenOrderDetailUiState.Loading
        } else {
            KitchenOrderDetailUiState.Success(data)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KitchenOrderDetailUiState.Loading)

    private val _statusUpdateAction = MutableStateFlow<Result<String>?>(null)
    val statusUpdateAction: StateFlow<Result<String>?> = _statusUpdateAction.asStateFlow()

    fun initOrderData(data: KitchenOrderDetailData) {
        if (_rawOrderData.value == null) {
            _rawOrderData.value = data
        }
    }

    fun loadOrderDetails(docPath: String) {
        viewModelScope.launch {
            repository.listenToOrderDetails(docPath).collectLatest { updatedData ->
                if (updatedData != null) {
                    _rawOrderData.value = updatedData
                }
            }
        }
    }

    fun finalizeOrderToServe(docPath: String) {
        val currentData = _rawOrderData.value ?: run {
            Log.e(TAG, "finalizeOrderToServe: _rawOrderData is null for path '$docPath'")
            _statusUpdateAction.value = Result.failure(IllegalStateException("Order details not loaded yet."))
            return
        }

        // Optimistic UI update: Instantly update local state for 0ms lag
        val updatedItemsList = currentData.items.map { item ->
            item.copy(
                orderedQuantity = item.quantity,
                readyQuantity = item.quantity,
                itemStatus = "READY"
            )
        }
        _rawOrderData.value = currentData.copy(items = updatedItemsList, status = "Ready")

        viewModelScope.launch {
            try {

                val itemsMap = updatedItemsList.map { item ->
                    mapOf(
                        "itemId" to item.itemId,
                        "itemName" to item.itemName,
                        "variantName" to item.variantName,
                        "quantity" to item.quantity,
                        "orderedQuantity" to item.orderedQuantity,
                        "readyQuantity" to item.readyQuantity,
                        "price" to item.price,
                        "rowTotal" to item.rowTotal,
                        "category" to item.category,
                        "itemNote" to item.itemNote,
                        "itemStatus" to item.itemStatus
                    )
                }

                // Batch update: Update items first to ensure UI reflects completion, then update order status
                repository.updateItemsAsReady(docPath, itemsMap)
                repository.updateOrderStatusToReady(docPath)
                
                Log.i(TAG, "✅ finalizeOrderToServe success: Order '${currentData.orderId}' marked READY for path: '$docPath'")
                _statusUpdateAction.value = Result.success("Order Ready")

                // Notify Waiter
                notifyWaiter(currentData)
            } catch (e: Exception) {
                Log.e(TAG, "finalizeOrderToServe failed", e)
                _statusUpdateAction.value = Result.failure(e)
            }
        }
    }

    private suspend fun notifyWaiter(data: KitchenOrderDetailData) {
        Log.d(TAG, "notifyWaiter: Attempting to notify waiter for order ${data.orderId}. WaiterID: '${data.waiterId}', RestaurantID: '${data.restaurantId}'")
        
        if (data.waiterId.isEmpty()) {
            Log.w(TAG, "notifyWaiter: waiterId is empty. Notification cannot be sent.")
            return
        }

        AppNotificationHelper.notifyWaiterOrderReady(
            managerId = data.restaurantId,
            orderDocPath = data.docPath
        )
    }

    /**
     * Marks a set of items as ready by incrementing their readyQuantity in Firestore.
     */
    fun markItemsAsReady(docPath: String, itemsToMark: List<OrderDetailItem>) {
        val currentData = _rawOrderData.value ?: run {
            Log.e(TAG, "markItemsAsReady: _rawOrderData is null for path '$docPath'")
            _statusUpdateAction.value = Result.failure(IllegalStateException("Order details not loaded yet."))
            return
        }
        
        viewModelScope.launch {
            try {
                val updatedItemsList = currentData.items.map { originalItem ->
                    val isToMark = itemsToMark.any { it.itemId == originalItem.itemId }
                    if (isToMark) {
                        // Mark as fully ready and update ordered quantity and status
                        originalItem.copy(
                            orderedQuantity = originalItem.quantity,
                            readyQuantity = originalItem.quantity,
                            itemStatus = "READY"
                        )
                    } else {
                        originalItem
                    }
                }

                // Convert to Map for Firestore (Ensuring variantName is included)
                val itemsMap = updatedItemsList.map { item ->
                    mapOf(
                        "itemId" to item.itemId,
                        "itemName" to item.itemName,
                        "variantName" to item.variantName,
                        "quantity" to item.quantity,
                        "orderedQuantity" to item.orderedQuantity,
                        "readyQuantity" to item.readyQuantity,
                        "price" to item.price,
                        "rowTotal" to item.rowTotal,
                        "category" to item.category,
                        "itemNote" to item.itemNote,
                        "itemStatus" to item.itemStatus
                    )
                }

                repository.updateItemsAsReady(docPath, itemsMap)
                
                // Auto-Finalize Check: If all items in this order are now ready,
                // automatically move the order to READY status and notify the waiter.
                val allReady = updatedItemsList.all { it.readyQuantity >= it.quantity || it.quantity <= 0 }
                
                if (allReady) {
                    Log.i(TAG, "markItemsAsReady: All items are ready. Auto-finalizing order status.")
                    finalizeOrderToServe(docPath)
                } else {
                    Log.i(TAG, "✅ markItemsAsReady success: ${itemsToMark.size} items updated to READY for path: '$docPath'")
                    _statusUpdateAction.value = Result.success("Items Prepared")
                }
            } catch (e: Exception) {
                _statusUpdateAction.value = Result.failure(e)
            }
        }
    }

    fun resetStatusActionToken() {
        _statusUpdateAction.value = null
    }
}
