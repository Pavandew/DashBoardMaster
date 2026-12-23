package com.multirestro.app.staff_dash.waiter_screens.table.adapter

import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.databinding.ItemCardChipsBinding
import com.multirestro.app.staff_dash.waiter_screens.table.models.TableFilterData

class FloorChipsAdapter(
    private val onChipClicked: (TableFilterData) -> Unit
) : ListAdapter<TableFilterData, FloorChipsAdapter.ChipViewHolder>(FloorDiffCallback()) {

    private var selectedPosition: Int = -1

    override fun submitList(list: List<TableFilterData>?) {
        super.submitList(list) {
            selectedPosition = list?.indexOfFirst { it.isSelected } ?: -1
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ChipViewHolder {
        val binding = ItemCardChipsBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ChipViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ChipViewHolder, position: Int) {
        val chip = getItem(position)
        Log.d("ChipSelectionDebug", "🔗 [CHIP ADAPTER] Binding Chip: '${chip.name}' at pos $position (Selected: ${chip.isSelected})")
        holder.bind(chip, position, selectedPosition, ::handleInstantChipClick)
    }

    private fun handleInstantChipClick(clickedPos: Int, chip: TableFilterData) {
        val startTime = System.currentTimeMillis()
        Log.d("ChipSelectionDebug", "⚡ [CHIP TAP] User tapped chip: '${chip.name}' (ID: ${chip.id}) at pos $clickedPos")

        if (clickedPos != RecyclerView.NO_POSITION && clickedPos != selectedPosition) {
            val prevPos = selectedPosition
            selectedPosition = clickedPos

            // Instantly update visual state locally for 0ms visual responsiveness
            if (prevPos in 0 until itemCount) {
                getItem(prevPos).isSelected = false
                notifyItemChanged(prevPos)
            }
            if (selectedPosition in 0 until itemCount) {
                getItem(selectedPosition).isSelected = true
                notifyItemChanged(selectedPosition)
            }

            Log.d("ChipSelectionDebug", "⚡ [CHIP TAP] Instant visual selection applied in ${System.currentTimeMillis() - startTime}ms!")
        }

        onChipClicked(chip)
    }

    class ChipViewHolder(val binding: ItemCardChipsBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(
            chip: TableFilterData,
            position: Int,
            selectedPosition: Int,
            onInstantClick: (Int, TableFilterData) -> Unit
        ) {
            binding.tvFloorChip.text = chip.name

            val isSelected = chip.isSelected || (position == selectedPosition && selectedPosition != -1)
            binding.tvFloorChip.isSelected = isSelected
            itemView.isSelected = isSelected

            binding.tvFloorChip.setBackgroundResource(com.multirestro.app.R.drawable.bg_chip_selector)

            if (isSelected) {
                binding.tvFloorChip.setTextColor(android.graphics.Color.parseColor("#FFFFFF"))
            } else {
                binding.tvFloorChip.setTextColor(android.graphics.Color.parseColor("#475569"))
            }

            itemView.setOnClickListener {
                val pos = if (adapterPosition != RecyclerView.NO_POSITION) adapterPosition else position
                onInstantClick(pos, chip)
            }
        }
    }

    class FloorDiffCallback : DiffUtil.ItemCallback<TableFilterData>() {
        override fun areItemsTheSame(oldItem: TableFilterData, newItem: TableFilterData): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: TableFilterData, newItem: TableFilterData): Boolean {
            return oldItem == newItem
        }
    }
}
