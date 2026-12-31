package com.multirestro.app.login.views

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.widget.doOnTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.multirestro.app.databinding.ActivityOtpverificationBinding
import com.multirestro.app.login.uistate.OtpUiState
import com.multirestro.app.login.viewmodel.OtpViewModel
import com.multirestro.app.manager_single_res_dash.ManagerHomeActivity
import com.multirestro.app.manager_single_res_dash.SingleResOwnerHomeActivity
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.staff_dash.waiter_screens.WaiterHomeActivity
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.popup_manager.MultiRestroLoadingDialog
import kotlinx.coroutines.launch

class OTPVerificationActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "OTPVerificationActivity"
    }

    private lateinit var binding: ActivityOtpverificationBinding

    private val viewModel: OtpViewModel by viewModels()
    private val loadingDialog by lazy { MultiRestroLoadingDialog(this) }

    private lateinit var sessionManager: SessionManager

    private var phone: String = ""
    private var fullName: String = ""
    private var password: String = ""
    private var role: String = ""
    private var portalType: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        Log.d(TAG, "onCreate: OTPVerificationActivity initialized")

        binding =
            ActivityOtpverificationBinding.inflate(layoutInflater)

        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        sessionManager = SessionManager(this)

        // Get Intent Data
        phone =
            intent.getStringExtra(AppConstants.KEY_MOBILE) ?: ""

        fullName =
            intent.getStringExtra("fullName") ?: ""

        password =
            intent.getStringExtra("password") ?: ""

        role =
            intent.getStringExtra("role") ?: ""

        portalType =
            intent.getStringExtra("portalType") ?: ""

        Log.i(TAG, "Received Intent Data: phone=$phone, fullName=$fullName, role=$role, portalType=$portalType")

        binding.tvPhone.text =
            "OTP sent to +91 $phone"

        // Send OTP
        Log.d(TAG, "Initiating viewModel.sendOtp for phone: $phone")
        viewModel.sendOtp(
            phone = phone,
            activity = this,
            fullName = fullName,
            password = password,
            role = role,
            portalType = portalType
        )

        setupBackPress()
        setupClick()
        observeState()
    }

    // Modern Back Press
    private fun setupBackPress() {

        onBackPressedDispatcher.addCallback(this) {
            Log.d(TAG, "Back button pressed. Navigating back to SignUpActivity.")
            val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            if (currentUser != null) {
                currentUser.delete().addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Log.i(TAG, "Unverified temporary Auth user cleaned up on back press")
                    }
                }
            }
            startActivity(
                Intent(
                    this@OTPVerificationActivity,
                    SignUpActivity::class.java
                )
            )

            finish()
        }
    }

    private fun setupClick() {

        binding.etOtp.doOnTextChanged { text, _, _, _ ->
            if (text?.length == 6) {
                val otp = text.toString().trim()
                Log.i(TAG, "Auto-submitting 6-digit OTP code")
                viewModel.verifyOtp(otp)
            }
        }

        binding.btnVerify.setOnClickListener {

            val otp =
                binding.etOtp.text.toString().trim()

            if (otp.length != 6) {
                Log.w(TAG, "Manual verification failed: OTP length is ${otp.length}, expected 6 digits")
                Toast.makeText(
                    this,
                    "Enter valid 6-digit OTP",
                    Toast.LENGTH_SHORT
                ).show()

                return@setOnClickListener
            }

            Log.i(TAG, "Manual OTP verification button clicked")
            viewModel.verifyOtp(otp)
        }

        binding.tvResendOtp.setOnClickListener {
            Log.i(TAG, "Resend OTP clicked")
            viewModel.resendOtp(this)
        }
    }

    private fun observeState() {

        lifecycleScope.launch {

            repeatOnLifecycle(Lifecycle.State.STARTED) {

                viewModel.otpState.collect { state ->
                    Log.d(TAG, "Observed OTP UI State: ${state::class.java.simpleName}")

                    when (state) {

                        is OtpUiState.Idle -> {
                            setInputsEnabled(true)
                            binding.btnVerify.text = "Verify OTP"
                        }

                        is OtpUiState.Sending -> {
                            Log.i(TAG, "State -> Sending OTP to +91 $phone")
                            setInputsEnabled(false)
                            binding.btnVerify.text = "Sending OTP..."
                            loadingDialog.show("Sending OTP code...")
                        }

                        is OtpUiState.Verifying, is OtpUiState.Loading -> {
                            Log.i(TAG, "State -> Verifying OTP code...")
                            setInputsEnabled(false)

                            binding.btnVerify.text =
                                "Verifying..."
                            loadingDialog.show("Verifying OTP code...")
                        }

                        is OtpUiState.CodeSent -> {
                            loadingDialog.dismiss()
                            Log.i(TAG, "State -> OTP Code Sent successfully via SMS")
                            setInputsEnabled(true)

                            binding.btnVerify.text =
                                "Verify OTP"
                        }

                        is OtpUiState.Verified -> {
                            loadingDialog.dismiss()
                            Log.i(TAG, "State -> OTP Verified successfully for UID: ${state.uid}")
                            setInputsEnabled(false)
                            binding.btnVerify.text = "Verified!"

                            Toast.makeText(
                                this@OTPVerificationActivity,
                                "Verified Successfully",
                                Toast.LENGTH_SHORT
                            ).show()

                            // Save Login Session
                            sessionManager.setLogin(
                                uid = state.uid,
                                role = role,
                                mobile = phone,
                                name = fullName
                            )

                            if (AppRoleConstants.isManagerRole(role)) {
                                sessionManager.saveRestaurantId(state.uid)
                            } else {
                                sessionManager.saveRestaurantId("")
                            }

                            // Navigate Dashboard
                            navigateToDashboard(role)
                        }

                        is OtpUiState.Error -> {
                            loadingDialog.dismiss()
                            Log.e(TAG, "State -> OTP Error: ${state.message}")
                            setInputsEnabled(true)

                            binding.btnVerify.text = "Verify OTP"

                            if (state.message.contains("Too many", ignoreCase = true) ||
                                state.message.contains("blocked", ignoreCase = true) ||
                                state.message.contains("rate-limited", ignoreCase = true) ||
                                state.message.contains("unusual activity", ignoreCase = true)) {
                                showRateLimitDialog(state.message)
                            } else {
                                Toast.makeText(
                                    this@OTPVerificationActivity,
                                    state.message,
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                }
            }
        }
    }

    private fun showRateLimitDialog(message: String) {
        AlertDialog.Builder(this)
            .setTitle("SMS Rate Limit Exceeded ⚠️")
            .setMessage("$message\n\n💡 Tip: If you are testing in development, add your phone number as a Test Phone Number in Firebase Auth Console to bypass SMS rate limits.")
            .setPositiveButton("Got It") { dialog, _ -> dialog.dismiss() }
            .setNeutralButton("Resend OTP") { dialog, _ ->
                dialog.dismiss()
                viewModel.resendOtp(this)
            }
            .show()
    }

    private fun navigateToDashboard(role: String) {
        Log.i(TAG, "Navigating to dashboard for role: $role")

        val intent = when {
            role == AppRoleConstants.ROLE_OWNER_MULTI || role == AppRoleConstants.ROLE_SUPER_ADMIN -> {
                Intent(this, AdminPanelHomeActivity::class.java)
            }

            role == AppRoleConstants.ROLE_OWNER_SINGLE -> {
                Intent(this, SingleResOwnerHomeActivity::class.java)
            }

            role == AppRoleConstants.ROLE_MANAGER -> {
                Intent(this, ManagerHomeActivity::class.java)
            }

            AppRoleConstants.isWaiterRole(role) -> {
                Intent(this, WaiterHomeActivity::class.java)
            }

            AppRoleConstants.isKitchenRole(role) -> {
                Intent(this, com.multirestro.app.staff_dash.kitchen_screens.KitchenHomeActivity::class.java)
            }

            AppRoleConstants.isCashierRole(role) -> {
                Intent(this, com.multirestro.app.staff_dash.billing_screens.CashierHomeActivity::class.java)
            }

            else -> {
                Toast.makeText(this, "Invalid role: $role", Toast.LENGTH_SHORT).show()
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
        binding.btnVerify.isEnabled = enabled
        binding.etOtp.isEnabled = enabled
        binding.tvResendOtp.isEnabled = enabled
    }
}
