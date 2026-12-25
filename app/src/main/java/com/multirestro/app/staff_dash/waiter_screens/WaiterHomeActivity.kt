package com.multirestro.app.staff_dash.waiter_screens

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.multirestro.app.R
import com.multirestro.app.databinding.ActivityWaiterHomeBinding
import com.multirestro.app.notifications.alert.NotificationFragment
import com.multirestro.app.staff_dash.waiter_screens.order.views.WaiterActiveOrdersFragment
import com.multirestro.app.staff_dash.profile.StaffProfileFragment
import com.multirestro.app.staff_dash.waiter_screens.table.views.WaiterTablesFragment
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.notifications.NotificationPermissionHelper
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.multirestro.app.subscription.repo.SubscriptionRepository
import com.multirestro.app.subscription.utils.SubscriptionGuard

class WaiterHomeActivity : AppCompatActivity() {

    private lateinit var permissionHelper: NotificationPermissionHelper
    private lateinit var binding: ActivityWaiterHomeBinding
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var sessionManager: SessionManager

    private var currentTag: String? = null
    private val TAG = "WaiterHomeActivity"

    companion object {
        private const val KEY_CURRENT_TAG = "current_tag"
        const val TAG_TABLES = "table"
        const val TAG_ORDERS = "order"
        const val TAG_LOGS = "alert"
        const val TAG_PROFILE = "profile"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        binding = ActivityWaiterHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        permissionHelper = NotificationPermissionHelper(this)
        sessionManager = SessionManager(this)
        bottomNav = binding.incBottomNav.sharedBottomNavigation
        bottomNav.inflateMenu(R.menu.waiter_bottom_nav_menu)

        setupBottomNavigation()
        setupBackstackListener()
        setupBackPress()

        if (savedInstanceState == null) {
            openTables()
        } else {
            currentTag = savedInstanceState.getString(KEY_CURRENT_TAG)
            navigateTo(currentTag ?: TAG_TABLES)
        }

        permissionHelper.askNotificationPermission()
    }

    override fun onStart() {
        super.onStart()
        checkSubscriptionStatus()
    }

    private fun checkSubscriptionStatus() {
        lifecycleScope.launch {
            try {
                val repository = SubscriptionRepository(this@WaiterHomeActivity)
                val userSub = repository.getUserSubscriptionInfo()
                if (userSub.isExpired()) {
                    SubscriptionGuard.showExpiredDialog(this@WaiterHomeActivity)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Subscription check error", e)
            }
        }
    }

    private fun setupBottomNavigation() {
        bottomNav.setOnItemSelectedListener { item ->
            val tag = when (item.itemId) {
                R.id.staff_tableFragment   -> TAG_TABLES
                R.id.staff_orderFragment   -> TAG_ORDERS
                R.id.staff_logFragment     -> TAG_LOGS
                R.id.staff_profileFragment -> TAG_PROFILE
                else -> return@setOnItemSelectedListener false
            }
            Log.i("BottomNavDebug", "🧭 [WAITER BOTTOM NAV] User tapped tab: '$tag' (ItemId: ${item.itemId})")
            loadFragment(tag)
            true
        }
    }

    /**
     * Automatic Bottom Nav Visibility: 
     * Hides nav when we are in a sub-screen (backstack > 0)
     */
    private fun setupBackstackListener() {
        supportFragmentManager.addOnBackStackChangedListener {
            val isSubScreen = supportFragmentManager.backStackEntryCount > 0
            binding.incBottomNav.bottomNavContainer.visibility = if (isSubScreen) View.GONE else View.VISIBLE
        }
    }

    fun openTables() = navigateTo(TAG_TABLES)
    fun openOrders() = navigateTo(TAG_ORDERS)
    fun openAlerts() = navigateTo(TAG_LOGS)
    fun openProfile() = navigateTo(TAG_PROFILE)

    fun navigateTo(tag: String) {
        when (tag) {
            TAG_TABLES  -> bottomNav.selectedItemId = R.id.staff_tableFragment
            TAG_ORDERS  -> bottomNav.selectedItemId = R.id.staff_orderFragment
            TAG_LOGS    -> bottomNav.selectedItemId = R.id.staff_logFragment
            TAG_PROFILE -> bottomNav.selectedItemId = R.id.staff_profileFragment
        }
    }

    fun loadFragment(tag: String) {
        if (currentTag == tag) return

        val transaction = supportFragmentManager.beginTransaction()
        
        // Hide existing
        currentTag?.let { oldTag ->
            supportFragmentManager.findFragmentByTag(oldTag)?.let { transaction.hide(it) }
        }

        // Show/Add target
        var targetFragment = supportFragmentManager.findFragmentByTag(tag)
        if (targetFragment == null) {
            targetFragment = when (tag) {
                TAG_TABLES  -> WaiterTablesFragment()
                TAG_ORDERS  -> WaiterActiveOrdersFragment()
                TAG_LOGS    -> NotificationFragment()
                TAG_PROFILE -> StaffProfileFragment()
                else        -> WaiterTablesFragment()
            }
            transaction.add(R.id.waiter_fragment_container, targetFragment, tag)
        } else {
            transaction.show(targetFragment)
        }

        transaction.commit()
        currentTag = tag
    }

    private var backPressedTime: Long = 0

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (supportFragmentManager.backStackEntryCount > 0) {
                        supportFragmentManager.popBackStack()
                        return
                    }

                    // If this activity is NOT the root (e.g. opened from Manager Dash), just go back
                    if (!isTaskRoot) {
                        finish()
                        return
                    }

                    // Standard "Root Home" behavior: Back to first tab, then exit toast
                    if (currentTag != TAG_TABLES) {
                        openTables()
                    } else {
                        if (backPressedTime + 2000 > System.currentTimeMillis()) {
                            finish()
                        } else {
                            Toast.makeText(this@WaiterHomeActivity, "Press back again to exit", Toast.LENGTH_SHORT).show()
                            backPressedTime = System.currentTimeMillis()
                        }
                    }
                }
            }
        )
    }

    fun hideBottomNavigation() { binding.incBottomNav.bottomNavContainer.visibility = View.GONE }
    fun showBottomNavigation() { binding.incBottomNav.bottomNavContainer.visibility = View.VISIBLE }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_CURRENT_TAG, currentTag)
    }
}
