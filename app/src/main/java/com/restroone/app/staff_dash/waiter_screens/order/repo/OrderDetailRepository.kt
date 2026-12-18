package com.restroone.app.staff_dash.waiter_screens.order.repo

import android.util.Log
import com.restroone.app.utils.AppConstants
import com.restroone.app.staff_dash.waiter_screens.order.models.ActiveOrderStatus
import com.restroone.app.staff_dash.waiter_screens.order.models.OrderDetailExpansionUiState
import com.restroone.app.staff_dash.waiter_screens.order.models.OrderExpandedItemData
import com.restroone.app.staff_dash.waiter_screens.table.models.OrderDataModel
import com.restroone.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import com.restroone.app.utils.RestaurantPathHelper
import com.restroone.app.utils.RestaurantActiveOrders
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctions
import com.restroone.app.utils.SessionManager
import com.restroone.app.utils.TaxCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Locale

class OrderDetailRepository(private val context: android.content.Context? = null) {

    companion object {
        private const val TAG = "Order_Detail_Debug"
    }

    private val firestore = FirebaseFirestore.getInstance()
    private val functions = FirebaseFunctions.getInstance()

    fun fetchDetailedTicket(
        managerId: String,
        orderId: String,
        docPath: String = "",
        fallbackTableName: String
    ): Flow<ResourceUiState<OrderDetailExpansionUiState>> = callbackFlow {
        Log.d(TAG, "📦 [REPO] fetchDetailedTicket() starting real-time listener for Manager: $managerId, OrderId: $orderId, DocPath: '$docPath'")
        trySend(ResourceUiState.Loading)

        var listenerRegistration: ListenerRegistration? = null

        fun listenToDocument(docRef: DocumentReference) {
            listenerRegistration?.remove()
            listenerRegistration = docRef.addSnapshotListener { document, error ->
                if (error != null) {
                    Log.e(TAG, "📦 [REPO] Snapshot listener error: ${error.message}", error)
                    trySend(ResourceUiState.Error("Failed to fetch order details: ${error.message}"))
                    return@addSnapshotListener
                }

                if (document != null && document.exists()) {
                    Log.i(TAG, "📦 [REPO] Real-time order document update received: ${document.reference.path}")
                    val orderModel = document.toObject(OrderDataModel::class.java)

                    if (orderModel != null) {
                        val formatter = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                        val orderRejectionReason = document.getString("rejectionReason") ?: ""

                        // Map food items
                        val mappedItems = orderModel.items.map { item ->
                            OrderExpandedItemData(
                                id = item.itemId,
                                name = item.itemName,
                                variantName = item.variantName,
                                quantity = item.quantity,
                                unitPrice = item.price,
                                totalPrice = if (item.rowTotal > 0) item.rowTotal else item.price * item.quantity,
                                orderedQuantity = item.orderedQuantity,
                                readyQuantity = item.readyQuantity,
                                status = item.itemStatus,
                                rejectionReason = item.rejectionReason.ifBlank { orderRejectionReason }
                            )
                        }

                        // Extract Floor ID and Table ID from reference path
                        val pathSegments = document.reference.path.split("/")
                        var extractedFloorId = ""
                        var extractedTableId = ""

                        for (i in pathSegments.indices) {
                            if (pathSegments[i] == AppConstants.COLLECTION_RES_FLOORS && i + 1 < pathSegments.size) {
                                extractedFloorId = pathSegments[i + 1]
                            }
                            if (pathSegments[i] == AppConstants.COLLECTION_TABLES && i + 1 < pathSegments.size) {
                                extractedTableId = pathSegments[i + 1]
                            }
                        }

                        // Resolve Table Display Name
                        var tableName = document.getString(AppConstants.FIELD_TABLE_NAME) ?: orderModel.tableName
                        if (tableName.isBlank() || tableName == "N/A") {
                            tableName = if (fallbackTableName.isNotBlank()) fallbackTableName else "Table"
                        }

                        // Map status string to enum
                        val isCompletedDoc = document.reference.path.contains(AppConstants.COLLECTION_COMPLETED_ORDERS)
                        val rawStatus = (document.getString(AppConstants.FIELD_ORDER_STATUS) ?: orderModel.orderStatus).uppercase().trim()
                        val status = when {
                            isCompletedDoc || rawStatus == AppConstants.STATUS_PAID || rawStatus == AppConstants.STATUS_COMPLETED || rawStatus == "SUCCESS" -> ActiveOrderStatus.PAID
                            rawStatus == AppConstants.STATUS_PENDING || rawStatus == "NEW" -> ActiveOrderStatus.PENDING
                            rawStatus == AppConstants.STATUS_PREPARING -> ActiveOrderStatus.PREPARING
                            rawStatus == AppConstants.STATUS_READY -> ActiveOrderStatus.READY
                            rawStatus == AppConstants.STATUS_SERVED -> ActiveOrderStatus.SERVED
                            rawStatus == AppConstants.STATUS_BILLING -> ActiveOrderStatus.BILLING
                            rawStatus == AppConstants.STATUS_REJECTED || rawStatus == "CANCELLED" -> ActiveOrderStatus.REJECTED
                            else -> ActiveOrderStatus.PENDING
                        }

                        val formattedTime = try {
                            formatter.format(orderModel.timestamp.toDate())
                        } catch (e: Exception) {
                            "Just Now"
                        }

                        val rawOrderId = document.getString(AppConstants.FIELD_ORDER_ID) ?: document.id
                        val customDisplayOrderId = if (rawOrderId.startsWith("#")) rawOrderId else "#$rawOrderId"

                        // Financial Totals (Excluding Rejected items)
                        val activeItems = orderModel.items.filter { !it.itemStatus.equals(AppConstants.STATUS_REJECTED, ignoreCase = true) }
                        val calculatedSubtotal = activeItems.sumOf { if (it.rowTotal > 0) it.rowTotal else it.price * it.quantity }.toDouble()

                        val sessionManager = context?.let { SessionManager(it) }
                        val label = sessionManager?.getTaxLabel() ?: "GST"
                        val rate = if (sessionManager?.isTaxEnabled() == true) sessionManager.getGstRate() else 5.0
                        val taxLabelStr = "$label (${String.format(java.util.Locale.US, "%.1f", rate)}%)"

                        val calculatedGst = calculatedSubtotal * (rate / 100.0)
                        val calculatedGrandTotal = calculatedSubtotal + calculatedGst

                        val detailPayload = OrderDetailExpansionUiState(
                            isLoading = false,
                            errorMessage = null,
                            orderId = customDisplayOrderId,
                            documentId = document.id,
                            floorId = extractedFloorId,
                            tableId = extractedTableId,
                            tableName = tableName,
                            customerName = orderModel.customerName,
                            status = status,
                            timeStamp = formattedTime,
                            items = mappedItems,
                            subtotal = calculatedSubtotal.toInt(),
                            taxLabel = taxLabelStr,
                            gstAmount = calculatedGst,
                            grandTotal = calculatedGrandTotal,
                            rejectionReason = orderRejectionReason
                        )

                        Log.i(TAG, "📦 [REPO] Emitting real-time OrderDetailExpansionUiState: Status=$status, Items=${mappedItems.size}")
                        trySend(ResourceUiState.Success(detailPayload))
                    } else {
                        Log.e(TAG, "📦 [REPO] Failed to parse OrderDataModel from snapshot.")
                        trySend(ResourceUiState.Error("Failed to parse order details"))
                    }
                } else {
                    Log.e(TAG, "📦 [REPO] Order document snapshot is null or non-existent.")
                    trySend(ResourceUiState.Error("Order document not found"))
                }
            }
        }

        CoroutineScope(Dispatchers.IO).launch {
            try {
                var targetRef: DocumentReference? = null

                // 1. Direct document lookup using exact path
                if (docPath.isNotEmpty()) {
                    val directRef = firestore.document(docPath)
                    val directSnap = directRef.get().await()
                    if (directSnap.exists()) {
                        Log.i(TAG, "📦 [REPO] Direct path target found: $docPath")
                        targetRef = directRef
                    }
                }

                // 2. Direct lookup in completed_orders
                if (targetRef == null) {
                    val completedRef = RestaurantPathHelper.getOutletDocRef(managerId)
                        .collection(AppConstants.COLLECTION_COMPLETED_ORDERS)
                        .document(orderId)
                    val completedSnap = completedRef.get().await()
                    if (completedSnap.exists()) {
                        Log.i(TAG, "📦 [REPO] Direct completed_orders target found for orderId: $orderId")
                        targetRef = completedRef
                    }
                }

                // 3. Fallback collectionGroup check
                if (targetRef == null) {
                    Log.d(TAG, "📦 [REPO] Searching active orders for '$orderId'...")
                    try {
                        val orders = RestaurantActiveOrders.getAll(firestore, managerId)
                        val targetDigits = orderId.replace("[^0-9]".toRegex(), "")
                        val matchingDoc = orders.firstOrNull { doc ->
                            val docId = doc.id
                            val storedOrderId = doc.getString(AppConstants.FIELD_ORDER_ID) ?: ""
                            val docDigits = docId.replace("[^0-9]".toRegex(), "")
                            val storedDigits = storedOrderId.replace("[^0-9]".toRegex(), "")

                            val isMatch = docId == orderId || storedOrderId == orderId ||
                                    (targetDigits.isNotEmpty() && (docDigits.endsWith(targetDigits) || storedDigits.endsWith(targetDigits)))

                            isMatch && doc.reference.path.startsWith("${AppConstants.COLLECTION_RESTAURANTS}/$managerId/")
                        }
                        if (matchingDoc != null) {
                            targetRef = matchingDoc.reference
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "📦 [REPO] Scoped fallback lookup failed: ${e.message}")
                    }
                }

                if (targetRef != null) {
                    listenToDocument(targetRef)
                } else {
                    Log.e(TAG, "📦 [REPO] Target order document for '$orderId' could not be resolved.")
                    trySend(ResourceUiState.Error("Order document not found"))
                }
            } catch (e: Exception) {
                Log.e(TAG, "📦 [REPO] Error resolving document target: ${e.message}", e)
                trySend(ResourceUiState.Error("Failed to fetch order details: ${e.message}"))
            }
        }

        awaitClose {
            Log.d(TAG, "📦 [REPO] Cleaning up real-time snapshot listener for order detail")
            listenerRegistration?.remove()
        }
    }

    fun updateOrderStatusToServed(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String
    ): Flow<ResourceUiState<Boolean>> = flow {
        Log.d(TAG, "📦 [REPO] Updating Order '$orderDocId' to SERVED and all its items...")
        emit(ResourceUiState.Loading)

        try {
            val isCounterOrder = tableId.isEmpty() || tableId == "COUNTER_ORDER" || tableId == "N/A" || floorId.isEmpty() || floorId == "N/A"

            var orderRef = if (orderDocId.contains("${AppConstants.COLLECTION_RESTAURANTS}/")) {
                firestore.document(orderDocId)
            } else if (isCounterOrder) {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            } else {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_RES_FLOORS)
                    .document(floorId)
                    .collection(AppConstants.COLLECTION_TABLES)
                    .document(tableId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            }

            var snapshot = orderRef.get().await()

            // Search only collections beneath this restaurant when a legacy path is missing.
            if (!snapshot.exists()) {
                Log.w(TAG, "📦 [REPO] Doc not found at primary path '${orderRef.path}'. Searching restaurant-scoped collections...")
                val foundDoc = RestaurantActiveOrders.getAll(firestore, managerId).firstOrNull { doc ->
                    (doc.id == orderDocId || doc.getString(AppConstants.FIELD_ORDER_ID) == orderDocId) &&
                            doc.reference.path.startsWith("${AppConstants.COLLECTION_RESTAURANTS}/$managerId/")
                }

                if (foundDoc != null) {
                    orderRef = foundDoc.reference
                    snapshot = foundDoc
                }
            }

            if (snapshot.exists()) {
                functions.getHttpsCallable("updateWaiterOrder").call(
                    mapOf(
                        "restaurantId" to managerId,
                        "docPath" to orderRef.path,
                        "action" to "served"
                    )
                ).await()
                Log.i(TAG, "📦 [REPO] Successfully updated order and items to SERVED in Firestore.")
                emit(ResourceUiState.Success(true))
            } else {
                emit(ResourceUiState.Error("Order document not found in Firestore"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "📦 [REPO] Failed updating status to SERVED", e)
            emit(ResourceUiState.Error("Failed to update status: ${e.message}"))
        }
    }.flowOn(Dispatchers.IO)

    fun updateSingleItemToServed(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String,
        itemId: String
    ): Flow<ResourceUiState<Boolean>> = flow {
        Log.d(TAG, "📦 [REPO] Updating single item '$itemId' in order '$orderDocId' to SERVED...")
        emit(ResourceUiState.Loading)

        try {
            val isCounterOrder = tableId.isEmpty() || tableId == "COUNTER_ORDER" || tableId == "N/A" || floorId.isEmpty() || floorId == "N/A"

            var orderRef = if (orderDocId.contains("${AppConstants.COLLECTION_RESTAURANTS}/")) {
                firestore.document(orderDocId)
            } else if (isCounterOrder) {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            } else {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_RES_FLOORS)
                    .document(floorId)
                    .collection(AppConstants.COLLECTION_TABLES)
                    .document(tableId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            }

            var snapshot = orderRef.get().await()

            if (!snapshot.exists()) {
                val foundDoc = RestaurantActiveOrders.getAll(firestore, managerId).firstOrNull { doc ->
                    (doc.id == orderDocId || doc.getString(AppConstants.FIELD_ORDER_ID) == orderDocId) &&
                            doc.reference.path.startsWith("${AppConstants.COLLECTION_RESTAURANTS}/$managerId/")
                }
                if (foundDoc != null) {
                    orderRef = foundDoc.reference
                    snapshot = foundDoc
                }
            }

            if (snapshot.exists()) {
                functions.getHttpsCallable("updateWaiterOrder").call(
                    mapOf(
                        "restaurantId" to managerId,
                        "docPath" to orderRef.path,
                        "action" to "served",
                        "itemId" to itemId
                    )
                ).await()
                Log.i(TAG, "📦 [REPO] Successfully updated item '$itemId' to SERVED in Firestore.")
                emit(ResourceUiState.Success(true))
            } else {
                emit(ResourceUiState.Error("Order document not found in Firestore"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "📦 [REPO] Failed updating item '$itemId' to SERVED", e)
            emit(ResourceUiState.Error("Failed to update item status: ${e.message}"))
        }
    }.flowOn(Dispatchers.IO)

    fun updateOrderStatusToBilling(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String
    ): Flow<ResourceUiState<Boolean>> = flow {
        Log.d(TAG, "📦 [REPO] Updating Order '$orderDocId' and Table '$tableId' to BILLING...")
        emit(ResourceUiState.Loading)

        try {
            val batch = firestore.batch()
            val isCounterOrder = tableId.isEmpty() || tableId == "COUNTER_ORDER" || tableId == "N/A" || floorId.isEmpty() || floorId == "N/A"

            // 1. Update Order Status
            var orderRef = if (orderDocId.contains("${AppConstants.COLLECTION_RESTAURANTS}/")) {
                firestore.document(orderDocId)
            } else if (isCounterOrder) {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            } else {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_RES_FLOORS)
                    .document(floorId)
                    .collection(AppConstants.COLLECTION_TABLES)
                    .document(tableId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            }

            val snapshot = orderRef.get().await()

            if (!snapshot.exists()) {
                val foundDoc = RestaurantActiveOrders.getAll(firestore, managerId).firstOrNull { doc ->
                    (doc.id == orderDocId || doc.getString(AppConstants.FIELD_ORDER_ID) == orderDocId) &&
                            doc.reference.path.startsWith("${AppConstants.COLLECTION_RESTAURANTS}/$managerId/")
                }

                if (foundDoc != null) {
                    orderRef = foundDoc.reference
                }
            }

            batch.update(orderRef, AppConstants.FIELD_ORDER_STATUS, ActiveOrderStatus.BILLING.name)

            // 2. Update Table Status to BILLING (Only for table orders)
            if (!isCounterOrder) {
                val tableRef = RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_RES_FLOORS)
                    .document(floorId)
                    .collection(AppConstants.COLLECTION_TABLES)
                    .document(tableId)

                batch.update(tableRef, AppConstants.FIELD_STATUS, AppConstants.STATUS_BILLING)
            }

            batch.commit().await()
            Log.i(TAG, "📦 [REPO] Successfully updated Order and Table to BILLING in Firestore.")
            emit(ResourceUiState.Success(true))
        } catch (e: Exception) {
            Log.e(TAG, "📦 [REPO] Failed updating status to BILLING", e)
            emit(ResourceUiState.Error("Failed to update status: ${e.message}"))
        }
    }.flowOn(Dispatchers.IO)

    private fun updateStatus(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String,
        newStatus: ActiveOrderStatus
    ): Flow<ResourceUiState<Boolean>> = flow {
        Log.d(TAG, "📦 [REPO] Updating Order '$orderDocId' to ${newStatus.name}...")
        emit(ResourceUiState.Loading)

        try {
            var orderRef = if (orderDocId.contains("${AppConstants.COLLECTION_RESTAURANTS}/")) {
                firestore.document(orderDocId)
            } else {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_RES_FLOORS)
                    .document(floorId)
                    .collection(AppConstants.COLLECTION_TABLES)
                    .document(tableId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            }

            orderRef.update(AppConstants.FIELD_ORDER_STATUS, newStatus.name).await()
            Log.i(TAG, "📦 [REPO] Successfully updated order status to ${newStatus.name} in Firestore.")
            emit(ResourceUiState.Success(true))
        } catch (e: Exception) {
            Log.e(TAG, "📦 [REPO] Failed updating status to ${newStatus.name}", e)
            emit(ResourceUiState.Error("Failed to update order status: ${e.message}"))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun getCashierTokens(managerId: String): List<String> {
        return try {
            val snapshot = firestore.collection(AppConstants.COLLECTION_USERS)
                .document(managerId)
                .collection(AppConstants.COLLECTION_STAFF)
                .whereEqualTo(AppConstants.FIELD_RESTAURANT_ID, managerId)
                .whereIn(AppConstants.FIELD_ROLE, listOf("billing", "cashier", "Billing", "Cashier"))
                .get()
                .await()

            snapshot.documents.mapNotNull { it.getString(AppConstants.FIELD_FCM_TOKEN) }
        } catch (e: Exception) {
            Log.e(TAG, "📦 [REPO] Error fetching cashier tokens", e)
            emptyList()
        }
    }

    fun cancelOrderAndReleaseTable(
        managerId: String,
        floorId: String,
        tableId: String,
        orderDocId: String,
        cancellationReason: String = ""
    ): Flow<ResourceUiState<Boolean>> = flow {
        Log.d(TAG, "📦 [REPO] Cancelling Order '$orderDocId' and releasing table '$tableId'...")
        emit(ResourceUiState.Loading)

        try {
            val isCounterOrder = tableId.isEmpty() || tableId == "COUNTER_ORDER" || tableId == "N/A" || floorId.isEmpty() || floorId == "N/A"
            val batch = firestore.batch()

            var orderRef = if (orderDocId.contains("${AppConstants.COLLECTION_RESTAURANTS}/")) {
                firestore.document(orderDocId)
            } else if (isCounterOrder) {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            } else {
                RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_RES_FLOORS)
                    .document(floorId)
                    .collection(AppConstants.COLLECTION_TABLES)
                    .document(tableId)
                    .collection(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .document(orderDocId)
            }

            val updates = mutableMapOf<String, Any>(
                AppConstants.FIELD_ORDER_STATUS to AppConstants.STATUS_REJECTED
            )
            if (cancellationReason.isNotEmpty()) {
                updates[AppConstants.FIELD_REJECTION_REASON] = cancellationReason
            }

            batch.set(orderRef, updates, com.google.firebase.firestore.SetOptions.merge())

            // Release table status to FREE
            if (!isCounterOrder) {
                val tableRef = RestaurantPathHelper.getOutletDocRef(managerId)
                    .collection(AppConstants.COLLECTION_RES_FLOORS)
                    .document(floorId)
                    .collection(AppConstants.COLLECTION_TABLES)
                    .document(tableId)

                batch.set(tableRef, mapOf(
                    AppConstants.FIELD_STATUS to AppConstants.STATUS_FREE,
                    AppConstants.FIELD_CUSTOMER_NAME_TABLE to "",
                    AppConstants.FIELD_CURRENT_BILL to ""
                ), com.google.firebase.firestore.SetOptions.merge())
            }

            batch.commit().await()
            Log.i(TAG, "📦 [REPO] Successfully cancelled Order '$orderDocId' and released Table '$tableId'")
            emit(ResourceUiState.Success(true))
        } catch (e: Exception) {
            Log.e(TAG, "📦 [REPO] Failed cancelling order", e)
            emit(ResourceUiState.Error(e.message ?: "Failed to cancel order"))
        }
    }.flowOn(Dispatchers.IO)
}