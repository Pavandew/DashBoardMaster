package com.multirestro.app.notifications.alert

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.staff_dash.billing_screens.model.CashierBillingOrderModel
import com.multirestro.app.staff_dash.billing_screens.repo.CashierBillingRepository
import com.multirestro.app.staff_dash.billing_screens.views.CashierSettleBillFragment
import com.multirestro.app.staff_dash.kitchen_screens.model.KitchenOrderDetailData
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenOrderDetailFragment
import com.multirestro.app.staff_dash.waiter_screens.order.views.OrderDetailExpansionFragment
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.NavigationUtils
import com.multirestro.app.utils.SessionManager

object NotificationUIHelper {

    private const val TAG = "NotificationUIHelper"

    /**
     * Attaches swipe-left-to-delete gesture helper to the notifications RecyclerView.
     */
    fun attachSwipeToDelete(
        context: Context,
        recyclerView: RecyclerView,
        adapter: NotificationAdapter,
        onItemDeleted: (AppNotificationModel) -> Unit
    ) {
        val swipeCallback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.adapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val item = adapter.currentList.getOrNull(pos)
                    if (item != null) {
                        Log.i(TAG, "Swipe left delete triggered for notification: ${item.id}")
                        onItemDeleted(item)
                    }
                }
            }

            override fun onChildDraw(
                c: Canvas,
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                dX: Float,
                dY: Float,
                actionState: Int,
                isCurrentlyActive: Boolean
            ) {
                val itemView = viewHolder.itemView
                if (dX < 0) {
                    val deleteIcon = ContextCompat.getDrawable(context, R.drawable.ic_delete_24dp)
                    val iconMargin = (itemView.height - (deleteIcon?.intrinsicHeight ?: 0)) / 2
                    val iconTop = itemView.top + iconMargin
                    val iconBottom = iconTop + (deleteIcon?.intrinsicHeight ?: 0)
                    val iconRight = itemView.right - iconMargin
                    val iconLeft = iconRight - (deleteIcon?.intrinsicWidth ?: 0)

                    deleteIcon?.setBounds(iconLeft, iconTop, iconRight, iconBottom)
                    deleteIcon?.setTint(Color.WHITE)

                    val background = GradientDrawable().apply {
                        setColor(Color.parseColor("#DC2626"))
                        cornerRadius = (16 * context.resources.displayMetrics.density)
                    }
                    background.setBounds(
                        itemView.right + dX.toInt(),
                        itemView.top,
                        itemView.right,
                        itemView.bottom
                    )
                    background.draw(c)
                    deleteIcon?.draw(c)
                }
                super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(swipeCallback).attachToRecyclerView(recyclerView)
    }

    /**
     * Intelligently routes user to the correct screen based on notification payload and staff role.
     */
    fun navigateToNotificationContext(
        fragment: Fragment,
        sessionManager: SessionManager,
        notification: AppNotificationModel
    ) {
        val role = sessionManager.getRole()
        val isManager = AppRoleConstants.isManagerRole(role)
        val context = fragment.requireContext()
        val fragmentManager = fragment.parentFragmentManager
        val activity = fragment.activity

        Log.d(TAG, "Navigating based on role: $role, notificationTitle: ${notification.title}")

        when {
            // A. KITCHEN / CHEF
            AppRoleConstants.isKitchenRole(role) -> {
                if (notification.orderId.isEmpty()) return
                val kitchenData = KitchenOrderDetailData().apply {
                    orderId = notification.orderId
                    docPath = notification.orderDocPath
                    tableName = notification.tableId
                }
                val targetFragment = KitchenOrderDetailFragment().apply {
                    arguments = Bundle().apply {
                        putSerializable("ORDER_DATA_KEY", kitchenData)
                    }
                }
                switchFragment(fragmentManager, activity, targetFragment)
            }

            // B. BILLING / CASHIER
            AppRoleConstants.isCashierRole(role) -> {
                if (notification.orderId.isEmpty()) return
                val managerId = sessionManager.getRestaurantId()
                val isPaidAlert = notification.title.contains("Payment", true) || notification.message.contains("paid", true) || notification.title.contains("Free", true)
                val targetPath = if (isPaidAlert && notification.orderDocPath.isNotEmpty()) {
                    if (notification.orderDocPath.contains("completed_orders")) notification.orderDocPath else "restaurants/$managerId/completed_orders/${notification.orderId}"
                } else notification.orderDocPath

                val cachedOrder = CashierBillingRepository.getCachedOrder(targetPath, notification.orderId)
                val cashierOrder = cachedOrder ?: CashierBillingOrderModel(
                    orderId = notification.orderId,
                    tableName = notification.tableId,
                    orderStatus = if (isPaidAlert) "PAID" else "SERVED",
                    docPath = targetPath
                )
                val targetFragment = CashierSettleBillFragment.newInstance(cashierOrder)
                switchFragment(fragmentManager, activity, targetFragment)
            }

            // C. WAITER
            AppRoleConstants.isWaiterRole(role) -> {
                if (notification.orderId.isEmpty()) return
                val targetFragment = OrderDetailExpansionFragment().apply {
                    arguments = Bundle().apply {
                        putString("orderId", notification.orderId)
                        putString("docPath", notification.orderDocPath)
                        putString("tableName", notification.tableId)
                        putString("orderStatus", "PENDING")
                        putString("orderTime", notification.timeStamp)
                    }
                }
                switchFragment(fragmentManager, activity, targetFragment)
            }

            // D. MANAGER / OWNER
            isManager -> {
                when {
                    notification.title.contains("Inventory", true) -> {
                        Toast.makeText(context, "Redirecting to Inventory Management...", Toast.LENGTH_SHORT).show()
                    }
                    notification.orderId.isNotEmpty() || notification.orderDocPath.isNotEmpty() || notification.tableId.isNotEmpty() -> {
                        val managerId = sessionManager.getRestaurantId()
                        val isPaidAlert = notification.title.contains("Payment", true) || notification.message.contains("paid", true) || notification.title.contains("Free", true)
                        val targetPath = if (isPaidAlert && notification.orderDocPath.isNotEmpty()) {
                            if (notification.orderDocPath.contains("completed_orders")) notification.orderDocPath else "restaurants/$managerId/completed_orders/${notification.orderId}"
                        } else notification.orderDocPath

                        val cachedOrder = CashierBillingRepository.getCachedOrder(targetPath, notification.orderId)
                        val cashierOrder = cachedOrder ?: CashierBillingOrderModel(
                            orderId = notification.orderId,
                            tableName = notification.tableId,
                            orderStatus = if (isPaidAlert) "PAID" else "SERVED",
                            docPath = targetPath
                        )
                        val targetFragment = CashierSettleBillFragment.newInstance(cashierOrder)
                        switchFragment(fragmentManager, activity, targetFragment)
                    }
                }
            }
        }
    }

    private fun switchFragment(
        fragmentManager: FragmentManager,
        activity: androidx.fragment.app.FragmentActivity?,
        fragment: Fragment
    ) {
        val containerId = NavigationUtils.getHostContainerId(activity)
        if (containerId == 0) return
        fragmentManager.beginTransaction()
            .replace(containerId, fragment)
            .addToBackStack(null)
            .commit()
    }
}
