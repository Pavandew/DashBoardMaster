package com.multirestro.app.admin_panel.settings

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.multirestro.app.R
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.databinding.FragmentAdminSettingsBinding
import com.multirestro.app.utils.LogoutManager
import com.multirestro.app.utils.SessionManager

class AdminSettingsFragment : Fragment() {

    private var _binding: FragmentAdminSettingsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i("AdminSettingsFragment", "Navigation: AdminSettingsFragment Opened")

        setupToolbar()
        bindAdminInfo()
        setupClickListeners()
    }

    private fun setupToolbar() {
        binding.settingsToolbar.toolbarTvTitle.text = getString(R.string.settings)
        binding.settingsToolbar.toolbarImgMenu.setOnClickListener {
            (activity as? AdminPanelHomeActivity)?.openDrawer()
        }
    }

    private fun bindAdminInfo() {
        val sessionManager = SessionManager(requireContext())
        val name = sessionManager.getUserName()?.ifEmpty { "Super Admin Owner" } ?: "Super Admin Owner"
        val mobile = sessionManager.getPhone()?.ifEmpty { "9999999999" } ?: "9999999999"

        binding.tvAdminName.text = name
        binding.tvAdminMobile.text = "+91 $mobile • Platform Super Admin"
    }

    private fun setupClickListeners() {
        binding.btnAdminLogout.setOnClickListener {
            LogoutManager(requireActivity()).showLogoutConfirmation()
        }

        binding.btnAdminChangePassword.setOnClickListener {
            (activity as? AdminPanelHomeActivity)?.openChangePassword()
        }

        binding.btnAdminAuditLogs.setOnClickListener {
            (activity as? AdminPanelHomeActivity)?.openLogs()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
