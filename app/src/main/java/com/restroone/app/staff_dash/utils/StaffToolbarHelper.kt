package com.restroone.app.staff_dash.utils

import android.view.View
import com.restroone.app.databinding.StaffCustomToolbarBinding
import com.restroone.app.utils.SessionManager

/**
 * Utility helper to manage staff toolbar titles cleanly across Waiter, Kitchen, and Cashier screens.
 */
object StaffToolbarHelper {

    /**
     * Configures the staff toolbar for primary home screens (first screen of Waiter, Kitchen, Cashier).
     * Displays the Restaurant Name as the main title and the screen function as the subtitle.
     */
    fun setupPrimaryHomeStaffToolbar(
        binding: StaffCustomToolbarBinding,
        sessionManager: SessionManager,
        screenContextTitle: String
    ) {
        val cachedName = sessionManager.getRestaurantName()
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
        binding.tvToolbarStatusTag.visibility = View.GONE
    }

    /**
     * Configures clean single-title staff toolbar for standard operational & sub-screens.
     */
    fun setupStandardStaffToolbar(
        binding: StaffCustomToolbarBinding,
        title: String
    ) {
        binding.tvToolbarTitle.text = title
        binding.llSubtitleContainer.visibility = View.GONE
        binding.tvToolbarStatusTag.visibility = View.GONE
    }
}
