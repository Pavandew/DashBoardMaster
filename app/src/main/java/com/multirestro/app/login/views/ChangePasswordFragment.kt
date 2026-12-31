package com.multirestro.app.login.views

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentChangePasswordBinding
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.google.firebase.auth.FirebaseAuth
import com.multirestro.app.login.repo.ChangePasswordRepository
import com.multirestro.app.login.viewmodel.ChangePasswordState
import com.multirestro.app.login.viewmodel.ChangePasswordViewModel
import com.multirestro.app.login.viewmodel.ChangePasswordViewModelFactory
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ChangePasswordFragment : Fragment() {
    private var _binding: FragmentChangePasswordBinding? = null
    private val binding get() = _binding!!
    private val TAG = "ChangePasswordFrag"

    private val viewModel: ChangePasswordViewModel by viewModels {
        ChangePasswordViewModelFactory(ChangePasswordRepository())
    }
    private val sessionManager by lazy { SessionManager(requireContext()) }

    companion object {
        /**
         * Use this factory method to create a new instance of this fragment
         * for Forgot Password flow or explicit user arguments.
         */
        fun newInstance(
            phone: String,
            ownerUid: String,
            staffDocId: String,
            role: String,
            isForgotPassword: Boolean = false
        ): ChangePasswordFragment {
            val fragment = ChangePasswordFragment()
            val args = Bundle()
            args.putString(AppConstants.KEY_MOBILE, phone)
            args.putString(AppConstants.FIELD_UID, ownerUid)
            args.putString(AppConstants.KEY_STAFF_DOC_ID, staffDocId)
            args.putString(AppConstants.FIELD_ROLE, role)
            args.putBoolean("is_forgot_password", isForgotPassword)
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChangePasswordBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "onViewCreated: Fragment launched. Initializing setup.")

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()
        setupClickListeners()
        observeViewModel()

        val isForgotPassword = arguments?.getBoolean("is_forgot_password", false) == true
        val argPhone = arguments?.getString(AppConstants.KEY_MOBILE)
        val phone = argPhone ?: sessionManager.getPhone() ?: ""

        if (isForgotPassword) {
            binding.settingsToolbar.toolbarTvTitle.text = "Reset Password"
            binding.sectionCurrentPassword.visibility = View.GONE
            binding.sectionOtp.visibility = View.VISIBLE
            binding.btnUseCurrentPassword.visibility = View.GONE

            // Auto-send OTP for forgot password flow if valid phone is provided
            if (!phone.isNullOrEmpty()) {
                Log.i(TAG, "Auto-triggering sendOtp for phone: $phone")
                viewModel.sendOtp(phone, requireActivity())
            }
        }

        if (phone.isNotEmpty()) {
            val maskedPhone = if (phone.length > 5) {
                "${phone.substring(0, 3)}XXXXXX${phone.substring(phone.length - 2)}"
            } else phone
            Log.d(TAG, "onViewCreated: Masked phone for UI: $maskedPhone")
            binding.tvOtpMessage.text = "Sending OTP to $maskedPhone"
        } else {
            Log.w(TAG, "onViewCreated: Phone number missing")
        }
    }

    private fun setupToolbar() {
        binding.settingsToolbar.toolbarTvTitle.text = getString(R.string.change_password)
        binding.settingsToolbar.toolbarImgMenu.setImageResource(R.drawable.ic_arrow_back_24dp)
        binding.settingsToolbar.toolbarImgMenu.visibility = View.VISIBLE
        binding.settingsToolbar.toolbarImgProfile.visibility = View.GONE

        binding.settingsToolbar.toolbarImgMenu.setOnClickListener {
            Log.d(TAG, "Toolbar: Back/Menu icon clicked")
            when (val act = activity) {
                is AdminPanelHomeActivity -> act.openDrawer()
                else -> act?.onBackPressedDispatcher?.onBackPressed()
            }
        }
    }

    private fun setupClickListeners() {
        // Option 1: Current Password Verification
        binding.btnVerifyCurrentPassword.setOnClickListener {
            val currentPass = binding.etCurrentPassword.text.toString().trim()
            binding.layoutCurrentPassword.error = null

            if (currentPass.isEmpty()) {
                binding.layoutCurrentPassword.error = "Enter current password"
                return@setOnClickListener
            }

            val uid = arguments?.getString(AppConstants.FIELD_UID) ?: sessionManager.getUid()
            val staffDocId = arguments?.getString(AppConstants.KEY_STAFF_DOC_ID) ?: sessionManager.getStaffDocId()
            val role = arguments?.getString(AppConstants.FIELD_ROLE) ?: sessionManager.getRole()

            viewModel.verifyCurrentPassword(
                currentPassword = currentPass,
                role = role,
                uid = uid,
                staffDocId = staffDocId
            )
        }

        // Toggle to Option 2: Mobile OTP
        binding.btnForgotCurrentPassword.setOnClickListener {
            Log.i(TAG, "btnForgotCurrentPassword clicked. Switching to Mobile OTP section.")
            binding.sectionCurrentPassword.visibility = View.GONE
            binding.sectionOtp.visibility = View.VISIBLE
        }

        // Toggle back to Option 1: Current Password
        binding.btnUseCurrentPassword.setOnClickListener {
            Log.i(TAG, "btnUseCurrentPassword clicked. Switching to Current Password section.")
            binding.sectionOtp.visibility = View.GONE
            binding.sectionCurrentPassword.visibility = View.VISIBLE
        }

        // Send Mobile OTP
        binding.btnSendOtp.setOnClickListener {
            val argPhone = arguments?.getString(AppConstants.KEY_MOBILE)
            val phone = argPhone ?: sessionManager.getPhone()

            if (!phone.isNullOrEmpty()) {
                viewModel.sendOtp(phone, requireActivity())
            } else {
                Log.w(TAG, "btnSendOtp: Phone number is null or empty")
                Toast.makeText(requireContext(), "Phone number not found", Toast.LENGTH_SHORT).show()
            }
        }

        // Verify Mobile OTP
        binding.btnVerifyOtp.setOnClickListener {
            val code = binding.etOtp.text.toString().trim()
            Log.i(TAG, "btnVerifyOtp clicked. Entered code: $code")
            if (code.length == 6) {
                viewModel.verifyOtp(code)
            } else {
                Log.w(TAG, "btnVerifyOtp: Invalid code length: ${code.length}")
                Toast.makeText(requireContext(), "Enter valid 6-digit OTP", Toast.LENGTH_SHORT).show()
            }
        }

        // Submit New Password
        binding.btnChangePassword.setOnClickListener {
            val newPass = binding.etNewPassword.text.toString().trim()
            val confirmPass = binding.etConfirmPassword.text.toString().trim()
            Log.i(TAG, "btnChangePassword clicked. Processing input validation.")

            binding.layoutNewPassword.error = null
            binding.layoutConfirmPassword.error = null

            if (newPass.length < 6) {
                Log.w(TAG, "Validation Failed: Password too short")
                binding.layoutNewPassword.error = "Minimum 6 characters"
                return@setOnClickListener
            }
            if (newPass != confirmPass) {
                Log.w(TAG, "Validation Failed: Passwords do not match")
                binding.layoutConfirmPassword.error = "Passwords do not match"
                return@setOnClickListener
            }

            val isForgotPassword = arguments?.getBoolean("is_forgot_password", false) == true
            val uid = if (isForgotPassword) {
                FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
            } else {
                arguments?.getString(AppConstants.FIELD_UID) ?: sessionManager.getUid()
            }
            val staffDocId = arguments?.getString(AppConstants.KEY_STAFF_DOC_ID) ?: sessionManager.getStaffDocId()
            val role = if (isForgotPassword) {
                AppRoleConstants.ROLE_OWNER_SINGLE
            } else {
                arguments?.getString(AppConstants.FIELD_ROLE) ?: sessionManager.getRole()
            }

            if (uid.isBlank()) {
                Toast.makeText(requireContext(), "Verify the phone number before updating the password.", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            Log.d(TAG, "Validation Success: Calling ViewModel updatePassword")
            viewModel.updatePassword(
                newPassword = newPass,
                role = role,
                uid = uid,
                staffDocId = staffDocId,
                isForgotPassword = isForgotPassword
            )
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collectLatest { state ->
                Log.d(TAG, "New ViewModel State: ${state::class.java.simpleName}")
                when (state) {
                    is ChangePasswordState.Idle -> {
                        setInputsEnabled(true)
                    }
                    is ChangePasswordState.Loading -> {
                        Log.d(TAG, "State: Loading...")
                        setInputsEnabled(false)
                    }
                    is ChangePasswordState.CurrentPasswordVerified,
                    is ChangePasswordState.OtpVerified -> {
                        Log.i(TAG, "State: Verified! Showing New Password Section.")
                        setInputsEnabled(true)
                        binding.sectionCurrentPassword.visibility = View.GONE
                        binding.sectionOtp.visibility = View.GONE
                        binding.sectionNewPassword.visibility = View.VISIBLE
                        Toast.makeText(requireContext(), "Identity Verified Successfully", Toast.LENGTH_SHORT).show()
                    }
                    is ChangePasswordState.OtpSent -> {
                        Log.i(TAG, "State: OtpSent. Updating UI to Verification mode.")
                        setInputsEnabled(true)
                        binding.btnSendOtp.visibility = View.GONE
                        binding.layoutOtp.visibility = View.VISIBLE
                        binding.btnVerifyOtp.visibility = View.VISIBLE
                        Toast.makeText(requireContext(), "OTP Sent Successfully", Toast.LENGTH_SHORT).show()
                    }
                    is ChangePasswordState.Success -> {
                        Log.i(TAG, "State: Success! Password updated. Closing fragment.")
                        setInputsEnabled(true)
                        Toast.makeText(requireContext(), "Password Updated Successfully", Toast.LENGTH_LONG).show()
                        parentFragmentManager.popBackStack()
                    }
                    is ChangePasswordState.Error -> {
                        Log.e(TAG, "State: Error -> ${state.message}")
                        setInputsEnabled(true)
                        Toast.makeText(requireContext(), state.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun setInputsEnabled(enabled: Boolean) {
        binding.btnVerifyCurrentPassword.isEnabled = enabled
        binding.btnSendOtp.isEnabled = enabled
        binding.btnVerifyOtp.isEnabled = enabled
        binding.btnChangePassword.isEnabled = enabled
        binding.btnForgotCurrentPassword.isEnabled = enabled
        binding.btnUseCurrentPassword.isEnabled = enabled
        binding.etCurrentPassword.isEnabled = enabled
        binding.etOtp.isEnabled = enabled
        binding.etNewPassword.isEnabled = enabled
        binding.etConfirmPassword.isEnabled = enabled
    }

    override fun onDestroyView() {
        super.onDestroyView()
        Log.d(TAG, "onDestroyView: Cleaning up binding")
        _binding = null
    }
}
