package com.multirestro.app.staff_dash.kitchen_screens

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.multirestro.app.R
import com.multirestro.app.databinding.ActivityKitchenHomeBinding
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.notifications.NotificationHelper
import com.multirestro.app.notifications.NotificationPermissionHelper
import com.multirestro.app.staff_dash.kitchen_screens.service.KitchenNotificationService
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenPreparationFragment
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenInventoryFragment
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenOrderFragment
import com.multirestro.app.staff_dash.profile.StaffProfileFragment
import com.multirestro.app.notifications.alert.NotificationFragment
import androidx.lifecycle.lifecycleScope
import com.multirestro.app.subscription.repo.SubscriptionRepository
import com.multirestro.app.subscription.utils.SubscriptionGuard
import kotlinx.coroutines.launch
import com.multirestro.app.utils.AppRoleConstants

class KitchenHomeActivity : AppCompatActivity() {

    private lateinit var permissionHelper: NotificationPermissionHelper
    private lateinit var notificationHelper: NotificationHelper
    private lateinit var sessionManager: SessionManager

    private lateinit var binding: ActivityKitchenHomeBinding
    private var currentSelectedItem = R.id.kitchen_orderFragment
    private var backPressedTime: Long = 0

    // Tags to keep track of main base fragments in supportFragmentManager
    private val tags = object {
        val ORDER = "order"
        val KITCHEN = "kitchen"
        val INVENTORY = "inventory"
        val PROFILE = "profile"
        val NOTIFICATION = "notification"
        val CHANGE_PASSWORD = "change_password"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        binding = ActivityKitchenHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        permissionHelper = NotificationPermissionHelper(this)
        notificationHelper = NotificationHelper(this)
        sessionManager = SessionManager(this)

        startKitchenService()

        // Restore state if available
        if (savedInstanceState != null) {
            currentSelectedItem = savedInstanceState.getInt("currentSelectedItem", R.id.kitchen_orderFragment)
        }

        // Initialize fragments on first boot safely without replacing
        if (savedInstanceState == null) {
            initializeNavigationFramework()
        }

        val bottomNav = binding.incBottomNav.sharedBottomNavigation
        bottomNav.inflateMenu(R.menu.kitchen_bottom_nav_menu)

        // Listener to monitor menu selections
        bottomNav.setOnItemSelectedListener { item ->
            if (currentSelectedItem == item.itemId) {
                return@setOnItemSelectedListener true
            }

            val targetTag = when (item.itemId) {
                R.id.kitchen_orderFragment -> tags.ORDER
                R.id.kitchen_Fragment -> tags.KITCHEN
                R.id.kitchen_inventoryFragment -> tags.INVENTORY
                R.id.kitchen_profileFragment -> tags.PROFILE
                R.id.kitchen_notificationFragment -> tags.NOTIFICATION
                else -> null
            }

            if (targetTag != null) {
                Log.i("BottomNavDebug", "🧭 [KITCHEN BOTTOM NAV] User tapped tab: '$targetTag' (ItemId: ${item.itemId})")
                switchFragmentTo(targetTag)
                currentSelectedItem = item.itemId
                true
            } else {
                false
            }
        }

        // Sync selection on launch (especially if restored)
        bottomNav.selectedItemId = currentSelectedItem

        // --- NEW: DYNAMIC BACKSTACK MONITOR TO HIDE/SHOW BOTTOM NAV ---
        supportFragmentManager.addOnBackStackChangedListener {
            val isSubScreen = supportFragmentManager.backStackEntryCount > 0
            binding.incBottomNav.bottomNavContainer.visibility = if (isSubScreen) View.GONE else View.VISIBLE
        }

        // Optimized Back Press Routing
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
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

                // Standard "Root Home" behavior: Back to first tab, then finish with double-tap
                if (currentSelectedItem != R.id.kitchen_orderFragment) {
                    bottomNav.selectedItemId = R.id.kitchen_orderFragment
                } else {
                    if (backPressedTime + 2000 > System.currentTimeMillis()) {
                        finish()
                    } else {
                        android.widget.Toast.makeText(this@KitchenHomeActivity, "Press back again to exit", android.widget.Toast.LENGTH_SHORT).show()
                        backPressedTime = System.currentTimeMillis()
                    }
                }
            }
        })

        permissionHelper.askNotificationPermission()
        
        setupBottomNavigationVisibility()
    }

    override fun onStart() {
        super.onStart()
        checkSubscriptionStatus()
    }

    private fun checkSubscriptionStatus() {
        lifecycleScope.launch {
            try {
                val repository = SubscriptionRepository(this@KitchenHomeActivity)
                val userSub = repository.getUserSubscriptionInfo()
                if (userSub.isExpired()) {
                    SubscriptionGuard.showExpiredDialog(this@KitchenHomeActivity)
                }
            } catch (e: Exception) {
                Log.e("KitchenHome", "Subscription check error", e)
            }
        }
    }

    private fun setupBottomNavigationVisibility() {
        val role = sessionManager.getRole()
        val canAccessInventory = AppRoleConstants.isManagerRole(role) || com.multirestro.app.utils.AppRoleConstants.isKitchenRole(role)
        
        if (!canAccessInventory) {
            binding.incBottomNav.sharedBottomNavigation.menu.findItem(R.id.kitchen_inventoryFragment)?.isVisible = false
        }
    }

    fun hideBottomNavigation() {
        binding.incBottomNav.bottomNavContainer.visibility = View.GONE
    }

    fun showBottomNavigation() {
        binding.incBottomNav.bottomNavContainer.visibility = View.VISIBLE
    }

    /**
     * Instantiates all fragments once and hides the inactive ones.
     * This keeps data warm in background memory for instant loading.
     */
    private fun initializeNavigationFramework() {
        val fm = supportFragmentManager
        val order = fm.findFragmentByTag(tags.ORDER) ?: KitchenOrderFragment()
        val kitchen = fm.findFragmentByTag(tags.KITCHEN) ?: KitchenPreparationFragment()
        val inventory = fm.findFragmentByTag(tags.INVENTORY) ?: KitchenInventoryFragment()
        val profile = fm.findFragmentByTag(tags.PROFILE) ?: StaffProfileFragment()
        val notification = fm.findFragmentByTag(tags.NOTIFICATION) ?: NotificationFragment()

        val transaction = fm.beginTransaction().setReorderingAllowed(true)

        // Add all tabs to layout container if not already existing
        if (!order.isAdded) transaction.add(R.id.kitchen_fragment_container, order, tags.ORDER)
        if (!kitchen.isAdded) transaction.add(R.id.kitchen_fragment_container, kitchen, tags.KITCHEN).hide(kitchen)
        if (!inventory.isAdded) transaction.add(R.id.kitchen_fragment_container, inventory, tags.INVENTORY).hide(inventory)
        if (!profile.isAdded) transaction.add(R.id.kitchen_fragment_container, profile, tags.PROFILE).hide(profile)
        if (!notification.isAdded) transaction.add(R.id.kitchen_fragment_container, notification, tags.NOTIFICATION).hide(notification)

        // Show the default tab
        transaction.show(order)
        transaction.commit()
    }

    /**
     * Instantly shows the selected tab fragment and hides all others via memory tags.
     */
    private fun switchFragmentTo(targetTag: String) {
        val fm = supportFragmentManager
        val transaction = fm.beginTransaction().setReorderingAllowed(true)

        val allTags = listOf(tags.ORDER, tags.KITCHEN, tags.INVENTORY, tags.PROFILE, tags.NOTIFICATION)

        for (tag in allTags) {
            val fragment = fm.findFragmentByTag(tag)
            if (fragment != null) {
                if (tag == targetTag) {
                    transaction.show(fragment)
                } else {
                    transaction.hide(fragment)
                }
            }
        }
        transaction.commit()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("currentSelectedItem", currentSelectedItem)
    }

    private fun startKitchenService() {
        val intent = Intent(this, KitchenNotificationService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}
