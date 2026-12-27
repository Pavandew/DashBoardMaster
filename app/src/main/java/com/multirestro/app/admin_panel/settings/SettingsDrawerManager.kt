package com.multirestro.app.admin_panel.settings

import android.content.Intent
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.multirestro.app.R
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.databinding.ActivityAdminPanelHomeBinding
import com.multirestro.app.utils.LogoutManager

class SettingsDrawerManager(
    private val activity: AppCompatActivity,
    private val binding: ActivityAdminPanelHomeBinding
) {

    fun setupDrawer() {
        binding.navigationView.setNavigationItemSelectedListener { item ->
            when (item.itemId) {
                R.id.profile -> {
                    (activity as? AdminPanelHomeActivity)?.openProfile()
                }
                R.id.changePassword -> {
                    (activity as? AdminPanelHomeActivity)?.openChangePassword()
                }
                R.id.logout -> {
                    showLogoutDialog()
                }
            }
            binding.drawerLayout.closeDrawer(GravityCompat.START)
            true
        }
    }

    private fun showLogoutDialog() {
        MaterialAlertDialogBuilder(activity)
            .setTitle("Logout")
            .setMessage("Are you sure you want to logout from Super Admin Panel?")
            .setPositiveButton("Logout") { dialog, _ ->
                dialog.dismiss()
                LogoutManager(activity).showLogoutConfirmation()
            }
            .setNegativeButton("Cancel") { dialog, _ ->
                dialog.dismiss()
            }
            .show()
    }
}
