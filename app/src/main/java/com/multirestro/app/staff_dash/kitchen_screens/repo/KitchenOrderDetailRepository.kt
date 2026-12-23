package com.multirestro.app.staff_dash.kitchen_screens.repo

import android.util.Log
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.staff_dash.kitchen_screens.model.KitchenOrderDetailData
import com.multirestro.app.staff_dash.kitchen_screens.model.OrderDetailItem
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class KitchenOrderDetailRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    private val functions = FirebaseFunctions.getInstance()

    companion object {
        private const val TAG = "KitchenDetailsRepo"
    }

    /**
     * Listens to a single order's details in real-time.
     * Includes automatic fallback checking across top-level active_orders and completed_orders
     * if a nested table path is deleted or moved.
     */
    fun getLiveOrderDetails(docPath: String): Flow<KitchenOrderDetailData?> = callbackFlow {
        if (docPath.isEmpty()) {
            trySend(null)
            close()
            return@callbackFlow
        }

        var activeListener: ListenerRegistration? = null

        fun attachListener(targetPath: String) {
            activeListener?.remove()
            Log.d(TAG, "attachListener: Subscribing to $targetPath")
            val docRef = firestore.document(targetPath)

            activeListener = docRef.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.e(TAG, "Firestore snapshot failure for $targetPath", error)
                    close(error)
                    return@addSnapshotListener
                }

                if (snapshot != null && snapshot.exists()) {
                    try {
                        val orderData = parseSnapshotToData(snapshot)
                        trySend(orderData)
                    } catch (e: Exception) {
                        Log.e(TAG, "Manual mapping failed for order details at $targetPath", e)
                        trySend(null)
                    }
                } else {
                    // If targetPath was nested table path and failed, fallback to top-level active_orders or completed_orders
                    val segments = targetPath.split("/")
                    val restaurantId = segments.getOrNull(1) ?: ""
                    val orderId = segments.lastOrNull() ?: ""

                    if (restaurantId.isNotEmpty() && orderId.isNotEmpty()) {
                        val topLevelActivePath = "restaurants/$restaurantId/${AppConstants.COLLECTION_ACTIVE_ORDERS}/$orderId"
                        val topLevelCompletedPath = "restaurants/$restaurantId/${AppConstants.COLLECTION_COMPLETED_ORDERS}/$orderId"

                        if (targetPath != topLevelActivePath && !targetPath.contains("completed_orders")) {
                            Log.w(TAG, "Document missing at $targetPath. Retrying top-level active path: $topLevelActivePath")
                            attachListener(topLevelActivePath)
                            return@addSnapshotListener
                        } else if (targetPath != topLevelCompletedPath) {
                            Log.w(TAG, "Document missing at $targetPath. Retrying completed path: $topLevelCompletedPath")
                            attachListener(topLevelCompletedPath)
                            return@addSnapshotListener
                        }
                    }
                    trySend(null)
                }
            }
        }

        attachListener(docPath)

        awaitClose { activeListener?.remove() }
    }

    private fun parseSnapshotToData(snapshot: DocumentSnapshot): KitchenOrderDetailData {
        val orderType = (snapshot.getString(AppConstants.FIELD_ORDER_TYPE) ?: snapshot.getString("order_type")) ?: AppConstants.ORDER_TYPE_DINE_IN
        val rawStatus = (snapshot.getString(AppConstants.FIELD_ORDER_STATUS) ?: snapshot.getString("order_status")) ?: AppConstants.STATUS_PENDING

        val displayStatus = when {
            rawStatus.equals(AppConstants.STATUS_PENDING, ignoreCase = true) -> "New"
            (orderType.contains("TAKE", true) || orderType.contains("DELIVERY", true)) &&
                    rawStatus.equals(AppConstants.STATUS_PAID, ignoreCase = true) -> "New"
            else -> rawStatus
        }

        val rawItems = snapshot.get(AppConstants.FIELD_ORDER_ITEMS) as? List<Map<String, Any>>
        val itemsList = rawItems?.map { item ->
            OrderDetailItem(
                itemId = item[AppConstants.FIELD_ITEM_ID] as? String ?: "",
                itemName = (item[AppConstants.FIELD_ITEM_NAME] as? String ?: item["item_name"] as? String) ?: "",
                variantName = item[AppConstants.FIELD_VARIANT_NAME] as? String ?: "",
                quantity = (item[AppConstants.FIELD_QUANTITY] as? Number)?.toInt() ?: 0,
                orderedQuantity = (item[AppConstants.FIELD_ORDERED_QTY] as? Number)?.toInt() ?: 0,
                readyQuantity = (item[AppConstants.FIELD_READY_QTY] as? Number)?.toInt() ?: 0,
                itemNote = (item[AppConstants.FIELD_ITEM_NOTE] as? String ?: item["item_note"] as? String) ?: "",
                price = (item[AppConstants.FIELD_ITEM_PRICE] as? Number)?.toInt() ?: 0,
                rowTotal = (item[AppConstants.FIELD_ROW_TOTAL] as? Number)?.toInt() ?: 0,
                category = item[AppConstants.FIELD_CATEGORY] as? String ?: "Veg",
                itemStatus = item["itemStatus"] as? String ?: "PENDING"
            )
        } ?: emptyList()

        val restaurantId = snapshot.reference.path.split("/").getOrNull(1) ?: ""

        return KitchenOrderDetailData(
            orderId = snapshot.getString(AppConstants.FIELD_ORDER_ID) ?: snapshot.getString("order_id") ?: snapshot.id,
            docPath = snapshot.reference.path,
            tableName = (snapshot.getString(AppConstants.FIELD_TABLE_NAME) ?: snapshot.getString("table_name")) ?: "Counter",
            orderStatus = rawStatus,
            status = displayStatus,
            specialNotes = (snapshot.getString(AppConstants.FIELD_SPECIAL_NOTES) ?: snapshot.getString("special_notes")) ?: "",
            orderType = orderType,
            timestamp = snapshot.getTimestamp(AppConstants.FIELD_TIMESTAMP),
            items = itemsList,
            customerName = snapshot.getString(AppConstants.FIELD_CUSTOMER_NAME) ?: "",
            customerPhone = snapshot.getString(AppConstants.FIELD_CUSTOMER_MOBILE) ?: "",
            restaurantId = restaurantId,
            waiterId = snapshot.getString(AppConstants.FIELD_WAITER_ID) ?: "",
            subtotal = snapshot.getDouble(AppConstants.FIELD_SUBTOTAL) ?: 0.0,
            gst = (snapshot.getDouble(AppConstants.FIELD_GST) ?: snapshot.getDouble(AppConstants.FIELD_TAX)) ?: 0.0,
            grandTotal = snapshot.getDouble(AppConstants.FIELD_GRAND_TOTAL) ?: 0.0,
            paymentMethod = snapshot.getString(AppConstants.FIELD_PAYMENT_METHOD) ?: ""
        )
    }

    /**
     * Updates the status of an order in Firestore.
     */
    suspend fun updateOrderStatus(docPath: String, newStatus: String, reason: String = "") {
        if (docPath.isEmpty()) return
        try {
            val firestoreStatus = if (newStatus.equals("New", ignoreCase = true)) AppConstants.STATUS_PENDING else newStatus
            val restaurantId = docPath.split("/").getOrNull(1)
                ?: throw IllegalArgumentException("Invalid order path")
            functions.getHttpsCallable("updateKitchenOrder").call(
                mapOf(
                    "restaurantId" to restaurantId,
                    "docPath" to docPath,
                    "action" to "status",
                    "orderStatus" to firestoreStatus,
                    "rejectionReason" to reason
                )
            ).await()
        } catch (e: Exception) {
            Log.e(TAG, "updateOrderStatus failure", e)
            throw e
        }
    }

    /**
     * Updates order status and syncs orderedQuantity = quantity for all items when accepted by kitchen.
     */
    suspend fun updateOrderItemsAndStatus(
        docPath: String,
        newStatus: String,
        reason: String = ""
    ) {
        if (docPath.isEmpty()) return
        val restaurantId = docPath.split("/").getOrNull(1)
            ?: throw IllegalArgumentException("Invalid order path")
        val firestoreStatus = if (newStatus.equals("New", ignoreCase = true)) AppConstants.STATUS_PENDING else newStatus
        functions.getHttpsCallable("updateKitchenOrder").call(
            mapOf(
                "restaurantId" to restaurantId,
                "docPath" to docPath,
                "action" to "status",
                "orderStatus" to firestoreStatus,
                "rejectionReason" to reason
            )
        ).await()
    }

    /**
     * Updates the order by removing specific items and updating totals.
     */
    suspend fun updateOrderWithRejectedItems(
        docPath: String,
        remainingItemIds: List<String>,
        rejectionReason: String
    ) {
        if (docPath.isEmpty()) return
        try {
            val restaurantId = docPath.split("/").getOrNull(1)
                ?: throw IllegalArgumentException("Invalid order path")
            functions.getHttpsCallable("updateKitchenOrder").call(
                mapOf(
                    "restaurantId" to restaurantId,
                    "docPath" to docPath,
                    "action" to "reject",
                    "remainingItemIds" to remainingItemIds,
                    "rejectionReason" to rejectionReason
                )
            ).await()
        } catch (e: Exception) {
            Log.e(TAG, "updateOrderWithRejectedItems failure", e)
            throw e
        }
    }
}
