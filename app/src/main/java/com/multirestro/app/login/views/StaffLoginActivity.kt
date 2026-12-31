package com.multirestro.app.login.views

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.multirestro.app.databinding.ActivityStaffLoginBinding
import com.multirestro.app.databinding.DialogForgotPasswordCustomBinding
import com.multirestro.app.login.uistate.StaffLoginUiState
import com.multirestro.app.login.viewmodel.StaffLoginViewModel
import com.multirestro.app.staff_dash.billing_screens.CashierHomeActivity
import com.multirestro.app.staff_dash.kitchen_screens.KitchenHomeActivity
import com.multirestro.app.staff_dash.waiter_screens.WaiterHomeActivity
import com.multirestro.app.utils.SessionManager
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.messaging.FirebaseMessaging
import com.multirestro.app.manager_single_res_dash.ManagerHomeActivity
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.NetworkUtils
import com.multirestro.app.popup_manager.MultiRestroLoadingDialog
import kotlinx.coroutines.launch

class StaffLoginActivity : AppCompatActivity() {
    companion object{
        private const val TAG = "StaffLoginActivity"
    }

    private lateinit var binding: ActivityStaffLoginBinding
    private val viewModel: StaffLoginViewModel by viewModels()
    private val sessionManager by lazy { SessionManager(this) }
    private val loadingDialog by lazy { MultiRestroLoadingDialog(this) }
    private var isForgotFlow = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.d(TAG, "onCreate: Staff Login Activity Initialized")

        enableEdgeToEdge()

        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        binding = ActivityStaffLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.root.setPadding(0, 0, 0, 0)
            binding.staffContentContainer.setPadding(
                binding.staffContentContainer.paddingLeft,
                systemBars.top + 12,
                binding.staffContentContainer.paddingRight,
                systemBars.bottom + 28
            )
            insets
        }

        setupClickListeners()
        observeLoginUiPipeline()
    }

    private fun setupClickListeners() {
        binding.staffLoginBtn.setOnClickListener {
            if (!NetworkUtils.isNetworkAvailable(this)) {
                Toast.makeText(this, "No internet connection. Please check your network and try again.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val enteredId = binding.staffEtInput.text.toString().trim()
            val enteredPass = binding.staffPasswordEt.text.toString().trim()

            binding.textInputLayout.error = null
            binding.textInputLayout2.error = null

            isForgotFlow = false
            viewModel.processStaffLogin(enteredId, enteredPass)
        }

        binding.staffForgotPass.setOnClickListener {
            if (!NetworkUtils.isNetworkAvailable(this)) {
                Toast.makeText(this, "No internet connection. Please check your network and try again.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val typedInput = binding.staffEtInput.text.toString().trim()
            showForgotPasswordDialog(prefilledPhone = typedInput)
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

            isForgotFlow = true
            viewModel.findStaffByPhoneForReset(cleanDigits)
        }

        dialog.show()
    }

    private fun observeLoginUiPipeline() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.loginState.collect { state ->

                    when(state) {
                        is StaffLoginUiState.Idle -> {
                            loadingDialog.dismiss()
                            setInputsEnabled(true)
                            binding.staffLoginBtn.text = "Login"
                        }

                        is StaffLoginUiState.Loading -> {
                            setInputsEnabled(false)
                            binding.staffLoginBtn.text = "Verifying..."
                            loadingDialog.show("Verifying staff credentials...")
                        }

                        is StaffLoginUiState.ValidationError -> {
                            loadingDialog.dismiss()
                            setInputsEnabled(true)
                            binding.staffLoginBtn.text = "Login"

                            if (state.message.contains("ID")) {
                                binding.textInputLayout.error = state.message
                            } else {
                                binding.textInputLayout2.error = state.message
                            }
                        }

                        is StaffLoginUiState.AuthError -> {
                            loadingDialog.dismiss()
                            setInputsEnabled(true)
                            binding.staffLoginBtn.text = "Login"

                            if (state.message.contains("Password")) {
                                binding.textInputLayout2.error = state.message
                            } else {
                                Toast.makeText(this@StaffLoginActivity, state.message, Toast.LENGTH_LONG).show()
                            }
                        }

                        is StaffLoginUiState.Success -> {
                            loadingDialog.dismiss()
                            if (isForgotFlow) {
                                isForgotFlow = false
                                openResetPasswordFragment(state)
                                return@collect
                            }
                            
                            Log.i(TAG, "Navigation Verified: Appending sub-collection parameters to local Session Cache.")

                            val authenticatedRole = state.role
                            sessionManager.setLogin(
                                uid = state.restaurantId,
                                role = authenticatedRole,
                                mobile = state.mobile,
                                name = state.staffName,
                                staffId = state.staffId,
                                staffDocId = state.staffDocId
                            )
                            sessionManager.saveRestaurantId(state.restaurantId)

                            sessionManager.savePermissions(state.permissions)

                            saveFcmToken(state.staffDocId)

                            Toast.makeText(this@StaffLoginActivity, "Welcome, ${state.staffName}!", Toast.LENGTH_SHORT).show()

                            val targetActivityClass = when {
                                AppRoleConstants.isManagerRole(authenticatedRole) -> ManagerHomeActivity::class.java
                                AppRoleConstants.isKitchenRole(authenticatedRole) -> KitchenHomeActivity::class.java
                                AppRoleConstants.isCashierRole(authenticatedRole) -> CashierHomeActivity::class.java
                                else -> WaiterHomeActivity::class.java
                            }

                            val intent = Intent(this@StaffLoginActivity, targetActivityClass).apply {
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            }
                            startActivity(intent)
                            finish()
                        }
                    }
                }
            }
        }
    }

    private fun openResetPasswordFragment(state: StaffLoginUiState.Success) {
        val fragment = ChangePasswordFragment.newInstance(
            phone = state.mobile,
            ownerUid = state.restaurantOwnerUid,
            staffDocId = state.staffDocId,
            role = state.role,
            isForgotPassword = true
        )
        
        supportFragmentManager.beginTransaction()
            .replace(android.R.id.content, fragment)
            .addToBackStack(null)
            .commit()
    }

    private fun setInputsEnabled(enabled: Boolean) {
        binding.staffLoginBtn.isEnabled = enabled
        binding.staffEtInput.isEnabled = enabled
        binding.staffPasswordEt.isEnabled = enabled
        binding.staffForgotPass.isEnabled = enabled
    }

    private fun saveFcmToken(staffDocId: String) {
        try {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (!task.isSuccessful) return@addOnCompleteListener

                val token = task.result ?: return@addOnCompleteListener
                FirebaseFunctions.getInstance()
                    .getHttpsCallable("updateStaffFcmToken")
                    .call(mapOf("fcmToken" to token))
                    .addOnFailureListener { error ->
                        Log.e(TAG, "Unable to update staff FCM token for $staffDocId", error)
                    }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Safe staff FCM token handling exception", e)
        }
    }
}
