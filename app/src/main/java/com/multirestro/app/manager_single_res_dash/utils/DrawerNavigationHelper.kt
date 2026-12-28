package com.multirestro.app.manager_single_res_dash.utils

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.util.Log
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.GravityCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.google.android.material.imageview.ShapeableImageView
import com.multirestro.app.R
import com.multirestro.app.manager_single_res_dash.ManagerHomeActivity
import com.multirestro.app.manager_single_res_dash.SingleResOwnerHomeActivity
import com.multirestro.app.manager_single_res_dash.adapter.DrawerMenuAdapter
import com.multirestro.app.manager_single_res_dash.models.DrawerMenuItem
import com.multirestro.app.manager_single_res_dash.uistate.DrawerUiState
import com.multirestro.app.manager_single_res_dash.viewModel.DrawerViewModel
import com.multirestro.app.manager_single_res_dash.views.OffersRewardsFragment
import com.multirestro.app.manager_single_res_dash.views.PaidOrderHistoryFragment
import com.multirestro.app.manager_single_res_dash.views.ReportsAnalyticsFragment
import com.multirestro.app.staff_dash.history.views.StaffOrderHistoryFragment
import com.multirestro.app.subscription.models.SubscriptionStatus
import com.multirestro.app.subscription.repo.SubscriptionRepository
import com.multirestro.app.subscription.utils.SubscriptionGuard
import com.multirestro.app.subscription.views.SubscriptionPlansFragment
import com.multirestro.app.utils.LogoutManager
import com.multirestro.app.utils.NavigationUtils
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.launch

/**
 * Standardized Navigation Drawer controller across Single Owner and Manager Home activities.
 * Enforces subscription validity for operational screens while keeping read-only views accessible.
 */
class DrawerNavigationHelper(private val fragment: Fragment) {

    companion object {
        private const val TAG = "DrawerNavigationHelper"
    }

    private val context: Context
        get() = fragment.requireContext()

    private val activity: FragmentActivity?
        get() = fragment.activity

    private val containerId: Int
        get() = NavigationUtils.getHostContainerId(activity)

    private val logoutManager by lazy { LogoutManager(context) }
    private val sessionManager by lazy { SessionManager(context) }

    private val viewModel: DrawerViewModel by lazy {
        ViewModelProvider(fragment)[DrawerViewModel::class.java]
    }

    private var menuAdapter: DrawerMenuAdapter? = null
    private var menuItems: MutableList<DrawerMenuItem> = mutableListOf()

    init {
        observeViewModelState()
    }

    private fun observeViewModelState() {
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            fragment.viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    Log.d(TAG, "DrawerUiState emitted -> Name='${state.userName}', Role='${state.displayRole}', DaysLeft=${state.trialDaysRemaining}")
                    renderDrawerState(state)
                }
            }
        }
    }

    /**
     * Handles routing for any given sidebar drawer item click event.
     * Enforces subscription validity check for operational POS items when expired.
     */
    fun handleNavigation(item: DrawerMenuItem) {
        if (item.isLogout || item.id == 16 || item.title.equals("Logout", ignoreCase = true)) {
            Log.i(TAG, "Logout item clicked: Triggering logout confirmation dialog")
            logoutManager.showLogoutConfirmation()
            return
        }

        // Navigation for Refer & Earn / OffersRewardsFragment (item.id == 13 or fragmentClass == OffersRewardsFragment)
        if (item.id == 13 || item.fragmentClass == OffersRewardsFragment::class.java || item.title.contains("Refer", ignoreCase = true) || item.title.contains("Offers", ignoreCase = true)) {
            Log.i(TAG, "Navigating to Refer & Earn screen: ${item.title}")
            val targetItem = if (item.fragmentClass == null) {
                item.copy(fragmentClass = OffersRewardsFragment::class.java)
            } else item
            executeNavigation(targetItem)
            return
        }

        if (item.fragmentClass == null && item.activityClass == null) {
            Log.i(TAG, "Clicked placeholder menu item: ${item.title}")
            Toast.makeText(context, "🎁 ${item.title} feature coming soon!", Toast.LENGTH_SHORT).show()
            return
        }

        val isSubscriptionPlanPage = item.fragmentClass == SubscriptionPlansFragment::class.java
        val userRole = sessionManager.getRole()
        val isManagerOnly = userRole.equals("manager", ignoreCase = true)

        if (isSubscriptionPlanPage && isManagerOnly) {
            Toast.makeText(context, "Subscription & Billing is managed exclusively by the Restaurant Owner.", Toast.LENGTH_LONG).show()
            return
        }

        val isReportsPage = item.fragmentClass == ReportsAnalyticsFragment::class.java
                || item.fragmentClass == StaffOrderHistoryFragment::class.java
                || item.fragmentClass == PaidOrderHistoryFragment::class.java
        val isSupportPage = item.title.contains("Help", ignoreCase = true) 
                || item.title.contains("Support", ignoreCase = true) 
                || item.title.contains("Privacy", ignoreCase = true)

        val isAllowedWhenExpired = isSubscriptionPlanPage || isReportsPage || isSupportPage

        if (!isAllowedWhenExpired) {
            fragment.viewLifecycleOwner.lifecycleScope.launch {
                val repository = SubscriptionRepository(context)
                val userSub = repository.getUserSubscriptionInfo()
                if (userSub.isExpired()) {
                    SubscriptionGuard.showExpiredDialog(context) {
                        switchScreen(SubscriptionPlansFragment())
                    }
                    return@launch
                }
                executeNavigation(item)
            }
        } else {
            executeNavigation(item)
        }
    }

    private fun executeNavigation(item: DrawerMenuItem) {
        item.activityClass?.let { activityClass ->
            Log.i(TAG, "Navigating to Activity: ${activityClass.simpleName}")
            menuAdapter?.setSelectedItem(0)
            val intent = Intent(context, activityClass)
            context.startActivity(intent)
            return
        }

        val targetContainer = containerId
        if (targetContainer == 0) {
            Log.e(TAG, "Error: Unknown activity container for navigation")
            return
        }

        item.fragmentClass?.let { fragmentClass ->
            val currentFragment = activity?.supportFragmentManager?.findFragmentById(targetContainer)
            if (currentFragment != null && currentFragment::class.java == fragmentClass) {
                return
            }

            try {
                val instantiatedFragment = fragmentClass.getDeclaredConstructor().newInstance()
                switchScreen(instantiatedFragment)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to instantiate fragment class: ${fragmentClass.simpleName}", e)
                Toast.makeText(context, "Error opening ${item.title}", Toast.LENGTH_SHORT).show()
            }
            return
        }
    }

    private fun switchScreen(targetFragment: Fragment) {
        val targetContainer = containerId
        if (targetContainer == 0) return

        Log.i(TAG, "Navigating to Fragment: ${targetFragment.javaClass.simpleName}")

        activity?.supportFragmentManager?.beginTransaction()?.apply {
            replace(targetContainer, targetFragment)
            addToBackStack(null)
            commit()
        }
    }

    fun refreshHeaderData() {
        viewModel.refreshData()
    }

    /**
     * Updates the Navigation Drawer profile header with current user session data.
     */
    fun updateDrawerHeader(restaurantName: String? = null) {
        viewModel.loadInitialData(restaurantName)
    }

    /**
     * Initializes the side navigation drawer with dynamic menu items.
     */
    fun initDrawerMenu() {
        val currentActivity = activity ?: return

        val (drawerLayout, navigationView) = when (currentActivity) {
            is ManagerHomeActivity -> currentActivity.binding.drawerLayout to currentActivity.binding.navigationView
            is SingleResOwnerHomeActivity -> currentActivity.activityBinding.drawerLayout to currentActivity.activityBinding.navigationView
            else -> null to null
        }

        if (drawerLayout == null || navigationView == null) return

        menuItems = viewModel.uiState.value.menuItems.toMutableList()

        val adapter = DrawerMenuAdapter(menuItems) { selectedMenu ->
            handleNavigation(selectedMenu)
            drawerLayout.closeDrawer(GravityCompat.START)
        }
        this.menuAdapter = adapter

        val rvMenu = navigationView.findViewById<RecyclerView>(R.id.rvDrawerMenu)
        rvMenu?.apply {
            layoutManager = LinearLayoutManager(context)
            this.adapter = adapter
        }

        renderDrawerState(viewModel.uiState.value)
    }

    private fun renderDrawerState(state: DrawerUiState) {
        val currentActivity = activity ?: return
        val navigationView = when (currentActivity) {
            is ManagerHomeActivity -> currentActivity.binding.navigationView
            is SingleResOwnerHomeActivity -> currentActivity.activityBinding.navigationView
            else -> null
        } ?: return

        val nameTv = navigationView.findViewById<TextView>(R.id.drawerProfileName)
        val roleTv = navigationView.findViewById<TextView>(R.id.drawerProfileRole)
        val trialBadgeTv = navigationView.findViewById<TextView>(R.id.tvDrawerTrialBadge)

        val profileImg = navigationView.findViewById<ShapeableImageView>(R.id.drawerProfileImage)
            ?: navigationView.findViewById<ImageView>(R.id.imgProfile)

        val logoUrl = sessionManager.getRestaurantLogoUrl()
        if (logoUrl.isNotEmpty() && profileImg != null) {
            profileImg.load(logoUrl) {
                crossfade(enable = true)
                placeholder(R.drawable.app_logo)
                error(R.drawable.app_logo)
            }
        } else {
            profileImg?.setImageResource(R.drawable.app_logo)
        }

        nameTv?.text = state.userName

        if (state.restaurantName.isNotEmpty()) {
            roleTv?.text = "${state.displayRole} • ${state.restaurantName}"
        } else {
            roleTv?.text = state.displayRole
        }

        val userRole = sessionManager.getRole()
        val isManagerOnly = userRole.equals("manager", ignoreCase = true)

        if (trialBadgeTv != null) {
            if (isManagerOnly) {
                trialBadgeTv.text = "🏢 Branch Manager"
                trialBadgeTv.setBackgroundResource(R.drawable.bg_pro_badge)
                trialBadgeTv.setTextColor(Color.parseColor("#D8B4FE"))
                trialBadgeTv.setOnClickListener(null)
            } else {
                when {
                    state.subscriptionStatus == SubscriptionStatus.EXPIRED || state.trialDaysRemaining <= 0 -> {
                        trialBadgeTv.text = "⚠️ Free Trial Expired"
                        trialBadgeTv.setBackgroundResource(R.drawable.bg_expired_badge)
                        trialBadgeTv.setTextColor(Color.parseColor("#EF5350"))
                    }
                    state.subscriptionStatus == SubscriptionStatus.TRIAL -> {
                        trialBadgeTv.text = "👑 ${state.trialDaysRemaining} Days Trial Left"
                        trialBadgeTv.setBackgroundResource(R.drawable.bg_trial_badge)
                        trialBadgeTv.setTextColor(Color.parseColor("#FFD54F"))
                    }
                    else -> {
                        trialBadgeTv.text = "⭐ PRO Member"
                        trialBadgeTv.setBackgroundResource(R.drawable.bg_pro_badge)
                        trialBadgeTv.setTextColor(Color.parseColor("#D8B4FE"))
                    }
                }

                trialBadgeTv.setOnClickListener {
                    handleNavigation(
                        DrawerMenuItem(
                            17,
                            "Subscription & Plans",
                            R.drawable.ic_card_payment_24dp,
                            fragmentClass = SubscriptionPlansFragment::class.java,
                        )
                    )
                    val drawerLayout = when (currentActivity) {
                        is ManagerHomeActivity -> currentActivity.binding.drawerLayout
                        is SingleResOwnerHomeActivity -> currentActivity.activityBinding.drawerLayout
                        else -> null
                    }
                    drawerLayout?.closeDrawer(GravityCompat.START)
                }
            }
        }

        if (state.menuItems.isNotEmpty()) {
            menuItems.clear()
            menuItems.addAll(state.menuItems)
            menuAdapter?.updateMenuItems(menuItems)
        }
    }

    /**
     * Cleanup resources if needed
     */
    fun destroy() {
        Log.d(TAG, "DrawerNavigationHelper destroy called")
    }
}
