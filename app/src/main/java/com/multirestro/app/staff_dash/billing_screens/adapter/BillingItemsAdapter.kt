package com.multirestro.app.staff_dash.billing_screens.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.databinding.ItemSettleBillRowBinding
import com.multirestro.app.staff_dash.waiter_screens.table.models.OrderItemModel

class BillingItemsAdapter : ListAdapter<OrderItemModel, BillingItemsAdapter.ItemViewHolder>(DiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ItemViewHolder {
        val binding = ItemSettleBillRowBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ItemViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ItemViewHolder, position: Int) {
        val isLastItem = position == itemCount - 1
        holder.bind(getItem(position), isLastItem)
    }

    class ItemViewHolder(private val binding: ItemSettleBillRowBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: OrderItemModel, isLastItem: Boolean) {
            val displayName = if (item.variantName.isNotEmpty()) {
                "${item.itemName} (${item.variantName})"
            } else {
                item.itemName
            }

            binding.tvItemName.text = displayName
            binding.tvItemQtyPrice.text = "${item.quantity} × ₹${item.price}"
            val total = if (item.rowTotal > 0) item.rowTotal else item.quantity * item.price
            binding.tvItemRowTotal.text = "₹$total"

            // Hide bottom divider line for the last item in the list
            binding.dividerItem.isVisible = !isLastItem
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<OrderItemModel>() {
        override fun areItemsTheSame(oldItem: OrderItemModel, newItem: OrderItemModel) =
            oldItem.itemId == newItem.itemId

        override fun areContentsTheSame(oldItem: OrderItemModel, newItem: OrderItemModel) =
            oldItem == newItem
    }
}
