package com.multirestro.app.staff_dash.waiter_screens.order.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.databinding.ItemActiveOrderCardBinding
import com.multirestro.app.staff_dash.waiter_screens.order.models.ActiveOrderCardData

import com.multirestro.app.staff_dash.utils.StatusUIUtils

class ActiveOrdersAdapter(
    private val onOrderClicked: (ActiveOrderCardData) -> Unit
) : ListAdapter<ActiveOrderCardData, ActiveOrdersAdapter.OrderViewHolder>(OrderDiffCallback()) {

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): OrderViewHolder {
        val binding = ItemActiveOrderCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return OrderViewHolder(binding)
    }

    override fun onBindViewHolder(holder: OrderViewHolder, position: Int) {
        val order = getItem(position)
        val binding = holder.binding
        val context = binding.root.context

        binding.tvOrderTableName.text = order.tableName
        val displayOrderId = if (order.orderId.startsWith("#")) order.orderId else "#${order.orderId}"
        binding.tvOrderTicketId.text = displayOrderId
        binding.tvOrderTotalItems.text = "${order.totalItems} Items"
        binding.tvOrderTimestamp.text = order.orderTime

        val sourceUpper = order.orderSource.uppercase()
        val isCustomerOrder = sourceUpper.contains("CUSTOMER") || sourceUpper.contains("QR") || sourceUpper.contains("GUEST") || sourceUpper.contains("ONLINE")

        binding.tvOrderSourceBadge.visibility = android.view.View.VISIBLE

        if (isCustomerOrder) {
            val customerName = order.orderedBy.ifBlank { "Guest" }
            binding.tvOrderSourceBadge.text = if (customerName == "Guest" || customerName.equals("Customer", true)) "📱 Customer QR" else "📱 Customer: $customerName"
            binding.tvOrderSourceBadge.setTextColor(android.graphics.Color.parseColor("#7E22CE"))
            binding.tvOrderSourceBadge.setBackgroundResource(R.drawable.bg_status_purple)
        } else {
            val staffName = order.orderedBy.ifBlank { "Staff" }
            binding.tvOrderSourceBadge.text = if (staffName.equals("Staff", true)) "🤵 Staff" else "🤵 $staffName"
            binding.tvOrderSourceBadge.setTextColor(android.graphics.Color.parseColor("#047857"))
            binding.tvOrderSourceBadge.setBackgroundResource(R.drawable.bg_status_teal)
        }

        // Use centralized utility for status UI
        StatusUIUtils.applyStatusUI(context, binding.tvOrderStatusTag, order.status, order.tableName)

        binding.clOrderCardContent.setOnClickListener {
            onOrderClicked(order)
        }
    }

    inner class OrderViewHolder(val binding: ItemActiveOrderCardBinding) : RecyclerView.ViewHolder(binding.root)

    class OrderDiffCallback : DiffUtil.ItemCallback<ActiveOrderCardData>() {
        override fun areItemsTheSame(oldItem: ActiveOrderCardData, newItem: ActiveOrderCardData): Boolean = oldItem.orderId == newItem.orderId
        override fun areContentsTheSame(oldItem: ActiveOrderCardData, newItem: ActiveOrderCardData): Boolean = oldItem == newItem
    }
}
