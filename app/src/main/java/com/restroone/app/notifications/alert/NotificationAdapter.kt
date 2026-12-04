package com.restroone.app.notifications.alert

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.restroone.app.R
import com.restroone.app.databinding.ItemAlertCardBinding

/**
 * Adapter for rendering the notification feed with selection and gesture capabilities.
 */
class NotificationAdapter(
    private var isDarkTheme: Boolean = false,
    private var showActionButtons: Boolean = true,
    private val onCardClicked: (AppNotificationModel) -> Unit,
    private val onCardLongClicked: (AppNotificationModel) -> Unit,
    private val onSelectionChanged: (selectedCount: Int, totalCount: Int) -> Unit,
    private val onAcceptClicked: (AppNotificationModel) -> Unit,
    private val onDoneClicked: (AppNotificationModel) -> Unit
) : ListAdapter<AppNotificationModel, NotificationAdapter.NotificationViewHolder>(NotificationDiffCallback()) {

    var isSelectionMode: Boolean = false
        private set

    private val selectedIds = mutableSetOf<String>()

    fun setConfig(dark: Boolean, allowActionButtons: Boolean) {
        if (this.isDarkTheme != dark || this.showActionButtons != allowActionButtons) {
            this.isDarkTheme = dark
            this.showActionButtons = allowActionButtons
            notifyDataSetChanged()
        }
    }

    fun selectAll() {
        if (currentList.isEmpty()) return
        isSelectionMode = true
        selectedIds.clear()
        selectedIds.addAll(currentList.map { it.id })
        notifyDataSetChanged()
        onSelectionChanged(selectedIds.size, currentList.size)
    }

    fun deselectAll() {
        selectedIds.clear()
        isSelectionMode = false
        notifyDataSetChanged()
        onSelectionChanged(0, currentList.size)
    }

    fun exitSelectionMode() {
        selectedIds.clear()
        isSelectionMode = false
        notifyDataSetChanged()
        onSelectionChanged(0, currentList.size)
    }

    fun getSelectedIds(): List<String> = selectedIds.toList()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NotificationViewHolder {
        val binding = ItemAlertCardBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return NotificationViewHolder(binding)
    }

    override fun onBindViewHolder(holder: NotificationViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class NotificationViewHolder(private val binding: ItemAlertCardBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: AppNotificationModel) {
            val context = binding.root.context
            val isItemSelected = selectedIds.contains(item.id)

            binding.tvAlertTitle.text = item.title
            binding.tvAlertMessage.text = item.message
            binding.tvAlertTime.text = item.timeStamp

            // Selection Checkbox UI
            if (isSelectionMode) {
                binding.cbAlertSelect.visibility = View.VISIBLE
                binding.cbAlertSelect.isChecked = isItemSelected
            } else {
                binding.cbAlertSelect.visibility = View.GONE
            }

            // Theme-based Card Background & Text Colors
            if (isDarkTheme) {
                binding.cvAlertRoot.setCardBackgroundColor(Color.parseColor("#151824"))
                binding.tvAlertTitle.setTextColor(Color.parseColor("#FFFFFF"))
                binding.tvAlertMessage.setTextColor(Color.parseColor("#94A3B8"))
            } else {
                binding.cvAlertRoot.setCardBackgroundColor(ContextCompat.getColor(context, R.color.bg_form_light))
                binding.tvAlertTitle.setTextColor(ContextCompat.getColor(context, R.color.text_form_primary))
                binding.tvAlertMessage.setTextColor(ContextCompat.getColor(context, R.color.text_form_secondary))
            }

            // Unread & Selection Stroke UI Styling
            if (isSelectionMode && isItemSelected) {
                val strokePx = (2f * context.resources.displayMetrics.density).toInt()
                binding.cvAlertRoot.strokeWidth = strokePx
                binding.cvAlertRoot.strokeColor = Color.parseColor("#10B981") // Green highlight
                binding.viewUnreadDot.visibility = View.GONE
                binding.tvAlertTitle.alpha = 1.0f
                binding.tvAlertMessage.alpha = 1.0f
            } else if (item.isRead) {
                binding.viewUnreadDot.visibility = View.GONE
                binding.cvAlertRoot.strokeWidth = 0
                binding.tvAlertTitle.alpha = 0.85f
                binding.tvAlertMessage.alpha = 0.85f
            } else {
                binding.viewUnreadDot.visibility = View.VISIBLE
                val strokePx = (1.5f * context.resources.displayMetrics.density).toInt()
                binding.cvAlertRoot.strokeWidth = strokePx
                binding.cvAlertRoot.strokeColor = Color.parseColor("#3B82F6") // Blue highlight
                binding.tvAlertTitle.alpha = 1.0f
                binding.tvAlertMessage.alpha = 1.0f
            }

            // Context-based Icon & Circular Background Mapping
            val titleLower = item.title.lowercase()
            val msgLower = item.message.lowercase()

            when {
                titleLower.contains("payment") || msgLower.contains("paid") || titleLower.contains("free") -> {
                    binding.ivAlertIcon.setImageResource(R.drawable.ic_check_circle_24dp)
                    binding.ivAlertIcon.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#102A1F"))
                    binding.ivAlertIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#10B981"))
                }
                titleLower.contains("bill") || msgLower.contains("bill") -> {
                    binding.ivAlertIcon.setImageResource(R.drawable.biling)
                    binding.ivAlertIcon.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#17233D"))
                    binding.ivAlertIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#3B82F6"))
                }
                titleLower.contains("inventory") -> {
                    binding.ivAlertIcon.setImageResource(R.drawable.ic_inventory_24dp)
                    binding.ivAlertIcon.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2F1A30"))
                    binding.ivAlertIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#8B5CF6"))
                }
                else -> {
                    binding.ivAlertIcon.setImageResource(R.drawable.ic_notifications_24dp)
                    binding.ivAlertIcon.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#332215"))
                    binding.ivAlertIcon.imageTintList = ColorStateList.valueOf(Color.parseColor("#F59E0B"))
                }
            }

            // Action Buttons
            if (!isSelectionMode && showActionButtons && item.isExpanded && item.type == NotificationType.ACTIONABLE_REQUEST && item.status != RequestStatus.DONE) {
                binding.llActionContainer.visibility = View.VISIBLE
                binding.btnAcceptRequest.visibility = if (item.status == RequestStatus.ACCEPTED) View.GONE else View.VISIBLE
            } else {
                binding.llActionContainer.visibility = View.GONE
            }

            // Click & Long Click Listeners
            binding.cvAlertRoot.setOnClickListener {
                if (isSelectionMode) {
                    toggleSelection(item.id)
                } else {
                    onCardClicked(item)
                }
            }

            binding.cvAlertRoot.setOnLongClickListener {
                if (!isSelectionMode) {
                    isSelectionMode = true
                    selectedIds.add(item.id)
                    notifyDataSetChanged()
                    onSelectionChanged(selectedIds.size, currentList.size)
                    onCardLongClicked(item)
                } else {
                    toggleSelection(item.id)
                }
                true
            }

            binding.btnAcceptRequest.setOnClickListener { onAcceptClicked(item) }
            binding.btnDoneRequest.setOnClickListener { onDoneClicked(item) }
        }

        private fun toggleSelection(itemId: String) {
            if (selectedIds.contains(itemId)) {
                selectedIds.remove(itemId)
            } else {
                selectedIds.add(itemId)
            }
            if (selectedIds.isEmpty()) {
                isSelectionMode = false
            }
            notifyDataSetChanged()
            onSelectionChanged(selectedIds.size, currentList.size)
        }
    }

    class NotificationDiffCallback : DiffUtil.ItemCallback<AppNotificationModel>() {
        override fun areItemsTheSame(oldItem: AppNotificationModel, newItem: AppNotificationModel) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: AppNotificationModel, newItem: AppNotificationModel) = oldItem == newItem
    }
}
