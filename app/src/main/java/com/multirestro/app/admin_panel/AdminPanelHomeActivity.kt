package com.multirestro.app.admin_panel

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.multirestro.app.R
import com.multirestro.app.admin_panel.create_outlet.AdminCreateOutletFragment
import com.multirestro.app.admin_panel.dashboard.AdminDashboardFragment
import com.multirestro.app.admin_panel.logs.AdminLogsFragment
import com.multirestro.app.admin_panel.outlets.AdminOutletListFragment
import com.multirestro.app.admin_panel.settings.AdminProfileFragment
import com.multirestro.app.admin_panel.settings.SettingsDrawerManager
import com.multirestro.app.databinding.ActivityAdminPanelHomeBinding
import com.multirestro.app.login.views.ChangePasswordFragment
import com.multirestro.app.notifications.NotificationPermissionHelper

class AdminPanelHomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAdminPanelHomeBinding
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var settingsDrawerManager: SettingsDrawerManager
    private lateinit var permissionHelper: NotificationPermissionHelper

    private var currentTag: String? = null
    private var pendingTag: String? = null
    private val TAG = "AdminPanelHomeActivity"

    companion object {
        private const val KEY_CURRENT_TAG = "current_tag"

        const val TAG_DASHBOARD = "dashboard"
        const val TAG_CREATE = "create"
        const val TAG_RESTAURANTS = "restaurants"
        const val TAG_LOGS = "logs"
        const val TAG_PROFILE = "profile"
        const val TAG_CHANGE_PASSWORD = "change_password"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Log.d(TAG, "onCreate: AdminPanelHomeActivity initialized")

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        binding = ActivityAdminPanelHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)

        permissionHelper = NotificationPermissionHelper(this)

        bottomNav = binding.incBottomNav.sharedBottomNavigation
        bottomNav.inflateMenu(R.menu.bottom_nav_menu)

        setupBottomNavigation()
        setupDrawer()
        setupBackPress()

        if (savedInstanceState == null) {
            Log.i(TAG, "onCreate: Fresh launch, loading Admin Dashboard")
            openDashboard()
        } else {
            currentTag = savedInstanceState.getString(KEY_CURRENT_TAG)
            Log.d(TAG, "onCreate: Restoring state, currentTag: $currentTag")
            navigateTo(currentTag ?: TAG_DASHBOARD)
        }

        permissionHelper.askNotificationPermission()
    }

    private fun setupBottomNavigation() {
        bottomNav.setOnItemSelectedListener { item ->
            val tag = when (item.itemId) {
                R.id.dashboardFragment -> TAG_DASHBOARD
                R.id.createNewResFragment -> TAG_CREATE
                R.id.resListsFragment -> TAG_RESTAURANTS
                R.id.logFragment -> TAG_LOGS
                R.id.settingFragment -> pendingTag ?: TAG_PROFILE
                else -> return@setOnItemSelectedListener false
            }

            pendingTag = null
            navigateTo(tag)
            true
        }
    }

    fun navigateTo(tag: String) {
        if (currentTag == tag) return

        val fragment = getOrCreateFragment(tag)
        val transaction = supportFragmentManager.beginTransaction()

        supportFragmentManager.findFragmentByTag(currentTag)?.let {
            transaction.hide(it)
        }

        if (fragment.isAdded) {
            transaction.show(fragment)
        } else {
            transaction.add(R.id.home_fragment_container, fragment, tag)
        }

        transaction.commit()
        currentTag = tag
        updateBottomNavSelection(tag)
    }

    private fun getOrCreateFragment(tag: String): Fragment {
        return supportFragmentManager.findFragmentByTag(tag) ?: when (tag) {
            TAG_DASHBOARD -> AdminDashboardFragment()
            TAG_CREATE -> AdminCreateOutletFragment()
            TAG_RESTAURANTS -> AdminOutletListFragment()
            TAG_LOGS -> AdminLogsFragment()
            TAG_PROFILE -> AdminProfileFragment()
            TAG_CHANGE_PASSWORD -> ChangePasswordFragment.newInstance("", "", "", "", false)
            else -> AdminDashboardFragment()
        }
    }

    private fun updateBottomNavSelection(tag: String) {
        val itemId = when (tag) {
            TAG_DASHBOARD -> R.id.dashboardFragment
            TAG_CREATE -> R.id.createNewResFragment
            TAG_RESTAURANTS -> R.id.resListsFragment
            TAG_LOGS -> R.id.logFragment
            TAG_PROFILE, TAG_CHANGE_PASSWORD -> R.id.settingFragment
            else -> R.id.dashboardFragment
        }

        if (bottomNav.selectedItemId != itemId) {
            bottomNav.menu.findItem(itemId)?.isChecked = true
        }
    }

    private fun setupDrawer() {
        settingsDrawerManager = SettingsDrawerManager(this, binding)
        settingsDrawerManager.setupDrawer()
    }

    fun openDrawer() {
        binding.drawerLayout.openDrawer(GravityCompat.START)
    }

    fun openDashboard() { navigateTo(TAG_DASHBOARD) }
    fun openCreateRestaurant() { navigateTo(TAG_CREATE) }
    fun openRestaurantList() { navigateTo(TAG_RESTAURANTS) }
    fun openLogs() { navigateTo(TAG_LOGS) }
    fun openProfile() {
        pendingTag = TAG_PROFILE
        navigateTo(TAG_PROFILE)
    }
    fun openChangePassword() {
        pendingTag = TAG_CHANGE_PASSWORD
        navigateTo(TAG_CHANGE_PASSWORD)
    }

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    binding.drawerLayout.closeDrawer(GravityCompat.START)
                    return
                }

                if (currentTag != TAG_DASHBOARD) {
                    openDashboard()
                    return
                }

                finish()
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_CURRENT_TAG, currentTag)
    }
}
