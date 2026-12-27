package com.multirestro.app.admin_panel.outlets.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.multirestro.app.R
import com.multirestro.app.admin_panel.outlets.models.AdminOutletModel
import com.multirestro.app.databinding.ItemAdminOutletCardBinding

class AdminOutletAdapter(
    private var outlets: List<AdminOutletModel>,
    private val onInspectClick: (AdminOutletModel) -> Unit
) : RecyclerView.Adapter<AdminOutletAdapter.ViewHolder>() {

    fun updateList(newList: List<AdminOutletModel>) {
        outlets = newList
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAdminOutletCardBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(outlets[position])
    }

    override fun getItemCount(): Int = outlets.size

    inner class ViewHolder(private val binding: ItemAdminOutletCardBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: AdminOutletModel) {
            binding.tvOutletName.text = item.name
            binding.tvOutletOwnerAndCity.text = "Owner: ${item.ownerName} • ${item.city}"
            binding.tvOutletTableCount.text = "${item.tableCountText} • Phone: ${item.ownerMobile}"

            when (item.status.uppercase()) {
                "ACTIVE", "ACTIVE_YEARLY", "ACTIVE_SIX_MONTHS" -> {
                    binding.tvOutletStatusPill.text = "ACTIVE PRO"
                    binding.tvOutletStatusPill.setBackgroundResource(R.drawable.bg_status_active)
                    binding.tvOutletStatusPill.setTextColor(Color.parseColor("#10B981"))
                }
                "SUSPENDED" -> {
                    binding.tvOutletStatusPill.text = "SUSPENDED"
                    binding.tvOutletStatusPill.setBackgroundResource(R.drawable.bg_expired_badge)
                    binding.tvOutletStatusPill.setTextColor(Color.parseColor("#EF5350"))
                }
                else -> {
                    binding.tvOutletStatusPill.text = "${item.trialDaysLeft} DAYS TRIAL"
                    binding.tvOutletStatusPill.setBackgroundResource(R.drawable.bg_trial_badge)
                    binding.tvOutletStatusPill.setTextColor(Color.parseColor("#D97706"))
                }
            }

            if (item.logoUrl.isNotEmpty()) {
                binding.ivOutletLogo.load(item.logoUrl) {
                    crossfade(true)
                    placeholder(R.drawable.ic_restaurant_24dp)
                    error(R.drawable.ic_restaurant_24dp)
                }
            } else {
                binding.ivOutletLogo.setImageResource(R.drawable.ic_restaurant_24dp)
            }

            binding.btnInspectOutlet.setOnClickListener { onInspectClick(item) }
            binding.root.setOnClickListener { onInspectClick(item) }
        }
    }
}
