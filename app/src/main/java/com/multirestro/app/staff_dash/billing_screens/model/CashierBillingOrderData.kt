package com.multirestro.app.staff_dash.billing_screens.model

import com.multirestro.app.staff_dash.waiter_screens.table.models.OrderItemModel
import com.google.firebase.Timestamp
import java.io.Serializable

data class CashierBillingOrderModel(
    val orderId: String = "",
    val tableId: String = "",
    val tableName: String = "Table",
    val customerName: String = "",
    val customerPhone: String = "",
    val orderType: String = "TAKE_AWAY", // e.g. "DINE_IN", "TAKE_AWAY", "DELIVERY"
    val orderStatus: String = "SERVED", // e.g. "SERVED", "BILLING_REQUESTED", "PAID"
    val itemsSummary: String = "",
    val items: List<OrderItemModel> = emptyList(),
    val subtotal: Double = 0.0,
    val serviceChargeAmount: Double = 0.0,
    val taxAmount: Double = 0.0,
    val discountAmount: Double = 0.0,
    val grandTotal: Double = 0.0,
    @Transient val timestamp: Timestamp = Timestamp.now(),
    @Transient val paidAt: Timestamp? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val paidAtMillis: Long? = null,
    val paymentMethod: String = "",
    val waiterId: String = "", // Added to identify waiter for notifications
    val waiterName: String = "",
    val cashierName: String = "",
    val docPath: String = "" // Added to facilitate updates
) : Serializable {

    fun getTimestampDate(): java.util.Date {
        return try {
            timestamp.toDate()
        } catch (e: Exception) {
            java.util.Date(if (timestampMillis > 0) timestampMillis else System.currentTimeMillis())
        }
    }

    fun getPaidAtDate(): java.util.Date? {
        return try {
            paidAt?.toDate()
        } catch (e: Exception) {
            paidAtMillis?.let { java.util.Date(it) }
        }
    }
}
