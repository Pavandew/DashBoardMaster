package com.multirestro.app.staff_dash.waiter_screens.table.utils

import android.app.AlertDialog
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import coil.load
import com.multirestro.app.R
import com.multirestro.app.databinding.BottomSheetItemCustomizationBinding
import com.multirestro.app.staff_dash.waiter_screens.table.adapter.AddonsAdapter
import com.multirestro.app.staff_dash.waiter_screens.table.adapter.CustomizationItem
import com.multirestro.app.staff_dash.waiter_screens.table.models.FoodItemData

/**
 * Manages the modern Center Dialog Card Modal for food item customization.
 */
class ItemCustomizationOverlayManager(
    private val context: Context,
    private val onConfirm: (foodId: String, quantity: Int, variant: String, addons: List<String>, variantPrice: Int?) -> Unit
) {
    private var dialog: AlertDialog? = null
    private var _binding: BottomSheetItemCustomizationBinding? = null
    private val binding get() = _binding!!

    private var currentItem: FoodItemData? = null
    private var quantity: Int = 1
    private var isUpdatingQuantityProgrammatically = false
    private val customizationList = mutableListOf<CustomizationItem>()
    private var addonsAdapter: AddonsAdapter? = null

    fun show(item: FoodItemData) {
        currentItem = item
        quantity = 1

        val inflater = LayoutInflater.from(context)
        _binding = BottomSheetItemCustomizationBinding.inflate(inflater)

        val builder = AlertDialog.Builder(context)
            .setView(binding.root)
            .setCancelable(true)

        val dialog = builder.create()
        this.dialog = dialog
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        setupUI(item)
        dialog.show()
    }

    private fun setupUI(item: FoodItemData) {
        binding.tvFoodItemName.text = item.name
        binding.etSpecialInstructions.text?.clear()
        binding.btnClose.setOnClickListener { hide() }

        addonsAdapter = AddonsAdapter(customizationList) { recalculatePrice() }
        binding.rvAddonsList.adapter = addonsAdapter

        // Always keep image container VISIBLE to maintain 100% consistent layout alignment
        binding.cardImageContainer.visibility = View.VISIBLE
        if (item.imageUrl.isNotBlank() && (item.imageUrl.startsWith("http://") || item.imageUrl.startsWith("https://"))) {
            binding.ivFoodHeroImage.load(item.imageUrl) {
                crossfade(true)
                placeholder(R.drawable.ic_food_placeholder)
                error(R.drawable.ic_food_placeholder)
            }
        } else {
            binding.ivFoodHeroImage.setImageResource(R.drawable.ic_food_placeholder)
        }

        binding.btnIncrementQty.setOnClickListener {
            quantity++
            updateQuantityText()
        }

        binding.btnDecrementQty.setOnClickListener {
            if (quantity > 1) {
                quantity--
                updateQuantityText()
            }
        }

        // Allow direct text editing of quantity count
        binding.etQuantityCount.setOnClickListener {
            binding.etQuantityCount.selectAll()
        }

        binding.etQuantityCount.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isUpdatingQuantityProgrammatically) return
                val text = s?.toString()?.trim() ?: ""
                val enteredQty = text.toIntOrNull()
                if (enteredQty != null && enteredQty > 0) {
                    quantity = enteredQty
                    recalculatePrice()
                }
            }
        })

        binding.btnAddToOrder.setOnClickListener {
            val typedQty = binding.etQuantityCount.text?.toString()?.trim()?.toIntOrNull()
            if (typedQty != null && typedQty > 0) {
                quantity = typedQty
            } else if (quantity < 1) {
                quantity = 1
            }

            val selectedVariant = customizationList.find { it.isVariant && it.isSelected }
            val selectedAddons = customizationList.filter { !it.isVariant && it.isSelected }.map { it.id }

            val variantName = if (selectedVariant != null && selectedVariant.id != "v_default") {
                selectedVariant.name
            } else {
                item.variantName
            }

            onConfirm(
                item.id,
                quantity,
                variantName,
                selectedAddons,
                selectedVariant?.price?.toInt()
            )
            hide()
        }

        refreshList(item)
    }

    fun hide() {
        dialog?.dismiss()
        dialog = null
        _binding = null
        currentItem = null
    }

    fun isVisible(): Boolean = dialog?.isShowing == true

    fun getCurrentItemId(): String? = currentItem?.id

    fun refreshList(item: FoodItemData) {
        if (_binding == null) return
        customizationList.clear()

        // 1. Add Variants (Default selection logic)
        if (item.hasVariants && item.variantsList.isNotEmpty()) {
            binding.tvCustomizationLabel.visibility = View.VISIBLE
            binding.tvCustomizationLabel.text = "Select Size / Variant *"

            val defaultVariantIndex = item.variantsList.indexOfFirst { it.isDefault }
            val targetIndex = if (defaultVariantIndex != -1) defaultVariantIndex else 0

            item.variantsList.forEachIndexed { index, v ->
                customizationList.add(
                    CustomizationItem(
                        id = "v_$index",
                        name = v.variantName,
                        price = v.price,
                        isSelected = (v.variantName.isNotEmpty() && v.variantName == item.variantName) ||
                                     (item.variantName.isEmpty() && (v.isDefault || index == targetIndex)),
                        isVariant = true
                    )
                )
            }
        } else {
            // Show default option row (e.g. Regular) when item has no explicit variants list
            binding.tvCustomizationLabel.visibility = View.VISIBLE
            binding.tvCustomizationLabel.text = if (item.availableAddons.isNotEmpty()) "Select Option & Add-ons" else "Select Option"

            val defaultVariantName = if (item.variantName.isNotEmpty()) item.variantName else "Regular"
            customizationList.add(
                CustomizationItem(
                    id = "v_default",
                    name = defaultVariantName,
                    price = item.price.toDouble(),
                    isSelected = true,
                    isVariant = true
                )
            )
        }

        // 2. Add Addons
        item.availableAddons.forEach { addon ->
            customizationList.add(
                CustomizationItem(
                    id = addon.id,
                    name = addon.name,
                    price = addon.price,
                    isSelected = item.selectedAddons.contains(addon.id),
                    isVariant = false
                )
            )
        }

        addonsAdapter?.notifyDataSetChanged()
        updateQuantityText()
    }

    private fun updateQuantityText() {
        val b = _binding ?: return
        isUpdatingQuantityProgrammatically = true
        b.etQuantityCount.setText(quantity.toString())
        isUpdatingQuantityProgrammatically = false
        recalculatePrice()
    }

    private fun recalculatePrice() {
        val b = _binding ?: return
        val selectedVariant = customizationList.find { it.isVariant && it.isSelected }
        val itemPrice = selectedVariant?.price ?: (currentItem?.price?.toDouble() ?: 0.0)
        val addonsPrice = customizationList.filter { !it.isVariant && it.isSelected }.sumOf { it.price }

        val total = (itemPrice + addonsPrice) * quantity
        b.btnAddToOrder.text = "Add to Order • ₹${total.toInt()}"
        b.tvFoodBasePrice.text = "₹${itemPrice.toInt()}"
    }
}
