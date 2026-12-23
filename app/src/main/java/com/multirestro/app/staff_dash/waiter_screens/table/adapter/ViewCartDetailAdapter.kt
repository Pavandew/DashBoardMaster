package com.multirestro.app.staff_dash.waiter_screens.table.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.databinding.ItemCartDetailRowBinding
import com.multirestro.app.staff_dash.waiter_screens.table.models.FoodItemData

class ViewCartDetailAdapter(
    private val onQuantityIncreased: (FoodItemData) -> Unit = {},
    private val onQuantityDecreased: (FoodItemData) -> Unit = {}
) : ListAdapter<FoodItemData, ViewCartDetailAdapter.CartViewHolder>(CartDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CartViewHolder {
        val binding = ItemCartDetailRowBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return CartViewHolder(binding, onQuantityIncreased, onQuantityDecreased)
    }

    override fun onBindViewHolder(holder: CartViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    class CartViewHolder(
        private val binding: ItemCartDetailRowBinding,
        private val onQuantityIncreased: (FoodItemData) -> Unit,
        private val onQuantityDecreased: (FoodItemData) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(item: FoodItemData) {
            val context = binding.root.context
            val displayName = when {
                item.variantName.isEmpty() -> item.name
                item.name.contains("(${item.variantName})", ignoreCase = true) || item.name.contains(item.variantName, ignoreCase = true) -> item.name
                else -> "${item.name} (${item.variantName})"
            }
            binding.tvExpandedItemName.text = displayName

            // Format example output string layout cleanly: "2 x ₹199"
            binding.tvExpandedItemQtyPrice.text = "${item.currentQuantity} x ₹${item.price}"

            // Stepper count in cart row
            binding.tvCartQuantityText.text = item.currentQuantity.toString()

            // Calculate aggregate row total metrics directly
            val rowTotal = item.price * item.currentQuantity
            binding.tvExpandedItemRowTotal.text = "₹$rowTotal"

            // Stepper controls logic:
            // Allow decrease only if currentQuantity is greater than previously sent quantity (previousQuantity)
            val canDecrease = item.currentQuantity > item.previousQuantity
            binding.btnCartMinus.isEnabled = canDecrease
            binding.btnCartMinus.alpha = if (canDecrease) 1.0f else 0.3f
            binding.btnCartMinus.setImageResource(com.multirestro.app.R.drawable.ic_remove_24dp)

            binding.btnCartMinus.setOnClickListener {
                if (canDecrease) {
                    onQuantityDecreased(item)
                }
            }

            binding.btnCartPlus.setOnClickListener {
                onQuantityIncreased(item)
            }

            // Reset UI state for the card
            binding.cardItemRoot.alpha = 1.0f
            binding.cardItemRoot.setCardBackgroundColor(androidx.core.content.ContextCompat.getColor(context, com.multirestro.app.R.color.white))

            val priceInfo = "₹${item.price} each"

            // Logic to show status of item (New vs Already Sent / Served)
            when {
                item.previousQuantity == 0 -> {
                    // Entirely new item in the cart
                    binding.tvItemStatusLabel.visibility = android.view.View.VISIBLE
                    binding.tvItemStatusLabel.text = "$priceInfo • New Item"
                    binding.tvItemStatusLabel.setTextColor(androidx.core.content.ContextCompat.getColor(context, com.multirestro.app.R.color.accent_blue))
                    binding.viewStatusStrip.setBackgroundColor(androidx.core.content.ContextCompat.getColor(context, com.multirestro.app.R.color.accent_blue))
                }
                item.currentQuantity > item.previousQuantity -> {
                    // Some units already sent, some are new additions
                    binding.tvItemStatusLabel.visibility = android.view.View.VISIBLE
                    val prefix = if (item.itemStatus.equals("SERVED", true)) "Served" else "Sent"
                    val newDelta = item.currentQuantity - item.previousQuantity
                    binding.tvItemStatusLabel.text = "$priceInfo • $prefix: ${item.previousQuantity} | +$newDelta new"
                    binding.tvItemStatusLabel.setTextColor(androidx.core.content.ContextCompat.getColor(context, com.multirestro.app.R.color.status_occupied))
                    binding.viewStatusStrip.setBackgroundColor(androidx.core.content.ContextCompat.getColor(context, com.multirestro.app.R.color.accent_orange))
                }
                else -> {
                    // Item was already sent to kitchen/served
                    binding.tvItemStatusLabel.visibility = android.view.View.VISIBLE
                    val label = if (item.itemStatus.equals("SERVED", true)) "Served" else "Sent to Kitchen"
                    binding.tvItemStatusLabel.text = "$priceInfo • $label"
                    binding.tvItemStatusLabel.setTextColor(androidx.core.content.ContextCompat.getColor(context, com.multirestro.app.R.color.gray_text))
                    binding.viewStatusStrip.setBackgroundColor(androidx.core.content.ContextCompat.getColor(context, com.multirestro.app.R.color.chip_border))
                    binding.cardItemRoot.alpha = 0.85f
                }
            }
        }
    }

    class CartDiffCallback : DiffUtil.ItemCallback<FoodItemData>() {
        override fun areItemsTheSame(oldItem: FoodItemData, newItem: FoodItemData): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: FoodItemData, newItem: FoodItemData): Boolean {
            return oldItem == newItem
        }
    }
}
