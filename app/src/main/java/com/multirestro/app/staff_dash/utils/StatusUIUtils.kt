package com.multirestro.app.staff_dash.utils

import android.content.Context
import android.content.res.ColorStateList
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.multirestro.app.R
import com.multirestro.app.staff_dash.waiter_screens.order.models.ActiveOrderStatus
import com.multirestro.app.utils.AppConstants

import com.google.android.material.card.MaterialCardView

object StatusUIUtils {

    /**
     * Applies the standard label, background, and color for a specific order status.
     * Centralizes the UI look for Waiter, Kitchen, and Cashier screens.
     */
    fun applyStatusUI(
        context: Context,
        textView: TextView,
        status: ActiveOrderStatus,
        tableName: String = "",
        cardView: MaterialCardView? = null
    ) {
        val isCounter = tableName.contains("Counter", ignoreCase = true) ||
                tableName.contains("Takeaway", ignoreCase = true) ||
                tableName.contains("Express", ignoreCase = true)

        val label: String
        val bgColor: Int
        val textColor: Int

        when (status) {
            ActiveOrderStatus.PENDING -> {
                label = "• Pending"
                bgColor = R.color.light_golden      // Amber/Yellow Background
                textColor = R.color.brown             // Darker Golden/Amber text
            }
            ActiveOrderStatus.PREPARING -> {
                label = "• Preparing"
                bgColor = R.color.status_reserved_bg // Light Orange
                textColor = R.color.status_reserved    // Orange
            }
            ActiveOrderStatus.READY -> {
                label = if (isCounter) "• Ready for Pickup" else "• Ready"
                bgColor = R.color.status_free_bg          
                textColor = R.color.status_free           
            }
            ActiveOrderStatus.SERVED -> {
                label = if (isCounter) "• Handed Over" else "• Served"
                bgColor = if (isCounter) R.color.light_green else R.color.bg_light_purple           
                textColor = if (isCounter) R.color.dark_green else R.color.accent_purple       
            }
            ActiveOrderStatus.BILLING -> {
                label = "• Billing"
                bgColor = R.color.status_billing_bg       
                textColor = R.color.status_billing        
            }
            ActiveOrderStatus.PAID -> {
                label = "• Paid"
                bgColor = R.color.light_green             
                textColor = R.color.dark_green                
            }
            ActiveOrderStatus.REJECTED -> {
                label = "• Rejected"
                bgColor = R.color.status_occupied_label_bg
                textColor = R.color.red_alert
            }
        }

        applyUI(context, textView, label, bgColor, textColor, cardView)
    }

    /**
     * Helper to apply raw values (useful for custom labels like in Cashier screen)
     */
    fun applyUI(
        context: Context,
        textView: TextView,
        label: String,
        bgColorRes: Int,
        textColorRes: Int,
        cardView: MaterialCardView? = null
    ) {
        textView.text = label
        val colorInt = ContextCompat.getColor(context, bgColorRes)
        val textColorInt = ContextCompat.getColor(context, textColorRes)

        textView.setBackgroundResource(R.drawable.bg_status_preparing)
        textView.backgroundTintList = ColorStateList.valueOf(colorInt)
        textView.setTextColor(textColorInt)

        if (cardView != null) {
            val isPaid = label.contains("Paid", ignoreCase = true) || label.contains("Completed", ignoreCase = true)
            if (isPaid) {
                cardView.setCardBackgroundColor(android.graphics.Color.parseColor("#F0FDF4"))
                cardView.strokeColor = android.graphics.Color.parseColor("#BBF7D0")
            } else {
                cardView.setCardBackgroundColor(android.graphics.Color.parseColor("#F8FAFC"))
                cardView.strokeColor = android.graphics.Color.parseColor("#E2E8F0")
            }
            cardView.strokeWidth = (1.5f * context.resources.displayMetrics.density).toInt()
        }
    }

    /**
     * Overload for String status (handy for Kitchen/Cashier screens)
     */
    fun applyStatusUI(
        context: Context,
        textView: TextView,
        statusStr: String?,
        tableName: String = "",
        cardView: MaterialCardView? = null
    ) {
        val isCounter = tableName.contains("Counter", ignoreCase = true) ||
                tableName.contains("Takeaway", ignoreCase = true) ||
                tableName.contains("Take Away", ignoreCase = true) ||
                tableName.contains("Express", ignoreCase = true) ||
                tableName.contains("Delivery", ignoreCase = true)

        val normalized = statusStr?.uppercase()?.trim() ?: ""
        
        // Handle custom cashier/kitchen statuses first
        when {
            normalized == "COMPLETED" -> {
                applyUI(context, textView, if (isCounter) "HANDED OVER" else "COMPLETED", R.color.light_green, R.color.dark_green, cardView)
                return
            }
            normalized == "HANDED_OVER" || normalized == "HANDED OVER" -> {
                applyUI(context, textView, "HANDED OVER", R.color.light_green, R.color.dark_green, cardView)
                return
            }
            normalized == "PAID" -> {
                applyUI(context, textView, if (isCounter) "PAID - PENDING PICKUP" else "PAID", R.color.light_green, R.color.dark_green, cardView)
                return
            }
            normalized == "BILLING" || normalized == "BILLING_REQUESTED" -> {
                applyUI(context, textView, "READY FOR BILL", R.color.status_reserved_bg, R.color.status_reserved, cardView)
                return
            }
            normalized == "SERVED" && isCounter -> {
                applyUI(context, textView, "HANDED OVER", R.color.light_green, R.color.dark_green, cardView)
                return
            }
            normalized == "SERVED" -> {
                applyUI(context, textView, "SERVED", R.color.bg_light_purple, R.color.accent_purple, cardView)
                return
            }
            normalized == "READY" && isCounter -> {
                applyUI(context, textView, "READY FOR PICKUP", R.color.status_free_bg, R.color.status_free, cardView)
                return
            }
            normalized == "PENDING" && isCounter -> {
                applyUI(context, textView, "TAKE AWAY - UNPAID", R.color.bg_light_blue, R.color.primary_blue, cardView)
                return
            }
            normalized == "RUNNING" || normalized == "ACTIVE" -> {
                applyUI(context, textView, "RUNNING BILL", R.color.bg_light_blue, R.color.primary_blue, cardView)
                return
            }
        }

        val statusEnum = when (normalized) {
            AppConstants.STATUS_PENDING, "NEW" -> ActiveOrderStatus.PENDING
            AppConstants.STATUS_PREPARING -> ActiveOrderStatus.PREPARING
            AppConstants.STATUS_READY -> ActiveOrderStatus.READY
            AppConstants.STATUS_SERVED -> ActiveOrderStatus.SERVED
            AppConstants.STATUS_PAID, "SUCCESS" -> ActiveOrderStatus.PAID
            AppConstants.STATUS_REJECTED, "CANCELLED" -> ActiveOrderStatus.REJECTED
            else -> ActiveOrderStatus.PENDING
        }
        applyStatusUI(context, textView, statusEnum, tableName, cardView)
    }

    fun applyStatusUI(
        context: Context,
        textView: TextView,
        status: ActiveOrderStatus,
        cardView: MaterialCardView?
    ) {
        applyStatusUI(context, textView, status, "", cardView)
    }

    fun applyStatusUI(
        context: Context,
        textView: TextView,
        statusStr: String?,
        cardView: MaterialCardView?
    ) {
        applyStatusUI(context, textView, statusStr, "", cardView)
    }

    /**
     * Specialized UI application for the Cashier/Billing dashboard.
     * Handles complex combined labels like "PAID - PENDING PICKUP".
     */
    fun applyCashierStatusUI(
        context: Context,
        textView: TextView,
        status: String,
        isCounterOrder: Boolean
    ) {
        val normalized = status.uppercase().trim()

        when {
            normalized == "REJECTED" || normalized == "CANCELLED" -> {
                applyUI(context, textView, "ORDER REJECTED", R.color.status_occupied_label_bg, R.color.red_alert)
            }
            normalized == "COMPLETED" -> {
                applyUI(context, textView, "HANDED OVER", R.color.light_green, R.color.dark_green)
            }
            isCounterOrder && normalized == "PAID" -> {
                applyUI(context, textView, "PAID - PENDING PICKUP", R.color.light_green, R.color.dark_green)
            }
            isCounterOrder && (normalized == "PENDING" || normalized == "PREPARING" || normalized == "READY") -> {
                applyUI(context, textView, "COUNTER - UNPAID", R.color.bg_light_blue, R.color.primary_blue)
            }
            normalized == "PAID" -> {
                applyUI(context, textView, "PAID", R.color.light_green, R.color.dark_green)
            }
            normalized == "BILLING" || normalized == "BILLING_REQUESTED" -> {
                applyUI(context, textView, "BILL REQUESTED", R.color.status_reserved_bg, R.color.status_reserved)
            }
            normalized == "SERVED" -> {
                applyUI(context, textView, "EATING / SERVED", R.color.bg_light_purple, R.color.accent_purple)
            }
            normalized == "PREPARING" -> {
                applyUI(context, textView, "COOKING IN KITCHEN", R.color.status_reserved_bg, R.color.status_reserved)
            }
            normalized == "PENDING" -> {
                applyUI(context, textView, "ORDER PENDING", R.color.status_reserved_bg, R.color.status_reserved)
            }
            else -> {
                applyUI(context, textView, "RUNNING BILL", R.color.bg_light_blue, R.color.primary_blue)
            }
        }
    }

    /**
     * Specifically for individual items in an order (no background bubble).
     */
    fun applyItemStatusUI(
        context: Context,
        textView: TextView,
        status: String,
        isNewAddition: Boolean = false,
        delta: Int = 0,
        isCounter: Boolean = false
    ) {
        val colorRes: Int
        val label: String

        when {
            status.equals("REJECTED", true) -> {
                label = "Rejected by Chef"
                colorRes = R.color.red_alert
                textView.visibility = View.VISIBLE
            }
            status.equals("PAID", true) || status.equals("COMPLETED", true) -> {
                label = if (isCounter) "• Paid & Fulfilled" else "• Item Paid"
                colorRes = R.color.dark_green
                textView.visibility = View.VISIBLE
            }
            status.equals("SERVED", true) || status.equals("HANDED_OVER", true) -> {
                label = if (isCounter) "• Handed Over" else "• Served"
                colorRes = R.color.accent_purple
                textView.visibility = View.VISIBLE
            }
            status.equals("READY", true) -> {
                label = if (isCounter) "• Ready for Pickup" else "• Ready to Serve"
                colorRes = R.color.status_free
                textView.visibility = View.VISIBLE
            }
            status.equals("PREPARING", true) -> {
                label = "• Preparing in Kitchen"
                colorRes = R.color.status_reserved
                textView.visibility = View.VISIBLE
            }
            isNewAddition || delta > 0 -> {
                label = if (delta > 1) "• $delta New Items Added" else "• New Item Added"
                colorRes = R.color.status_occupied
                textView.visibility = View.VISIBLE
            }
            else -> {
                label = "• Sent to Kitchen"
                colorRes = R.color.search_bar_hint
                textView.visibility = View.VISIBLE
            }
        }

        textView.text = label
        textView.setTextColor(ContextCompat.getColor(context, colorRes))
        textView.background = null // Remove any background bubble for items
    }

    /**
     * Centralized color provider for Table status UI.
     * Returns a Pair of (Background Color String, Text Color String)
     */
    fun getTableStatusColors(status: String): Pair<String, String> {
        return when (status.uppercase().trim()) {
            "AVAILABLE", "FREE" -> "#112B1B" to "#4CAF50"  // Dark Green BG, Light Green Text
            "OCCUPIED" -> "#3E2006" to "#FF9800"          // Dark Orange BG, Light Orange Text
            "RESERVED" -> "#2C123D" to "#BA68C8"          // Dark Purple BG, Light Purple Text
            "BILLING" -> "#0D2339" to "#2196F3"           // Dark Blue BG, Light Blue Text
            else -> "#321111" to "#E57373"                // Dark Red BG, Light Red Text
        }
    }
}
