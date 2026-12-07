package com.restroone.app.staff_dash.profile

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.bumptech.glide.Glide
import com.restroone.app.R
import com.restroone.app.databinding.FragmentStaffProfileBinding
import com.restroone.app.login.views.ChangePasswordFragment
import com.restroone.app.manager_single_res_dash.views.MenuManagementFragment
import com.restroone.app.utils.LogoutManager
import com.restroone.app.utils.SessionManager
import kotlinx.coroutines.launch

class StaffProfileFragment : Fragment() {

    companion object {
        private const val TAG = "StaffProfile_Debug"
    }

    private var _binding: FragmentStaffProfileBinding? = null
    private val binding get() = _binding!!

    private val sessionManager by lazy { SessionManager(requireContext()) }
    private val logoutManager by lazy { LogoutManager(requireContext()) }

    private val viewModel: StaffProfileViewModel by viewModels {
        StaffProfileViewModelFactory(StaffProfileRepository(sessionManager = sessionManager))
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStaffProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "📱 [FRAGMENT] onViewCreated: Initializing profile screen.")

        setupToolbar()
        setupListeners()
        observeViewModel()
    }

    private fun setupToolbar() {
        binding.staffProfileToolbar.apply {
            tvToolbarTitle.text = getString(R.string.title_staff_profile)
            toolbarImgMenu.visibility = View.GONE
            toolbarImgNotification.visibility = View.GONE
            tvToolbarEndText.visibility = View.GONE
            llSubtitleContainer.visibility = View.GONE
        }
    }

    private fun setupListeners() {
        binding.waiterLogoutBtn.setOnClickListener {
            logoutManager.showLogoutConfirmation()
        }

        binding.btnForgotPassword.setOnClickListener {
            Log.d(TAG, "📱 [FRAGMENT] Navigating to Change Password.")
            
            val containerId = (view?.parent as? View)?.id ?: return@setOnClickListener
            
            parentFragmentManager.beginTransaction()
                .replace(containerId, ChangePasswordFragment())
                .addToBackStack(null)
                .commit()
        }

        binding.btnStaffLegalDocs.setOnClickListener {
            val options = arrayOf("Terms & Conditions", "Privacy Policy")
            androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle("Legal Documents")
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> com.restroone.app.utils.LegalNavigationUtils.openTermsAndConditions(requireContext())
                        1 -> com.restroone.app.utils.LegalNavigationUtils.openPrivacyPolicy(requireContext())
                    }
                }
                .show()
        }

        binding.btnStaffAccountDeletion.setOnClickListener {
            androidx.appcompat.app.AlertDialog.Builder(requireContext())
                .setTitle("Account Deletion Request")
                .setMessage("As a staff member, requesting account deletion will revoke your staff login credentials and remove your personal profile from Restroone.\n\nYour past completed order history will be retained in anonymized format for auditing.\n\nWould you like to open the official deletion portal?")
                .setPositiveButton("Open Web Portal") { _, _ ->
                    com.restroone.app.utils.LegalNavigationUtils.openAccountDeletion(requireContext())
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    when (state) {
                        is StaffProfileUiState.Loading -> { }
                        is StaffProfileUiState.Success -> {
                            bindProfileData(state.profile)
                        }
                        is StaffProfileUiState.Error -> {
                            Toast.makeText(requireContext(), state.message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }

    private fun bindProfileData(profile: StaffProfileModel) {
        binding.apply {
            tvProfileName.text = profile.staffName.ifEmpty { "N/A" }
            tvRoleBadge.text = profile.role.ifEmpty { "WAITER" }.uppercase()

            // Bind Employee ID row
            rowEmployeeId.iconRow.setImageResource(R.drawable.ic_badge_24dp)
            rowEmployeeId.tvRowTitle.text = "Employee ID"
            rowEmployeeId.tvRowValue.text = profile.staffId.ifEmpty { "N/A" }

            // Bind Shift row
            rowShift.iconRow.setImageResource(R.drawable.ic_nest_clock_24dp)
            rowShift.tvRowTitle.text = "Assigned Shift"
            rowShift.tvRowValue.text = profile.shift.ifEmpty { "Not Assigned" }

            // Bind Phone row
            rowPhone.iconRow.setImageResource(R.drawable.ic_call_24dp)
            rowPhone.tvRowTitle.text = "Phone Number"
            rowPhone.tvRowValue.text = profile.mobile.ifEmpty { "N/A" }

            // Bind Email row
            rowEmail.iconRow.setImageResource(R.drawable.ic_mail_24dp)
            rowEmail.tvRowTitle.text = "Email Address"
            rowEmail.tvRowValue.text = profile.email.ifEmpty { "N/A" }

            // Bind Gender row
            rowGender.iconRow.setImageResource(R.drawable.ic_badge_24dp)
            rowGender.tvRowTitle.text = "Gender"
            rowGender.tvRowValue.text = profile.gender.ifEmpty { "N/A" }

            // Bind Date Joined row
            rowDateJoined.iconRow.setImageResource(R.drawable.ic_calendar_24dp)
            rowDateJoined.tvRowTitle.text = "Date of Joining"
            rowDateJoined.tvRowValue.text = profile.joiningDate.ifEmpty { "N/A" }
            rowDateJoined.rowDivider.visibility = View.GONE

            // Restrict Menu Management in Profile ONLY to Master Chef / Head Chef / Manager
            val cleanRole = profile.role.lowercase().trim()
            val isMasterChefOrManager = cleanRole.contains("head chef") || 
                                        cleanRole.contains("master chef") || 
                                        cleanRole.contains("head staff") || 
                                        cleanRole == "manager" || 
                                        cleanRole == "owner_single"

            val hasMenuAccess = sessionManager.hasPermission("menu_access") && isMasterChefOrManager
            Log.d(TAG, "Permissions check: role='${profile.role}', isMasterChefOrManager=$isMasterChefOrManager, hasMenuAccess=$hasMenuAccess")

            if (hasMenuAccess) {
                cardMenuManagement.visibility = View.VISIBLE
                btnMenuManagement.setOnClickListener {
                    val containerId = (view?.parent as? View)?.id ?: return@setOnClickListener
                    parentFragmentManager.beginTransaction()
                        .replace(containerId, MenuManagementFragment())
                        .addToBackStack(null)
                        .commit()
                }
            } else {
                cardMenuManagement.visibility = View.GONE
            }


            if (profile.profileImageUrl.isNotEmpty()) {
                Glide.with(requireContext())
                    .load(profile.profileImageUrl)
                    .placeholder(R.drawable.person)
                    .error(R.drawable.person)
                    .into(imgAvatar)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
