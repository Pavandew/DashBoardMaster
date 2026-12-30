package com.multirestro.app.staff_dash.utils

import android.graphics.Color
import android.view.View
import android.widget.ImageView
import coil.load
import com.multirestro.app.R
import com.multirestro.app.databinding.LayoutPrimaryStaffToolbarBinding
import com.multirestro.app.databinding.StaffCustomToolbarBinding
import com.multirestro.app.utils.SessionManager

/**
 * Utility helper to manage staff toolbars cleanly across Waiter, Kitchen, and Cashier screens.
 */
object StaffToolbarHelper {

    /**
     * Configures the primary home staff toolbar (first screen of Waiter, Kitchen, Cashier).
     * Displays the Store Badge Icon / Restaurant Logo + Restaurant Name as main title, screen context + LIVE tag as subtitle.
     */
    fun setupPrimaryHomeStaffToolbar(
        binding: LayoutPrimaryStaffToolbarBinding,
        sessionManager: SessionManager,
        screenContextTitle: String
    ) {
        val cachedName = sessionManager.getRestaurantName()
        val logoUrl = sessionManager.getRestaurantLogoUrl()

        binding.ivStoreBadgeIcon.colorFilter = null

        if (logoUrl.isNotEmpty() && (logoUrl.startsWith("http://") || logoUrl.startsWith("https://") || logoUrl.startsWith("content://") || logoUrl.startsWith("file://"))) {
            binding.ivStoreBadgeIcon.scaleType = ImageView.ScaleType.CENTER_CROP
            binding.ivStoreBadgeIcon.load(logoUrl) {
                crossfade(true)
                placeholder(R.drawable.app_logo_without_bg)
                error(R.drawable.app_logo_without_bg)
            }
        } else {
            binding.ivStoreBadgeIcon.scaleType = ImageView.ScaleType.FIT_CENTER
            binding.ivStoreBadgeIcon.setImageResource(R.drawable.app_logo_without_bg)
        }

        if (cachedName.isNotEmpty()) {
            binding.tvToolbarTitle.text = cachedName
            binding.tvToolbarSubtitle.text = screenContextTitle
            binding.llSubtitleContainer.visibility = View.VISIBLE
        } else {
            binding.tvToolbarTitle.text = screenContextTitle
            binding.llSubtitleContainer.visibility = View.GONE

            sessionManager.fetchAndCacheRestaurantName { fetchedName ->
                if (fetchedName.isNotEmpty()) {
                    binding.tvToolbarTitle.text = fetchedName
                    binding.tvToolbarSubtitle.text = screenContextTitle
                    binding.llSubtitleContainer.visibility = View.VISIBLE
                }
            }
        }
    }

    /**
     * Configures clean centered single-title staff toolbar for standard operational & sub-screens.
     */
    fun setupStandardStaffToolbar(
        binding: StaffCustomToolbarBinding,
        title: String
    ) {
        binding.tvToolbarTitle.text = title
        binding.llSubtitleContainer.visibility = View.GONE
    }
}
