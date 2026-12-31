package com.multirestro.app.login

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.multirestro.app.R
import com.multirestro.app.databinding.ActivitySplashBinding
import com.multirestro.app.manager_single_res_dash.ManagerHomeActivity
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.staff_dash.billing_screens.CashierHomeActivity
import com.multirestro.app.staff_dash.kitchen_screens.KitchenHomeActivity
import com.multirestro.app.staff_dash.waiter_screens.WaiterHomeActivity
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.manager_single_res_dash.SingleResOwnerHomeActivity
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.SplashAnimationHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.jvm.java

class SplashActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "SplashActivity"
        private const val MIN_SPLASH_DURATION_MS = 1500L
    }

    private lateinit var binding: ActivitySplashBinding
    private lateinit var sessionManager: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // 🔴 ABSOLUTE FIX for Android App Restart Issue:
        // If this activity is not the root of the task, it means the app was already 
        // running and Android is incorrectly trying to start it again from Splash.
        // We finish immediately to let the existing task stack show.
        if (!isTaskRoot) {
            finish()
            return
        }

        enableEdgeToEdge()

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        sessionManager = SessionManager(this)

        setupVersionName()
        startAnimation()
        checkLoginState()
    }

    private fun setupVersionName() {
        try {
            val pInfo = packageManager.getPackageInfo(packageName, 0)
            val versionName = pInfo.versionName ?: "1.0"
            binding.tvAppVersion.text = getString(R.string.splash_version_format, versionName)
        } catch (e: Exception) {
            binding.tvAppVersion.text = getString(R.string.splash_version_format, "1.0")
        }
    }

    private fun startAnimation() {
        SplashAnimationHelper.startChoreographedSplashEntrance(
            logoView = binding.ivLogo,
            taglineView = binding.tvTagline,
            loadingView = binding.pbSplashLoading,
            footerView = binding.layoutFooter
        )
    }

    private fun checkLoginState() {
        lifecycleScope.launch {
            val startTime = System.currentTimeMillis()
            val isLoggedIn = sessionManager.isLoggedIn()
            val role = sessionManager.getRole()

            if (isLoggedIn) {
                Log.d(TAG, "SESSION ACTIVE: User logged in as role: $role")
                val cleanRole = role.lowercase().trim()
                if (cleanRole == AppRoleConstants.ROLE_OWNER_SINGLE && sessionManager.isRestaurantSetup()) {
                    val resId = sessionManager.getRestaurantId()
                    if (resId.isNotEmpty()) {
                        try {
                            val doc = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                .collection(AppConstants.COLLECTION_RESTAURANTS)
                                .document(resId)
                                .get()
                                .await()

                            if (!doc.exists()) {
                                Log.w(TAG, "Restaurant document '$resId' missing from Firestore. Auto-healing session to setup mode.")
                                sessionManager.setRestaurantSetup(false)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to verify restaurant existence: ${e.message}")
                        }
                    }
                }

                val elapsedTime = System.currentTimeMillis() - startTime
                if (elapsedTime < MIN_SPLASH_DURATION_MS) {
                    delay(MIN_SPLASH_DURATION_MS - elapsedTime)
                }

                navigateToDashboard(role)
            } else {
                Log.w(TAG, "NO SESSION: No user logged in. Redirecting to Visitor Portal.")
                val elapsedTime = System.currentTimeMillis() - startTime
                if (elapsedTime < MIN_SPLASH_DURATION_MS) {
                    delay(MIN_SPLASH_DURATION_MS - elapsedTime)
                }
                startActivity(Intent(this@SplashActivity, ActivityVisitorPortal::class.java))
                finish()
            }
        }
    }
    private fun navigateToDashboard(role: String) {
        // Normalizing the role string eliminates bugs caused by case mismatch (e.g., "Waiter" vs "waiter")
        val cleanRole = role.lowercase().trim()
        val selectedPortal = sessionManager.getSelectedPortal()

        val nextIntent = when {
            selectedPortal == AppRoleConstants.PORTAL_ADMIN_PANEL || AppRoleConstants.isSuperAdminRole(cleanRole) -> {
                Log.d(TAG, "Routing to Super Admin Panel Workspace")
                Intent(this, AdminPanelHomeActivity::class.java)
            }
            cleanRole == AppRoleConstants.ROLE_OWNER_SINGLE || cleanRole == AppRoleConstants.ROLE_OWNER_MULTI -> {
                if (sessionManager.isRestaurantSetup()) {
                    Intent(this, ManagerHomeActivity::class.java)
                } else {
                    Intent(this, SingleResOwnerHomeActivity::class.java)
                }
            }
            cleanRole == AppRoleConstants.ROLE_MANAGER -> {
                Intent(this, ManagerHomeActivity::class.java)
            }
            AppRoleConstants.isWaiterRole(cleanRole) -> {
                Log.d(TAG, "Routing to Waiter Workspace")
                Intent(this, WaiterHomeActivity::class.java)
            }
            AppRoleConstants.isKitchenRole(cleanRole) -> {
                Log.d(TAG, "Routing to Kitchen Workspace KDS")
                Intent(this, KitchenHomeActivity::class.java)
            }
            AppRoleConstants.isCashierRole(cleanRole) -> {
                Log.d(TAG, "Routing to Billing Checkout Workspace")
                Intent(this, CashierHomeActivity::class.java)
            }
            else -> {
                Log.w(TAG, "⚠️ INVALID ROLE: Found unexpected role string: '$role'. Redirecting to portal.")
                Intent(this, ActivityVisitorPortal::class.java)
            }
        }

        // Pass any extras (like orderId from a notification) forward to the next screen
        intent.extras?.let { nextIntent.putExtras(it) }

        startActivity(nextIntent)
        finish()
    }
}
