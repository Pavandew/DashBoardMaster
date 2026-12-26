package com.multirestro.app.staff_dash.profile

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import coil.load
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentStaffProfileBinding
import com.multirestro.app.login.views.ChangePasswordFragment
import com.multirestro.app.manager_single_res_dash.views.MenuManagementFragment
import com.multirestro.app.utils.LegalNavigationUtils
import com.multirestro.app.utils.LogoutManager
import com.multirestro.app.utils.SessionManager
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
        com.multirestro.app.staff_dash.utils.StaffToolbarHelper.setupStandardStaffToolbar(
            binding.staffProfileToolbar,
            getString(R.string.title_staff_profile)
        )
        binding.staffProfileToolbar.apply {
            toolbarImgMenu.visibility = View.GONE
            toolbarImgNotification.visibility = View.GONE
            tvToolbarEndText.visibility = View.GONE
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
            val options = arrayOf("Terms & Conditions", "Privacy Policy", "Refund & Cancellation Policy")
            AlertDialog.Builder(requireContext())
                .setTitle("Legal Documents")
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> LegalNavigationUtils.openTermsAndConditions(requireContext())
                        1 -> LegalNavigationUtils.openPrivacyPolicy(requireContext())
                        2 -> LegalNavigationUtils.openRefundPolicy(requireContext())
                    }
                }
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

            val statusText = profile.status.ifEmpty { "Active" }
            bgStatusBadge.text = statusText
            val isInactive = statusText.equals("Inactive", ignoreCase = true) ||
                             statusText.equals("Disabled", ignoreCase = true) ||
                             statusText.equals("Off-Duty", ignoreCase = true)

            if (isInactive) {
                bgStatusBadge.setBackgroundResource(R.drawable.bg_status_inactive)
                bgStatusBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.red))
            } else {
                bgStatusBadge.setBackgroundResource(R.drawable.bg_status_active)
                bgStatusBadge.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_free))
            }

            // Bind Assigned Restaurant row
            rowRestaurant.iconRow.setImageResource(R.drawable.ic_restaurant_24dp)
            rowRestaurant.tvRowTitle.text = "Assigned Restaurant"
            val cachedResName = sessionManager.getRestaurantName()
            if (cachedResName.isNotEmpty()) {
                rowRestaurant.tvRowValue.text = cachedResName
            } else {
                rowRestaurant.tvRowValue.text = "MultiRestro Outlet"
                sessionManager.fetchAndCacheRestaurantName { fetched ->
                    if (fetched.isNotEmpty()) {
                        rowRestaurant.tvRowValue.text = fetched
                    }
                }
            }

            // Bind Employee ID row
            rowEmployeeId.iconRow.setImageResource(R.drawable.ic_badge_24dp)
            rowEmployeeId.tvRowTitle.text = "Employee ID"
            rowEmployeeId.tvRowValue.text = profile.staffId.ifEmpty { "N/A" }

            // Bind Department row
            rowDepartment.iconRow.setImageResource(R.drawable.ic_staffs_24dp)
            rowDepartment.tvRowTitle.text = "Department"
            rowDepartment.tvRowValue.text = profile.department.ifEmpty { "General" }

            // Bind Shift row
            rowShift.iconRow.setImageResource(R.drawable.ic_nest_clock_24dp)
            rowShift.tvRowTitle.text = "Assigned Shift"
            rowShift.tvRowValue.text = profile.shift.ifEmpty { "Not Assigned" }

            // Bind Phone row
            val rawPhone = profile.getUnifiedMobile()
            val formattedPhone = formatPhoneNumber(rawPhone)
            rowPhone.iconRow.setImageResource(R.drawable.ic_call_24dp)
            rowPhone.tvRowTitle.text = "Phone Number"
            rowPhone.tvRowValue.text = formattedPhone
            rowPhone.root.setOnClickListener {
                copyToClipboard("Phone Number", formattedPhone)
            }

            // Bind Email row
            rowEmail.iconRow.setImageResource(R.drawable.ic_mail_24dp)
            rowEmail.tvRowTitle.text = "Email Address"
            rowEmail.tvRowValue.text = profile.email.ifEmpty { "N/A" }
            rowEmail.root.setOnClickListener {
                copyToClipboard("Email Address", profile.email)
            }

            // Bind Gender row (using person icon)
            rowGender.iconRow.setImageResource(R.drawable.ic_person_24dp)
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

            val photoUrl = profile.getEffectivePhotoUrl()
            if (photoUrl.isNotEmpty()) {
                imgAvatar.load(photoUrl) {
                    crossfade(true)
                    placeholder(R.drawable.person)
                    error(R.drawable.person)
                }

                avatarBadgeCard.visibility = View.VISIBLE
                val openPreviewListener = View.OnClickListener {
                    showPhotoPreviewDialog(photoUrl, profile.staffName, profile.role)
                }
                avatarContainerCard.setOnClickListener(openPreviewListener)
                avatarBadgeCard.setOnClickListener(openPreviewListener)
            } else {
                imgAvatar.setImageResource(R.drawable.person)
                avatarBadgeCard.visibility = View.GONE
                avatarContainerCard.setOnClickListener(null)
                avatarBadgeCard.setOnClickListener(null)
            }
        }
    }

    private fun formatPhoneNumber(rawPhone: String): String {
        if (rawPhone.isBlank()) return "N/A"
        val trimmed = rawPhone.trim()
        val digitsOnly = trimmed.filter { it.isDigit() }

        return when {
            digitsOnly.length == 10 -> {
                "+91 ${digitsOnly.substring(0, 5)} ${digitsOnly.substring(5)}"
            }
            digitsOnly.length == 12 && digitsOnly.startsWith("91") -> {
                val mobile10 = digitsOnly.substring(2)
                "+91 ${mobile10.substring(0, 5)} ${mobile10.substring(5)}"
            }
            trimmed.startsWith("+91") -> {
                val rest = trimmed.substring(3).trim()
                if (rest.startsWith(" ")) trimmed else "+91 $rest"
            }
            else -> trimmed
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        if (text.isEmpty() || text == "N/A") return
        val context = context ?: return
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText(label, text)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(context, "$label copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun showPhotoPreviewDialog(imageUrl: String, staffName: String, role: String) {
        val context = requireContext()
        val popupBinding = com.multirestro.app.databinding.DialogImagePreviewBinding.inflate(LayoutInflater.from(context))

        popupBinding.tvPopupTitle.text = "Staff Profile Photo"
        popupBinding.tvPopupSubtitle.text = "${staffName.ifEmpty { "Staff Member" }} • ${role.uppercase()}"

        popupBinding.ivPreview.load(imageUrl) {
            crossfade(true)
            placeholder(R.drawable.person)
            error(R.drawable.person)
        }

        val dialog = AlertDialog.Builder(context)
            .setView(popupBinding.root)
            .create()

        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        popupBinding.btnClose.setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
