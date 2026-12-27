package com.multirestro.app.admin_panel.logs.adapter

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.admin_panel.logs.models.AdminAuditLogModel
import com.multirestro.app.databinding.ItemAdminAuditLogBinding

class AdminAuditLogAdapter(
    private var logs: List<AdminAuditLogModel>,
    private val onLogClick: (AdminAuditLogModel) -> Unit
) : RecyclerView.Adapter<AdminAuditLogAdapter.ViewHolder>() {

    fun updateList(newList: List<AdminAuditLogModel>) {
        logs = newList
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemAdminAuditLogBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(logs[position])
    }

    override fun getItemCount(): Int = logs.size

    inner class ViewHolder(private val binding: ItemAdminAuditLogBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: AdminAuditLogModel) {
            binding.tvLogAction.text = item.title
            binding.tvLogDetails.text = item.details
            binding.tvLogTimestamp.text = "${item.timestamp} • Actor: ${item.actorName}"
            binding.tvLogCategoryBadge.text = item.category.uppercase()

            val (bgRes, textHex, iconRes) = when (item.category.uppercase()) {
                "SUBSCRIPTION" -> Triple(R.drawable.bg_status_active, "#10B981", R.drawable.ic_star_crown_24dp)
                "SECURITY", "LOCK" -> Triple(R.drawable.bg_expired_badge, "#EF5350", R.drawable.ic_shield_24dp)
                "ONBOARDING" -> Triple(R.drawable.bg_trial_badge, "#D97706", R.drawable.ic_restaurant_24dp)
                else -> Triple(R.drawable.bg_pro_badge, "#8B5CF6", R.drawable.ic_settings_24dp)
            }

            binding.tvLogCategoryBadge.setBackgroundResource(bgRes)
            binding.tvLogCategoryBadge.setTextColor(Color.parseColor(textHex))
            binding.ivLogIcon.setImageResource(iconRes)

            binding.root.setOnClickListener { onLogClick(item) }
        }
    }
}
