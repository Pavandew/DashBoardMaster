package com.multirestro.app.staff_dash.waiter_screens.order.adapter

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.databinding.ItemOrderDetailRowBinding
import com.multirestro.app.staff_dash.utils.StatusUIUtils
import com.multirestro.app.staff_dash.waiter_screens.order.models.ActiveOrderStatus
import com.multirestro.app.staff_dash.waiter_screens.order.models.OrderExpandedItemData

class OrderDetailRowAdapter(
    private val onServeItemClicked: ((OrderExpandedItemData) -> Unit)? = null
) : ListAdapter<OrderExpandedItemData, OrderDetailRowAdapter.RowViewHolder>(RowDiffCallback()) {

    private var currentOrderStatus: ActiveOrderStatus = ActiveOrderStatus.PENDING
    private var tableName: String = ""

    fun updateOrderStatus(status: ActiveOrderStatus, tableName: String = "") {
        this.currentOrderStatus = status
        this.tableName = tableName
        notifyDataSetChanged()
    }

    // View Holder class holding item bindings securely in memory
    inner class RowViewHolder(val binding: ItemOrderDetailRowBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowViewHolder {
        val binding = ItemOrderDetailRowBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return RowViewHolder(binding)
    }

    override fun onBindViewHolder(holder: RowViewHolder, position: Int) {
        val item = getItem(position)
        val binding = holder.binding
        val context = binding.root.context

        // Bind raw document structural values to text layout targets smoothly
        val displayName = when {
            item.variantName.isEmpty() -> item.name
            item.name.contains("(${item.variantName})", ignoreCase = true) || item.name.contains(item.variantName, ignoreCase = true) -> item.name
            else -> "${item.name} (${item.variantName})"
        }
        binding.tvExpandedItemName.text = displayName
        binding.tvExpandedItemQtyPrice.text = "${item.quantity} x ₹${item.unitPrice}"
        binding.tvExpandedItemRowTotal.text = "₹${item.totalPrice}"

        // Handle Strike-thru for rejected items
        if (item.status.equals("REJECTED", true)) {
            binding.tvExpandedItemName.paintFlags = binding.tvExpandedItemName.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvExpandedItemRowTotal.paintFlags = binding.tvExpandedItemRowTotal.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvExpandedItemQtyPrice.paintFlags = binding.tvExpandedItemQtyPrice.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG

            binding.tvExpandedItemName.setTextColor(ContextCompat.getColor(context, R.color.red_alert))
            binding.tvExpandedItemRowTotal.setTextColor(ContextCompat.getColor(context, R.color.red_alert))
            binding.tvExpandedItemQtyPrice.setTextColor(ContextCompat.getColor(context, R.color.red_alert))
        } else {
            binding.tvExpandedItemName.paintFlags = binding.tvExpandedItemName.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvExpandedItemRowTotal.paintFlags = binding.tvExpandedItemRowTotal.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvExpandedItemQtyPrice.paintFlags = binding.tvExpandedItemQtyPrice.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()

            binding.tvExpandedItemName.setTextColor(ContextCompat.getColor(context, R.color.table_id_text))
            binding.tvExpandedItemRowTotal.setTextColor(ContextCompat.getColor(context, R.color.table_id_text))
            binding.tvExpandedItemQtyPrice.setTextColor(ContextCompat.getColor(context, R.color.gray_text))
        }

        // Apply Item Status UI using centralized utility
        val isPaidOrder = currentOrderStatus == ActiveOrderStatus.PAID
        val isNewAddition = if (isPaidOrder) false else (item.quantity > item.orderedQuantity)
        val delta = if (isPaidOrder) 0 else maxOf(0, item.quantity - item.orderedQuantity)
        val isCounter = tableName.contains("Counter", ignoreCase = true) ||
                tableName.contains("Takeaway", ignoreCase = true) ||
                tableName.contains("Express", ignoreCase = true)

        // Do NOT override item status unless order is fully PAID or whole order is SERVED.
        // Each item retains its own granular status (PREPARING, READY, SERVED, REJECTED).
        val effectiveStatus = when {
            isPaidOrder -> "PAID"
            currentOrderStatus == ActiveOrderStatus.SERVED && !isNewAddition -> "SERVED"
            else -> item.status
        }

        // Visual distinction for the waiter:
        when {
            effectiveStatus.equals("REJECTED", true) -> {
                // Rejected Item - Highlight in Red Accent
                binding.cardItemRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.status_occupied_label_bg))
                binding.viewStatusStrip.setBackgroundColor(ContextCompat.getColor(context, R.color.red_alert))
                binding.cardItemRoot.alpha = 1.0f
            }
            effectiveStatus.equals("PAID", true) || effectiveStatus.equals("COMPLETED", true) -> {
                // Fully Paid Order Items - Green Accent Bar
                binding.cardItemRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.white))
                binding.viewStatusStrip.setBackgroundColor(ContextCompat.getColor(context, R.color.dark_green))
                binding.cardItemRoot.alpha = 1.0f
            }
            effectiveStatus.equals("SERVED", true) || effectiveStatus.equals("HANDED_OVER", true) -> {
                // Already delivered to table / handed over - Show in Light Purple/Grey
                binding.cardItemRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_light_purple))
                binding.viewStatusStrip.setBackgroundColor(ContextCompat.getColor(context, R.color.accent_purple))
                binding.cardItemRoot.alpha = 0.8f
            }
            effectiveStatus.equals("READY", true) || (item.readyQuantity >= item.quantity && item.quantity > 0) -> {
                // Kitchen finished it - Highlight in Green for pickup / handover
                binding.cardItemRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.status_free_bg))
                binding.viewStatusStrip.setBackgroundColor(ContextCompat.getColor(context, R.color.status_free))
                binding.cardItemRoot.alpha = 1.0f
            }
            effectiveStatus.equals("PREPARING", true) -> {
                // Preparing in kitchen - Highlight in Light Amber
                binding.cardItemRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.status_reserved_bg))
                binding.viewStatusStrip.setBackgroundColor(ContextCompat.getColor(context, R.color.status_reserved))
                binding.cardItemRoot.alpha = 1.0f
            }
            isNewAddition || delta > 0 -> {
                // Newly added items pending in kitchen
                binding.cardItemRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.white))
                binding.viewStatusStrip.setBackgroundColor(ContextCompat.getColor(context, R.color.status_occupied))
                binding.cardItemRoot.alpha = 1.0f
            }
            else -> {
                // Still in kitchen (Pending)
                binding.cardItemRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.white))
                binding.viewStatusStrip.setBackgroundColor(ContextCompat.getColor(context, R.color.search_bar_hint))
                binding.cardItemRoot.alpha = 1.0f
            }
        }

        // Show "Serve" button for items that are READY to be served
        val isReadyToServe = (effectiveStatus.equals("READY", true) || (item.readyQuantity >= item.quantity && item.quantity > 0)) &&
                !effectiveStatus.equals("SERVED", true) && !effectiveStatus.equals("PAID", true) && !effectiveStatus.equals("REJECTED", true)

        if (isReadyToServe && onServeItemClicked != null) {
            binding.btnServeItem.visibility = android.view.View.VISIBLE
            binding.btnServeItem.text = if (isCounter) "Handover" else "Serve"
            binding.btnServeItem.setOnClickListener {
                onServeItemClicked.invoke(item)
            }
        } else {
            binding.btnServeItem.visibility = android.view.View.GONE
            binding.btnServeItem.setOnClickListener(null)
        }

        StatusUIUtils.applyItemStatusUI(
            context = context,
            textView = binding.tvItemStatusLabel,
            status = effectiveStatus,
            isNewAddition = isNewAddition,
            delta = delta,
            isCounter = isCounter
        )

        // Display rejection reason notes from Chef if available
        if (effectiveStatus.equals("REJECTED", true) && item.rejectionReason.isNotBlank()) {
            binding.tvExpandedItemCustomization.visibility = android.view.View.VISIBLE
            binding.tvExpandedItemCustomization.text = "⚠️ Chef Note: ${item.rejectionReason}"
            binding.tvExpandedItemCustomization.setTextColor(ContextCompat.getColor(context, R.color.red_alert))
        }
    }

    // High-performance DiffUtil callback to optimize layout element item changes dynamically
    class RowDiffCallback : DiffUtil.ItemCallback<OrderExpandedItemData>() {
        override fun areItemsTheSame(oldItem: OrderExpandedItemData, newItem: OrderExpandedItemData): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: OrderExpandedItemData, newItem: OrderExpandedItemData): Boolean {
            return oldItem == newItem
        }
    }
}
