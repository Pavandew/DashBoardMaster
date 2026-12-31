package com.multirestro.app.manager_single_res_dash

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.multirestro.app.R
import com.multirestro.app.databinding.ActivitySingleResOwnerHomeBinding
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.manager_single_res_dash.registration_form_screen.viewModel.RegistrationDataViewModel
import com.multirestro.app.manager_single_res_dash.registration_form_screen.views.FormStep1Fragment
import com.multirestro.app.manager_single_res_dash.registration_form_screen.views.FormStep2Fragment
import com.multirestro.app.manager_single_res_dash.registration_form_screen.views.FormStep3Fragment
import com.multirestro.app.manager_single_res_dash.registration_form_screen.views.FormStep4Fragment
import com.multirestro.app.manager_single_res_dash.registration_form_screen.views.FormStep5Fragment
import com.multirestro.app.notifications.NotificationPermissionHelper

class SingleResOwnerHomeActivity : AppCompatActivity() {

    private lateinit var permissionHelper: NotificationPermissionHelper
    private var _binding: ActivitySingleResOwnerHomeBinding? = null
    val activityBinding get() = _binding!!
    private lateinit var sessionManager: SessionManager
    private val dataViewModel: RegistrationDataViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        sessionManager = SessionManager(this)

        val isEditMode = intent.getBooleanExtra(AppConstants.EXTRA_EDIT_MODE, false)
        val startStep = intent.getIntExtra(AppConstants.EXTRA_START_STEP, 1)

        // 1. FAST ROUTING: Check setup status before inflating any UI
        // Bypass if we are explicitly coming here to EDIT
        if (sessionManager.isRestaurantSetup() && !isEditMode) {
            val intent = Intent(this, ManagerHomeActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(intent)
            finish()
            return
        }

        enableEdgeToEdge()

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        _binding = ActivitySingleResOwnerHomeBinding.inflate(layoutInflater)
        setContentView(activityBinding.root)

        permissionHelper = NotificationPermissionHelper(this)

        if (isEditMode) {
            dataViewModel.setEditMode(true)
        }

        // RESTORE DRAFT ONLY IF BELONGS TO CURRENT LOGGED-IN USER
        val currentUid = sessionManager.getUid()
        val currentPhone = sessionManager.getPhone().orEmpty()
        val currentName = sessionManager.getUserName().orEmpty()

        val draft = sessionManager.getRegistrationDraft()
        if (draft != null) {
            val draftUid = draft.ownerUid
            val draftPhone = draft.getUnifiedMobile10Digits()
            val cleanCurrentPhone = currentPhone.replace("[^0-9]".toRegex(), "")

            if ((currentUid.isNotEmpty() && draftUid == currentUid) ||
                (cleanCurrentPhone.isNotEmpty() && draftPhone.contains(cleanCurrentPhone))) {
                android.util.Log.i("SingleResOwnerHome", "Restoring valid draft belonging to current user: $currentUid")
                dataViewModel.restoreFromDraft(draft)
            } else {
                android.util.Log.w("SingleResOwnerHome", "Purging stale draft from previous user session")
                sessionManager.clearRegistrationDraft()
                dataViewModel.initForNewUser(
                    uid = currentUid,
                    fullName = currentName,
                    mobile = currentPhone
                )
            }
        } else {
            android.util.Log.i("SingleResOwnerHome", "No draft found. Initializing fresh form for user: $currentUid")
            dataViewModel.initForNewUser(
                uid = currentUid,
                fullName = currentName,
                mobile = currentPhone
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(activityBinding.mainContent) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        ViewCompat.setOnApplyWindowInsetsListener(activityBinding.navigationView) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, systemBars.top, 0, 0)
            insets
        }

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (activityBinding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    activityBinding.drawerLayout.closeDrawer(GravityCompat.START)
                } else if (supportFragmentManager.backStackEntryCount > 0) {
                    supportFragmentManager.popBackStack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        loadRestaurantDetailsForm(startStep)
    }

    private fun loadRestaurantDetailsForm(startStep: Int = 1) {
        val fragment = when (startStep) {
            1 -> FormStep1Fragment()
            2 -> FormStep2Fragment()
            3 -> FormStep3Fragment()
            4 -> FormStep4Fragment()
            5 -> FormStep5Fragment()
            else -> FormStep1Fragment()
        }

        supportFragmentManager.beginTransaction()
            .replace(R.id.single_owner_fragmentContainer, fragment)
            .commit()

        // Match activity background to form
        activityBinding.root.setBackgroundResource(R.color.bg_form_light)

        // Disable Drawer for Setup Form to keep user focused
        activityBinding.drawerLayout.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
    }

    fun openNavigationDrawer() {
        if (!activityBinding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
            activityBinding.drawerLayout.openDrawer(GravityCompat.START)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        _binding = null
    }
}
