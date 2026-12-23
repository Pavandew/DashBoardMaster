package com.multirestro.app.manager_single_res_dash.views

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentManagerDashboardBinding
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.manager_single_res_dash.ManagerHomeActivity
import com.multirestro.app.manager_single_res_dash.SingleResOwnerHomeActivity
import com.multirestro.app.manager_single_res_dash.adapter.ManagerDashboardAdapter
import com.multirestro.app.manager_single_res_dash.models.DrawerMenuItem
import com.multirestro.app.manager_single_res_dash.utils.DrawerNavigationHelper
import com.multirestro.app.manager_single_res_dash.viewModel.ManagerDashboardViewModel
import coil.load
import com.multirestro.app.staff_dash.billing_screens.views.CashierBillingFragment
import com.multirestro.app.staff_dash.billing_screens.views.CashierOrderFragment
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenOrderFragment
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenPreparationFragment
import com.multirestro.app.staff_dash.waiter_screens.order.views.WaiterActiveOrdersFragment
import com.multirestro.app.staff_dash.waiter_screens.table.views.WaiterTablesFragment
import com.multirestro.app.subscription.utils.SubscriptionExpiryUiHelper
import com.multirestro.app.subscription.views.SubscriptionPlansFragment
import kotlinx.coroutines.launch

class ManagerDashboardFragment : Fragment() {

    private var _binding: FragmentManagerDashboardBinding? = null
    private val binding get() = _binding!!
    
    private lateinit var navigationHelper: DrawerNavigationHelper
    private lateinit var sessionManager: SessionManager
    private val viewModel: ManagerDashboardViewModel by viewModels()
    private lateinit var dashboardAdapter: ManagerDashboardAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentManagerDashboardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i("ManagerDashboardFragment", "Navigation: ManagerDashboardFragment Opened")
        sessionManager = SessionManager(requireContext())
        
        // 1. Initialize central navigation engine helper
        navigationHelper = DrawerNavigationHelper(this)

        configureHeaderNavigationAndProfile()
        initializeMainDashboardAdapter()
        subscribeToDashboardData()
        
        navigationHelper.initDrawerMenu()
        
        // 3. Start real-time tracking for status badges, today's sales overview, top selling dishes, and shift sales trend
        val managerId = sessionManager.getRestaurantId()
        viewModel.startRealTimeOrderStatusTracking(managerId)
        viewModel.loadRestaurantDetails(managerId, sessionManager)
        
        // 4. Update Drawer Header immediately with available User Info
        navigationHelper.updateDrawerHeader()

        // 5. Check subscription trial expiration status via modular UI Helper
        SubscriptionExpiryUiHelper.checkAndBindExpiryBanner(
            context = requireContext(),
            lifecycleOwner = viewLifecycleOwner,
            bannerBinding = binding.incSubscriptionExpiryBanner,
            onUpgradeClicked = {
                navigationHelper.handleNavigation(
                    DrawerMenuItem(
                        id = 17,
                        title = "Subscription & Plans",
                        iconRes = R.drawable.ic_card_payment_24dp,
                        fragmentClass = SubscriptionPlansFragment::class.java
                    )
                )
            }
        )
    }

    /**
     * Binds UI components to the ViewModel's data flows for reactive dashboard updates.
     */
    private fun subscribeToDashboardData() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // Observe Consolidated Dashboard UI State (Unified single collector to eliminate redundant notifyDataSetChanged calls)
                launch {
                    viewModel.dashboardState.collect { state ->
                        dashboardAdapter.updateData(
                            newMetrics = state.metrics,
                            newSummary = state.summary,
                            newTopSelling = state.topSelling,
                            isExpanded = state.isQuickActionsExpanded,
                            newTrend = state.trend
                        )
                    }
                }

                // Observe Restaurant Name
                launch {
                    viewModel.restaurantName.collect { name ->
                        if (name.isNotEmpty()) {
                            binding.masterDashHeader.txtRestaurantName.text = "$name ▾"
                            navigationHelper.updateDrawerHeader(name)
                        }
                    }
                }

                // Observe Restaurant Logo URL
                launch {
                    viewModel.restaurantLogoUrl.collect { logoUrl ->
                        if (!logoUrl.isNullOrEmpty()) {
                            binding.masterDashHeader.imgProfile.load(logoUrl) {
                                crossfade(true)
                                placeholder(R.drawable.app_logo)
                                error(R.drawable.app_logo)
                            }
                        } else {
                            binding.masterDashHeader.imgProfile.setImageResource(R.drawable.app_logo)
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshHeaderData()
    }

    private fun refreshHeaderData() {
        val header = binding.masterDashHeader
        val userName = sessionManager.getUserName() ?: "Manager"
        val greeting = getTimeBasedGreeting()
        header.txtGreeting.text = "$greeting, $userName 👋"

        val resName = sessionManager.getRestaurantName()
        if (resName.isNotEmpty()) {
            header.txtRestaurantName.text = "$resName ▾"
        }

        val logoUrl = sessionManager.getRestaurantLogoUrl()
        if (logoUrl.isNotEmpty()) {
            header.imgProfile.load(logoUrl) {
                crossfade(true)
                placeholder(R.drawable.app_logo)
                error(R.drawable.app_logo)
            }
        }

        val ownerUid = sessionManager.getRestaurantId()
        if (ownerUid.isNotEmpty()) {
            viewModel.loadRestaurantDetails(ownerUid, sessionManager, forceRefresh = false)
        }

        if (::navigationHelper.isInitialized) {
            navigationHelper.refreshHeaderData()
        }
    }

    /**
     * Sets up the dashboard greeting, navigation drawer triggers, and restaurant profile details.
     */
    private fun configureHeaderNavigationAndProfile() {
        val header = binding.masterDashHeader
        
        // 1. Set personalized time-based greeting
        val userName = sessionManager.getUserName() ?: "Manager"
        val greeting = getTimeBasedGreeting()
        header.txtGreeting.text = "$greeting, $userName 👋"

        header.btnDrawerMenu.setOnClickListener {
            Log.d("ManagerDashboard", "Action: Drawer Menu button clicked")
            when (val currentActivity = activity) {
                is ManagerHomeActivity -> currentActivity.openNavigationDrawer()
                is SingleResOwnerHomeActivity -> currentActivity.openNavigationDrawer()
            }
        }
        
        // 2. Set up click listeners for the Bottom Sheet
        val clickListener = View.OnClickListener {
            Log.i("ManagerDashboard", "Action: Restaurant Name/Profile clicked - Opening Bottom Sheet")
            val ownerUid = sessionManager.getRestaurantId()
            if (ownerUid.isNotEmpty()) {
                if (childFragmentManager.findFragmentByTag("ResDetails") == null) {
                    RestaurantDetailsBottomSheet.newInstance(ownerUid).show(childFragmentManager, "ResDetails")
                }
            } else {
                Log.w("ManagerDashboard", "Warning: Cannot open bottom sheet, User ID is empty")
            }
        }
        
        header.txtRestaurantName.setOnClickListener(clickListener)
        header.imgProfile.setOnClickListener(clickListener)
    }

    /**
     * Configures the main RecyclerView and its multi-view adapter.
     */
    private fun initializeMainDashboardAdapter() {
        dashboardAdapter = ManagerDashboardAdapter(
            viewModel.todayMetrics.value, 
            viewModel.orderStatusSummary.value, 
            viewModel.topSellingItems.value,
            viewModel.isQuickActionsExpanded.value,
            viewModel.todaySalesTrend.value,
            onQuickActionClicked = { actionType ->
                val isPosAction = actionType != ManagerDashboardAdapter.QuickActionType.REPORTS && actionType != ManagerDashboardAdapter.QuickActionType.CUSTOMERS
                
                viewLifecycleOwner.lifecycleScope.launch {
                    if (isPosAction) {
                        val repository = com.multirestro.app.subscription.repo.SubscriptionRepository(requireContext())
                        val userSub = repository.getUserSubscriptionInfo()
                        if (userSub.isExpired()) {
                            com.multirestro.app.subscription.utils.SubscriptionGuard.showExpiredDialog(requireContext()) {
                                val containerId = com.multirestro.app.utils.NavigationUtils.getHostContainerId(activity)
                                val targetContainer = if (containerId != 0) containerId else R.id.single_owner_fragmentContainer
                                parentFragmentManager.beginTransaction()
                                    .replace(targetContainer, com.multirestro.app.subscription.views.SubscriptionPlansFragment())
                                    .addToBackStack("subscription_flow")
                                    .commit()
                            }
                            return@launch
                        }
                    }

                    val simulatedItem = when (actionType) {
                        ManagerDashboardAdapter.QuickActionType.WAITER_TABLES -> 
                            DrawerMenuItem(1, "Manage Floor Tables", 0, fragmentClass = WaiterTablesFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.WAITER_ORDERS -> 
                            DrawerMenuItem(2, "Track Active Orders", 0, fragmentClass = WaiterActiveOrdersFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.KITCHEN_ORDERS -> 
                            DrawerMenuItem(4, "Live Order Station", 0, fragmentClass = KitchenOrderFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.KITCHEN_PREP -> 
                            DrawerMenuItem(5, "Cooking Workstation", 0, fragmentClass = KitchenPreparationFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.BILLING_MAIN -> 
                            DrawerMenuItem(7, "Settlement Center", 0, fragmentClass = CashierBillingFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.BILLING_ORDERS -> 
                            DrawerMenuItem(8, "Quick Bill Counter", 0, fragmentClass = CashierOrderFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.ADD_STAFF -> 
                            DrawerMenuItem(10, "Staff Management", 0, fragmentClass = StaffManagementFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.MENU -> 
                            DrawerMenuItem(9, "Menu Management", 0, fragmentClass = MenuManagementFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.FLOOR_TABLE ->
                            DrawerMenuItem(3, "Table Management", 0, fragmentClass = TableManagementFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.REPORTS -> 
                            DrawerMenuItem(11, "Report & History", 0, fragmentClass = ReportsAnalyticsFragment::class.java)
                        ManagerDashboardAdapter.QuickActionType.CUSTOMERS -> 
                            DrawerMenuItem(12, "Customer Insights", 0, fragmentClass = CustomerManagementFragment::class.java)
                    }

                    navigationHelper.handleNavigation(simulatedItem)
                }
            },
            onToggleQuickActions = {
                viewModel.toggleQuickActionsExpanded()
            },
            onSummaryClicked = { status ->
                val simulatedItem = when (status) {
                    "KITCHEN" ->
                        DrawerMenuItem(4, "Kitchen Screen", 0, fragmentClass = KitchenOrderFragment::class.java)
                    "READY" ->
                        DrawerMenuItem(2, "Waiter Orders", 0, fragmentClass = WaiterActiveOrdersFragment::class.java)
                    "SERVED", "CANCELLED" ->
                        DrawerMenuItem(7, "Billing Screen", 0, fragmentClass = CashierBillingFragment::class.java)
                    else ->
                        DrawerMenuItem(1, "Take Orders", 0, fragmentClass = WaiterTablesFragment::class.java)
                }
                navigationHelper.handleNavigation(simulatedItem)
            }
        )

        binding.mainDashboardRecyclerView.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = dashboardAdapter
        }
    }

    private fun getTimeBasedGreeting(): String {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Good Morning"
            in 12..16 -> "Good Afternoon"
            in 17..21 -> "Good Evening"
            else -> "Good Evening"
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        navigationHelper.destroy()
        _binding = null
    }
}
