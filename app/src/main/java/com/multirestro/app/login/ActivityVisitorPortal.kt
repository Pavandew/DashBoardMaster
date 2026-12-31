package com.multirestro.app.login

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.multirestro.app.utils.PortalManager
import com.multirestro.app.R
import com.multirestro.app.databinding.ActivityVisitorPortalBinding
import com.multirestro.app.login.models.PortalFeature
import com.multirestro.app.login.models.PortalItem
import com.multirestro.app.login.views.LoginActivity
import com.multirestro.app.login.views.StaffLoginActivity
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.LegalNavigationUtils
import com.multirestro.app.utils.SessionManager

class ActivityVisitorPortal : AppCompatActivity() {

    companion object{
        private val TAG = "ActivityVisitorPortal"
    }

    private lateinit var binding: ActivityVisitorPortalBinding
    private lateinit var portalManager: PortalManager
    private lateinit var sessionManager: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        binding = ActivityVisitorPortalBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.root.setPadding(0, 0, 0, 0)
            binding.visitorContentContainer.setPadding(
                binding.visitorContentContainer.paddingLeft,
                systemBars.top + 12,
                binding.visitorContentContainer.paddingRight,
                systemBars.bottom + 24
            )
            insets
        }

        portalManager = PortalManager(this)
        sessionManager = SessionManager(this)

        // 1. Setup Title Gradient
        portalManager.applyTextGradient(binding.visitorPortalTitle)

        // 2. Setup All Cards
        setupAllPortals()
    }

    private fun setupAllPortals() {

        // 1. Restaurant Portal (Restaurant Owner & Manager)
        val manager = PortalItem(
            getString(R.string.portal_owner_title),
            subTitle = getString(R.string.portal_owner_subtitle),
            description = getString(R.string.portal_owner_description),
            R.drawable.manager,
            R.color.portal_restaurant_primary,
            R.color.portal_restaurant_bg_light,
            listOf(
                PortalFeature(
                    R.drawable.ic_staffs_24dp,
                    "Staff Management",
                    R.color.portal_restaurant_primary
                ),
                PortalFeature(
                    R.drawable.ic_sales_report_24dp,
                    "Sales & Report",
                    R.color.portal_restaurant_primary
                ),
                PortalFeature(
                    R.drawable.ic_visibility_24dp,
                    "Inventory Overview",
                    R.color.portal_restaurant_primary
                )
            )
        ) {
            sessionManager.setSelectedPortal(AppRoleConstants.PORTAL_RESTAURANT)
            startActivity(Intent(this, LoginActivity::class.java))
        }

        // 2. Staff Portal (Manager & Working Staffs)
        val staff = PortalItem(
            getString(R.string.portal_staff_title),
            subTitle = getString(R.string.portal_staff_subtitle),
            description = getString(R.string.portal_staff_description),
            R.drawable.waiter,
            R.color.portal_staff_primary,
            R.color.portal_staff_bg_light,
            listOf(
                PortalFeature(R.drawable.ic_table_24dp, "View Tables", R.color.portal_staff_primary),
                PortalFeature(
                    R.drawable.ic_order_approve_24dp,
                    "Take Order",
                    R.color.portal_staff_primary
                ),
                PortalFeature(R.drawable.ic_send_24dp, "Send KOT", R.color.portal_staff_primary)
            )
        ) {
            sessionManager.setSelectedPortal(AppRoleConstants.PORTAL_STAFF)
            startActivity(Intent(this, StaffLoginActivity::class.java))
        }

        // Bind data using the manager
        portalManager.bindCard(binding.cardManager, manager)
        portalManager.bindCard(binding.cardWaiter, staff)

        // Support Footer Click
        binding.btnVisitorSupport.setOnClickListener {
            LegalNavigationUtils.openHelpSupport(this)
        }
    }

    private fun showComingSoonDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_coming_soon, null)

        val dialog = androidx.appcompat.app.AlertDialog.Builder(this)
            .setView(dialogView)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        val btnGotIt = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnGotIt)
        btnGotIt?.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }
}
