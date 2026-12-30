package com.multirestro.app.staff_dash.kitchen_screens.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.databinding.ItemKitchenOrderTicketBinding
import com.multirestro.app.staff_dash.kitchen_screens.model.KitchenOrderDetailData
import com.multirestro.app.staff_dash.utils.StatusUIUtils
import com.multirestro.app.staff_dash.utils.TimeUtils

class KitchenOrderStreamAdapter(private val onItemClicked: (KitchenOrderDetailData) -> Unit) :
    ListAdapter<KitchenOrderDetailData, KitchenOrderStreamAdapter.OrderViewHolder>(OrderDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OrderViewHolder {
        val binding = ItemKitchenOrderTicketBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return OrderViewHolder(binding)
    }

    override fun onBindViewHolder(holder: OrderViewHolder, position: Int) {
        holder.bind(getItem(position), onItemClicked)
    }

    class OrderViewHolder(private val binding: ItemKitchenOrderTicketBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(order: KitchenOrderDetailData, onItemClicked: (KitchenOrderDetailData) -> Unit) {
            val context = binding.root.context
            
            // Simpler ID display matching Detail screen
            val displayId = when {
                order.orderId.contains("-") -> order.orderId.substringAfter("-")
                order.orderId.startsWith("#") -> order.orderId.substring(1)
                else -> {
                    val digits = order.orderId.filter { it.isDigit() }
                    if (digits.length >= 4) digits.takeLast(4) else order.orderId.takeLast(4)
                }
            }
            
            binding.tvOrderId.text = "Order #$displayId"
            binding.tvTicketTable.text = order.tableName
            binding.tvOrderItemsSummary.text = "${order.items.size} Items"

            val ts = order.timestamp
            val isUnfinished = !order.status.equals("COMPLETED", ignoreCase = true) &&
                    !order.status.equals("SERVED", ignoreCase = true) &&
                    !order.status.equals("PAID", ignoreCase = true) &&
                    !order.status.equals("REJECTED", ignoreCase = true) &&
                    !order.status.equals("CANCELLED", ignoreCase = true)

            var isDelayed = false
            if (ts != null) {
                val durationMillis = System.currentTimeMillis() - ts.toDate().time
                val min = java.util.concurrent.TimeUnit.MILLISECONDS.toMinutes(durationMillis)
                val hr = java.util.concurrent.TimeUnit.MILLISECONDS.toHours(durationMillis)
                val dy = java.util.concurrent.TimeUnit.MILLISECONDS.toDays(durationMillis)

                if (isUnfinished && min >= 15) {
                    isDelayed = true
                    val remMin = min % 60
                    val remHr = hr % 24
                    val timeStr = when {
                        dy > 0 -> if (remHr > 0) "${dy}d ${remHr}h" else "${dy}d"
                        hr > 0 -> if (remMin > 0) "${hr}h ${remMin}m" else "${hr}h"
                        else -> "${min}m"
                    }
                    binding.tvTicketTime.text = "🔥 $timeStr LATE"
                    binding.tvTicketTime.setTextColor(Color.parseColor("#DC2626"))
                } else {
                    binding.tvTicketTime.text = TimeUtils.getRelativeTime(order.timestamp)
                    binding.tvTicketTime.setTextColor(context.getColor(R.color.dark_text))
                }
            } else {
                binding.tvTicketTime.text = TimeUtils.getRelativeTime(order.timestamp)
                binding.tvTicketTime.setTextColor(context.getColor(R.color.dark_text))
            }

            if (isDelayed) {
                binding.root.strokeColor = Color.parseColor("#DC2626")
                binding.root.strokeWidth = (2.5f * context.resources.displayMetrics.density).toInt()
                binding.root.setCardBackgroundColor(Color.parseColor("#FEF2F2"))
                binding.tvTicketStatus.text = "🔥 URGENT"
                binding.tvTicketStatus.setTextColor(Color.parseColor("#DC2626"))
                binding.statusBadge.setCardBackgroundColor(Color.parseColor("#FEE2E2"))
            } else {
                binding.root.strokeColor = Color.TRANSPARENT
                binding.root.strokeWidth = 0
                binding.root.setCardBackgroundColor(context.getColor(R.color.white))
                StatusUIUtils.applyStatusUI(context, binding.tvTicketStatus, order.status, order.tableName, binding.statusBadge)
            }

            binding.root.setOnClickListener { onItemClicked(order) }
        }
    }

    private object OrderDiffCallback : DiffUtil.ItemCallback<KitchenOrderDetailData>() {
        override fun areItemsTheSame(oldItem: KitchenOrderDetailData, newItem: KitchenOrderDetailData): Boolean =
            if (oldItem.docPath.isNotEmpty() && newItem.docPath.isNotEmpty()) oldItem.docPath == newItem.docPath else oldItem.orderId == newItem.orderId

        override fun areContentsTheSame(oldItem: KitchenOrderDetailData, newItem: KitchenOrderDetailData): Boolean =
            oldItem == newItem
    }
}
