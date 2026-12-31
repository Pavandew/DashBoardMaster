package com.multirestro.app.login.views

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doOnTextChanged
import com.multirestro.app.R
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.appcompat.app.AlertDialog
import com.multirestro.app.databinding.ActivityLoginBinding
import com.multirestro.app.databinding.DialogForgotPasswordCustomBinding
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.login.uistate.LoginUiState
import com.multirestro.app.login.viewmodel.LoginViewModel
import com.multirestro.app.manager_single_res_dash.ManagerHomeActivity
import com.multirestro.app.manager_single_res_dash.SingleResOwnerHomeActivity
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.SessionManager
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.NetworkUtils
import com.multirestro.app.popup_manager.MultiRestroLoadingDialog
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {
    private lateinit var binding: ActivityLoginBinding
    private val viewModel: LoginViewModel by viewModels()
    private lateinit var sessionManager: SessionManager
    private val loadingDialog by lazy { MultiRestroLoadingDialog(this) }
    private val TAG = "LoginActivity"
    private var portalAccentColor: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        Log.d(TAG, "onCreate: Login Activity started")

        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.root.setPadding(0, 0, 0, 0)
            binding.loginContentContainer.setPadding(
                binding.loginContentContainer.paddingLeft,
                systemBars.top + 12,
                binding.loginContentContainer.paddingRight,
                systemBars.bottom + 28
            )
            insets
        }


        sessionManager = SessionManager(this)

        setupPortalTheme()
        clickListeners()
        observeState()
    }

    private fun setupPortalTheme() {
        val selectedPortal = sessionManager.getSelectedPortal()
        val portalBadge = binding.loginItem.tvPortalBadge
        val portalIconHint = binding.loginItem.tvPortalIconHint
        val portalWhoDesc = binding.loginItem.tvPortalWhoDescription

        binding.loginItem.cardPortalInfo.visibility = View.VISIBLE

        when (selectedPortal) {
            AppRoleConstants.PORTAL_ADMIN_PANEL, AppRoleConstants.PORTAL_MULTI_RESTAURANT -> {
                portalAccentColor = androidx.core.content.ContextCompat.getColor(this, R.color.white_neon_primary)
                val primaryColor = portalAccentColor

                portalBadge.text = getString(R.string.portal_multi_badge)
                portalIconHint.text = "👑 Enterprise"
                portalWhoDesc.text = getString(R.string.portal_multi_who)

                portalBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(primaryColor)
                binding.loginItem.loginBtn.backgroundTintList = android.content.res.ColorStateList.valueOf(primaryColor)
                binding.loginItem.loginTvForgotPassword.setTextColor(primaryColor)
                binding.loginItem.loginCreateAccTv.setTextColor(primaryColor)
                binding.loginItem.loginPhoneLayout.boxStrokeColor = primaryColor
                binding.loginItem.loginPasswordLayout.boxStrokeColor = primaryColor
                val accentTint = android.content.res.ColorStateList.valueOf(primaryColor)
                binding.loginItem.loginPasswordLayout.setEndIconTintList(accentTint)

                binding.loginItem.loginCreateAccTv.visibility = View.GONE
                binding.loginItem.loginDontHaveCreateAccTv.visibility = View.GONE
            }
            AppRoleConstants.PORTAL_STAFF -> {
                portalAccentColor = androidx.core.content.ContextCompat.getColor(this, R.color.portal_staff_primary)
                val orangeColor = portalAccentColor

                portalBadge.text = getString(R.string.portal_staff_badge)
                portalIconHint.text = "👨‍🍳 Staff Ops"
                portalWhoDesc.text = getString(R.string.portal_staff_who)

                portalBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(orangeColor)
                binding.loginItem.loginBtn.backgroundTintList = android.content.res.ColorStateList.valueOf(orangeColor)
                binding.loginItem.loginTvForgotPassword.setTextColor(orangeColor)
                binding.loginItem.loginCreateAccTv.setTextColor(orangeColor)
                binding.loginItem.loginPhoneLayout.boxStrokeColor = orangeColor
                binding.loginItem.loginPasswordLayout.boxStrokeColor = orangeColor
                val accentTint = android.content.res.ColorStateList.valueOf(orangeColor)
                binding.loginItem.loginPasswordLayout.setEndIconTintList(accentTint)

                binding.loginItem.loginCreateAccTv.visibility = View.GONE
                binding.loginItem.loginDontHaveCreateAccTv.visibility = View.GONE
            }
            else -> {
                portalAccentColor = androidx.core.content.ContextCompat.getColor(this, R.color.white_neon_primary)
                val purpleColor = portalAccentColor

                portalBadge.text = getString(R.string.portal_owner_badge)
                portalIconHint.text = "🏪 Restaurant Owner"
                portalWhoDesc.text = getString(R.string.portal_owner_who)

                portalBadge.backgroundTintList = android.content.res.ColorStateList.valueOf(purpleColor)
                binding.loginItem.loginBtn.backgroundTintList = android.content.res.ColorStateList.valueOf(purpleColor)
                binding.loginItem.loginCreateAccTv.setTextColor(purpleColor)
                binding.loginItem.loginTvForgotPassword.setTextColor(purpleColor)
                binding.loginItem.loginPhoneLayout.boxStrokeColor = purpleColor
                binding.loginItem.loginPasswordLayout.boxStrokeColor = purpleColor
                val accentTint = android.content.res.ColorStateList.valueOf(purpleColor)
                binding.loginItem.loginPasswordLayout.setEndIconTintList(accentTint)
            }
        }
    }

    private fun clickListeners() {
        binding.loginItem.loginPhoneEt.doOnTextChanged { _, _, _, _ ->
            clearLoginError()
        }

        binding.loginItem.loginPasswordEt.doOnTextChanged { _, _, _, _ ->
            clearLoginError()
        }

        binding.loginItem.loginCreateAccTv.setOnClickListener {
            val selectedPortal = sessionManager.getSelectedPortal()
            Log.d(TAG, "Navigating to SignUpActivity. Current portal in session: $selectedPortal")
            val intent = Intent(this, SignUpActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(intent)
            finish()
        }

        binding.loginItem.loginBtn.setOnClickListener {
            clearLoginError()

            if (!NetworkUtils.isNetworkAvailable(this)) {
                showLoginError(
                    title = "No internet connection",
                    message = "Please check your network and try again.",
                    highlightFields = false
                )
                return@setOnClickListener
            }

            val phone = binding.loginItem.loginPhoneEt.text.toString().trim()
            val password = binding.loginItem.loginPasswordEt.text.toString().trim()

            viewModel.loginUser(phone, password)
        }

        binding.loginItem.loginTvForgotPassword.setOnClickListener {
            if (!NetworkUtils.isNetworkAvailable(this)) {
                showLoginError(
                    title = "No internet connection",
                    message = "Please check your network and try again.",
                    highlightFields = false
                )
                return@setOnClickListener
            }
            val typedPhone = binding.loginItem.loginPhoneEt.text.toString().trim()
            showForgotPasswordDialog(prefilledPhone = typedPhone)
        }
    }

    private fun observeState() {

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.loginState.collect { state ->
                    Log.d(TAG, "Observed state: ${state::class.simpleName}")

                    when(state) {


                        is LoginUiState.Idle -> {
                            loadingDialog.dismiss()
                            setInputsEnabled(true)
                        }

                        is LoginUiState.Loading -> {
                            setInputsEnabled(false)
                            binding.loginItem.loginBtn.text = "Logging in... "
                            loadingDialog.show("Logging into your restaurant portal...")
                        }

                        is LoginUiState.Success -> {
                            loadingDialog.dismiss()
                            Log.i(TAG, "Login Successful: ${state.message}")

                            setInputsEnabled(true)
                            binding.loginItem.loginBtn.text = "Login"

                            val selectedPortal =
                                sessionManager.getSelectedPortal()

                            // Validate Portal Access
                            val isValidPortal =
                                validatePortalAccess(
                                    selectedPortal = selectedPortal,
                                    role = state.role
                                )

                            if (!isValidPortal) {
                                showLoginError(
                                    title = "Portal access denied",
                                    message = "This account is not allowed to access the selected portal.",
                                    highlightFields = true
                                )
                                return@collect
                            }

                            // Save Session
                            val phone =
                                binding.loginItem.loginPhoneEt.text.toString().trim()

                            sessionManager.setLogin(
                                uid = state.uid,
                                role = state.role,
                                mobile = phone,
                                name = state.fullName
                            )
                            
                            // NEW: Save setup status and ID from Firestore into local session
                            Log.i(TAG, "Setup Status Received: ${state.isRestaurantSetup}, ID: ${state.restaurantId}")
                            sessionManager.setRestaurantSetup(state.isRestaurantSetup)
                            if (state.restaurantId.isNotEmpty()) {
                                sessionManager.saveRestaurantId(state.restaurantId)
                            } else if (AppRoleConstants.isManagerRole(state.role)) {
                                sessionManager.saveRestaurantId(state.uid)
                            } else {
                                sessionManager.saveRestaurantId("")
                            }

                            // NEW: Save FCM token to Firestore on login
                            saveFcmToken(state.uid)

                            Toast.makeText(
                                this@LoginActivity,
                                state.message,
                                Toast.LENGTH_SHORT
                            ).show()

                            // Open Dashboard Based On Role
                            navigateToDashboard(state.role, state.isRestaurantSetup)
                        }

                        is LoginUiState.ResetRequested -> {
                            loadingDialog.dismiss()
                            setInputsEnabled(true)
                            binding.loginItem.loginBtn.text = "Login"

                            viewModel.reset()

                            openResetPasswordFragment(phone = state.phone)
                        }

                        is LoginUiState.Error -> {
                            loadingDialog.dismiss()
                            Log.e(TAG, "Login Error: ${state.message}")

                            setInputsEnabled(true)
                            binding.loginItem.loginBtn.text = "Login"
                            clearFieldErrors()

                            when (state.field) {
                                "BOTH" -> {
                                    binding.loginItem.loginPhoneLayout.error = "Enter your mobile number"
                                    binding.loginItem.loginPasswordLayout.error = "Enter your password"
                                    showLoginError(
                                        title = "Missing information",
                                        message = "Enter both mobile number and password.",
                                        highlightFields = true
                                    )
                                }
                                "PHONE", "PASSWORD" -> {
                                    val credentialFailure = state.message.contains("invalid", ignoreCase = true) ||
                                        state.message.contains("incorrect", ignoreCase = true) ||
                                        state.message.contains("not found", ignoreCase = true) ||
                                        state.message.contains("mobile", ignoreCase = true) ||
                                        state.message.contains("password", ignoreCase = true)

                                    if (credentialFailure) {
                                        showLoginError(
                                            title = "Login unsuccessful",
                                            message = "Invalid mobile number or password. Please try again.",
                                            highlightFields = true
                                        )
                                    } else {
                                        showLoginError(
                                            title = "Unable to login",
                                            message = state.message,
                                            highlightFields = state.field == "PASSWORD"
                                        )
                                    }
                                }
                                else -> {
                                    showLoginError(
                                        title = "Unable to login",
                                        message = state.message,
                                        highlightFields = false
                                    )
                                }
                            }
                        }
                    }
                }

            }
        }
    }

    private fun showForgotPasswordDialog(prefilledPhone: String = "") {
        val dialogBinding = DialogForgotPasswordCustomBinding.inflate(layoutInflater)

        if (prefilledPhone.isNotEmpty()) {
            val cleanDigits = prefilledPhone.replace("[^0-9]".toRegex(), "")
            val tenDigits = if (cleanDigits.length > 10) cleanDigits.takeLast(10) else cleanDigits
            dialogBinding.dialogPhoneEt.setText(tenDigits)
        }

        val dialog = AlertDialog.Builder(this)
            .setView(dialogBinding.root)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        dialogBinding.dialogBtnCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialogBinding.dialogBtnVerify.setOnClickListener {
            val rawInput = dialogBinding.dialogPhoneEt.text?.toString()?.trim().orEmpty()
            val cleanDigits = rawInput.replace("[^0-9]".toRegex(), "")

            if (cleanDigits.length != 10) {
                dialogBinding.dialogPhoneTil.error = "Please enter a valid 10-digit mobile number"
                return@setOnClickListener
            }

            dialogBinding.dialogPhoneTil.error = null
            dialog.dismiss()

            Log.i(TAG, "Checking if phone is registered for reset: $cleanDigits")
            viewModel.findUserByPhoneForReset(cleanDigits)
        }

        dialog.show()
    }

    private fun openResetPasswordFragment(phone: String) {
        val fragment = ChangePasswordFragment.newInstance(
            phone = phone,
            ownerUid = "",
            staffDocId = "",
            role = "",
            isForgotPassword = true
        )

        supportFragmentManager.beginTransaction()
            .replace(android.R.id.content, fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun validatePortalAccess(
        selectedPortal: String,
        role: String
    ) : Boolean{

        return when(selectedPortal) {

            AppRoleConstants.PORTAL_ADMIN_PANEL, AppRoleConstants.PORTAL_MULTI_RESTAURANT -> {
                AppRoleConstants.isSuperAdminRole(role)
            }
            AppRoleConstants.PORTAL_RESTAURANT -> {
                AppRoleConstants.isManagerRole(role)
            }
            AppRoleConstants.PORTAL_STAFF -> {
                false
            }
            else -> false
        }
    }
    private fun navigateToDashboard(role: String, isSetup: Boolean) {
        val selectedPortal = sessionManager.getSelectedPortal()

        val intent = when {
            selectedPortal == AppRoleConstants.PORTAL_ADMIN_PANEL || AppRoleConstants.isSuperAdminRole(role) -> {
                Intent(this, AdminPanelHomeActivity::class.java)
            }

            role == AppRoleConstants.ROLE_OWNER_SINGLE || role == AppRoleConstants.ROLE_OWNER_MULTI -> {
                if (isSetup) {
                    Intent(this, ManagerHomeActivity::class.java)
                } else {
                    Intent(this, SingleResOwnerHomeActivity::class.java)
                }
            }

            else -> {
                Toast.makeText(this, "Only Restaurant Owners can log in via this portal. Staff & Managers must use Staff Login.", Toast.LENGTH_LONG).show()
                null
            }
        }

        intent?.let {
            it.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(it)
            finish()
        }
    }

    private fun setInputsEnabled(enabled: Boolean) {
        binding.loginItem.loginBtn.isEnabled = enabled
        binding.loginItem.loginPhoneEt.isEnabled = enabled
        binding.loginItem.loginPasswordEt.isEnabled = enabled
        binding.loginItem.loginTvForgotPassword.isEnabled = enabled
        binding.loginItem.loginCreateAccTv.isEnabled = enabled
    }

    private fun saveFcmToken(uid: String) {
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    Log.w(TAG, "Fetching FCM registration token failed", task.exception)
                    return@addOnCompleteListener
                }

                val token = task.result ?: return@addOnCompleteListener
                Log.d(TAG, "FCM Token: $token")

                // Update token in Firestore
                val db = FirebaseFirestore.getInstance()
                db.collection(AppConstants.COLLECTION_USERS).document(uid)
                    .update(AppConstants.FIELD_FCM_TOKEN, token)
                    .addOnSuccessListener {
                        Log.d(TAG, "FCM token saved successfully for user: $uid")
                    }
                    .addOnFailureListener { e ->
                        Log.e(TAG, "Error saving FCM token", e)
                    }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Safe FCM token handling encountered exception", e)
        }
    }

    private fun showLoginError(title: String, message: String, highlightFields: Boolean) {
        binding.loginItem.loginErrorTitle.text = title
        binding.loginItem.loginErrorMessage.text = message
        binding.loginItem.loginErrorCard.visibility = View.VISIBLE

        val red = androidx.core.content.ContextCompat.getColor(this, R.color.error_dark_red)
        if (highlightFields) {
            binding.loginItem.loginPhoneLayout.boxStrokeColor = red
            binding.loginItem.loginPasswordLayout.boxStrokeColor = red
        } else {
            clearFieldHighlights()
        }

        binding.loginItem.loginErrorCard.requestFocus()
    }

    private fun clearLoginError() {
        binding.loginItem.loginErrorCard.visibility = View.GONE
        clearFieldErrors()
    }

    private fun clearFieldErrors() {
        binding.loginItem.loginPhoneLayout.error = null
        binding.loginItem.loginPasswordLayout.error = null
        clearFieldHighlights()
    }

    private fun clearFieldHighlights() {
        if (portalAccentColor != 0) {
            binding.loginItem.loginPhoneLayout.boxStrokeColor = portalAccentColor
            binding.loginItem.loginPasswordLayout.boxStrokeColor = portalAccentColor
        }
    }

}
