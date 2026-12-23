package com.multirestro.app.manager_single_res_dash.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.databinding.ItemStaffCardsBinding
import com.multirestro.app.manager_single_res_dash.models.StaffDataModel
import coil.load

class StaffManagementAdapter(
    private val onCardLongClick: (StaffDataModel) -> Unit,
    private val onCardClick: (StaffDataModel) -> Unit
) : ListAdapter<StaffDataModel, StaffManagementAdapter.StaffViewHolder>(StaffDiffCallback()) {

    // Pass the binding instance to the ViewHolder
    class StaffViewHolder(val binding: ItemStaffCardsBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StaffViewHolder {
        // Inflate using the generated Binding class
        val binding = ItemStaffCardsBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return StaffViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StaffViewHolder, position: Int) {
        val staff = getItem(position)
        val context = holder.itemView.context

        // Direct, type-safe access to your layout views through the binding object
        holder.binding.apply {
            tvStaffName.text = staff.staffName.ifEmpty { staff.staffId }
            tvStaffRole.text = staff.role
            tvStatusBadge.text = staff.status
            
            if (staff.profilePhotoUrl.isNotEmpty()) {
                ivStaffAvatar.load(staff.profilePhotoUrl) {
                    crossfade(true)
                    placeholder(R.drawable.person)
                    error(R.drawable.person)
                }
            } else {
                ivStaffAvatar.setImageResource(R.drawable.person)
            }

            // Dynamic status styling
            if (staff.status.equals("Active", ignoreCase = true)) {
                tvStatusBadge.setTextColor(ContextCompat.getColor(context, android.R.color.holo_green_light))
                tvStatusBadge.setBackgroundResource(R.drawable.bg_status_active)
            } else {
                tvStatusBadge.setTextColor(ContextCompat.getColor(context, android.R.color.holo_orange_light))
                tvStatusBadge.setBackgroundResource(R.drawable.bg_status_inactive)
            }

            // FIX 2: Handle regular short-click to transition smoothly into the profile Detail View
            staffCard.setOnClickListener {
                onCardClick(staff)
            }

            // FIX 3: Separate long-click so it cleanly isolates your deletion dialog alert logic
            staffCard.setOnLongClickListener {
                onCardLongClick(staff)
                true // Consumes the touch window callback event cleanly
            }
            
        }
    }

    /**
     * Compatibility method to keep existing logic working while using ListAdapter
     */
    fun updateData(newList: List<StaffDataModel>) {
        submitList(newList)
    }
}

class StaffDiffCallback : DiffUtil.ItemCallback<StaffDataModel>() {
    override fun areItemsTheSame(oldItem: StaffDataModel, newItem: StaffDataModel): Boolean =
        oldItem.id == newItem.id

    override fun areContentsTheSame(oldItem: StaffDataModel, newItem: StaffDataModel): Boolean =
        oldItem == newItem
}


