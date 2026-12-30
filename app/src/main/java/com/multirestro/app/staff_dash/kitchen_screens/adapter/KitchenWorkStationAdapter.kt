package com.multirestro.app.staff_dash.kitchen_screens.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.databinding.ItemKitchenOrderCardBinding
import com.multirestro.app.staff_dash.kitchen_screens.model.KitchenOrderDetailData
import com.multirestro.app.staff_dash.utils.StatusUIUtils
import java.util.concurrent.TimeUnit

class KitchenWorkstationAdapter(
    private val onCardClick: (KitchenOrderDetailData) -> Unit
) : ListAdapter<KitchenOrderDetailData, KitchenWorkstationAdapter.WorkstationViewHolder>(WorkstationDiffCallback) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WorkstationViewHolder {
        val binding = ItemKitchenOrderCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return WorkstationViewHolder(binding)
    }

    override fun onBindViewHolder(holder: WorkstationViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class WorkstationViewHolder(private val binding: ItemKitchenOrderCardBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(order: KitchenOrderDetailData) {
            // Simpler ID display matching other screens
            val displayId = when {
                order.orderId.contains("-") -> order.orderId.substringAfter("-")
                order.orderId.startsWith("#") -> order.orderId.substring(1)
                else -> {
                    val digits = order.orderId.filter { it.isDigit() }
                    if (digits.length >= 4) digits.takeLast(4) else order.orderId.takeLast(4)
                }
            }
            binding.tvOrderId.text = "Order #$displayId"
            binding.tvStatus.text = order.status
            
            // Just use order.tableName directly as it is now pre-formatted by the Repository
            binding.tvTable.text = order.tableName
            
            binding.tvItems.text = "${order.items.size} Items"

            val ts = order.timestamp
            val isUnfinished = !order.status.equals("COMPLETED", ignoreCase = true) &&
                    !order.status.equals("SERVED", ignoreCase = true) &&
                    !order.status.equals("PAID", ignoreCase = true) &&
                    !order.status.equals("REJECTED", ignoreCase = true) &&
                    !order.status.equals("CANCELLED", ignoreCase = true)

            var isDelayed = false
            if (ts != null) {
                val durationMillis = System.currentTimeMillis() - ts.toDate().time
                val min = TimeUnit.MILLISECONDS.toMinutes(durationMillis)
                val hr = TimeUnit.MILLISECONDS.toHours(durationMillis)
                val dy = TimeUnit.MILLISECONDS.toDays(durationMillis)

                if (isUnfinished && min >= 15) {
                    isDelayed = true
                    val remMin = min % 60
                    val remHr = hr % 24
                    val timeStr = when {
                        dy > 0 -> if (remHr > 0) "${dy}d ${remHr}h" else "${dy}d"
                        hr > 0 -> if (remMin > 0) "${hr}h ${remMin}m" else "${hr}h"
                        else -> "${min}m"
                    }
                    binding.tvTime.text = "🔥 $timeStr LATE"
                    binding.tvTime.setTextColor(Color.parseColor("#DC2626"))
                } else {
                    binding.tvTime.text = when {
                        dy > 0 -> "$dy d"
                        hr > 0 -> "$hr h"
                        else -> "$min min"
                    }
                    binding.tvTime.setTextColor(Color.parseColor("#FF6B00"))
                }
            } else {
                binding.tvTime.text = "0 min"
                binding.tvTime.setTextColor(Color.parseColor("#FF6B00"))
            }

            // High-contrast Red Alert Border & Urgent Tag for 15+ Min Delayed Orders
            val context = binding.root.context
            if (isDelayed) {
                binding.root.strokeColor = Color.parseColor("#DC2626")
                binding.root.strokeWidth = (2.5f * context.resources.displayMetrics.density).toInt()
                binding.root.setCardBackgroundColor(Color.parseColor("#FEF2F2"))
                binding.tvStatus.text = "🔥 URGENT"
                binding.tvStatus.setTextColor(Color.parseColor("#DC2626"))
                binding.tvStatus.setBackgroundResource(R.drawable.bg_status_preparing)
                binding.tvStatus.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#FEE2E2"))
            } else {
                binding.root.strokeColor = Color.parseColor("#EEEEEE")
                binding.root.strokeWidth = (1f * context.resources.displayMetrics.density).toInt()
                binding.root.setCardBackgroundColor(Color.WHITE)
                StatusUIUtils.applyStatusUI(context, binding.tvStatus, order.status)
            }

            binding.root.setOnClickListener { onCardClick(order) }
        }
    }

    private object WorkstationDiffCallback : DiffUtil.ItemCallback<KitchenOrderDetailData>() {
        override fun areItemsTheSame(oldItem: KitchenOrderDetailData, newItem: KitchenOrderDetailData): Boolean =
            if (oldItem.docPath.isNotEmpty() && newItem.docPath.isNotEmpty()) oldItem.docPath == newItem.docPath else oldItem.orderId == newItem.orderId

        override fun areContentsTheSame(oldItem: KitchenOrderDetailData, newItem: KitchenOrderDetailData): Boolean =
            oldItem == newItem
    }
}
