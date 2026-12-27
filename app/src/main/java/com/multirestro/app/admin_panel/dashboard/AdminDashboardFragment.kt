package com.multirestro.app.admin_panel.dashboard

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.admin_panel.dashboard.utils.DashboardUiData
import com.multirestro.app.admin_panel.dashboard.viewmodel.DashboardViewModel
import com.multirestro.app.admin_panel.logs.adapter.AdminAuditLogAdapter
import com.multirestro.app.admin_panel.logs.models.AdminAuditLogModel
import com.multirestro.app.databinding.FragmentAdminDashboardBinding

class AdminDashboardFragment : Fragment() {

    private var _binding: FragmentAdminDashboardBinding? = null
    private val binding get() = _binding!!
    private val TAG = "AdminDashboardFragment"

    private val viewModel: DashboardViewModel by viewModels()
    private lateinit var adapter: AdminAuditLogAdapter
    private val logsList = ArrayList<AdminAuditLogModel>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        Log.i(TAG, "Navigation: AdminDashboardFragment Opened")
        _binding = FragmentAdminDashboardBinding.inflate(inflater, container, false)

        setupToolbar()
        setupDashboardCards()
        setupQuickActions()
        setupRecycler()
        setupClicks()
        observeData()

        viewModel.loadData()
        return binding.root
    }

    private fun setupToolbar() {
        binding.dashboardToolbar.toolbarTvTitle.text = "Super Admin Panel"
        binding.dashboardToolbar.toolbarImgMenu.setOnClickListener {
            (activity as? AdminPanelHomeActivity)?.openDrawer()
        }
    }

    private fun setupDashboardCards() {
        val cards = DashboardUiData.statsCards
        if (cards.size >= 4) {
            binding.dashCardTotalRes.tvStatTitle.text = cards[0].title
            binding.dashCardTotalRes.tvStatCount.text = cards[0].count
            binding.dashCardTotalRes.ivStatIcon.setImageResource(cards[0].iconResId)

            binding.dashCardActiveRes.tvStatTitle.text = cards[1].title
            binding.dashCardActiveRes.tvStatCount.text = cards[1].count
            binding.dashCardActiveRes.ivStatIcon.setImageResource(cards[1].iconResId)

            binding.dashCardDisableRes.tvStatTitle.text = cards[2].title
            binding.dashCardDisableRes.tvStatCount.text = cards[2].count
            binding.dashCardDisableRes.ivStatIcon.setImageResource(cards[2].iconResId)

            binding.dashCardTotalAdmin.tvStatTitle.text = cards[3].title
            binding.dashCardTotalAdmin.tvStatCount.text = cards[3].count
            binding.dashCardTotalAdmin.ivStatIcon.setImageResource(cards[3].iconResId)
        }
    }

    private fun setupQuickActions() {
        val actions = DashboardUiData.quickActions
        if (actions.size >= 4) {
            binding.dashQuickCardCreteRes.quickActionTitle.text = actions[0].title
            binding.dashQuickCardCreteRes.quickActionIcon.setImageResource(actions[0].iconResId)
            binding.dashQuickCardCreteRes.cardQuickAction.setOnClickListener {
                (activity as? AdminPanelHomeActivity)?.openCreateRestaurant()
            }

            binding.dashQuickCardAllRes.quickActionTitle.text = actions[1].title
            binding.dashQuickCardAllRes.quickActionIcon.setImageResource(actions[1].iconResId)
            binding.dashQuickCardAllRes.cardQuickAction.setOnClickListener {
                (activity as? AdminPanelHomeActivity)?.openRestaurantList()
            }

            binding.dashQuickCardLogs.quickActionTitle.text = actions[2].title
            binding.dashQuickCardLogs.quickActionIcon.setImageResource(actions[2].iconResId)
            binding.dashQuickCardLogs.cardQuickAction.setOnClickListener {
                (activity as? AdminPanelHomeActivity)?.openLogs()
            }

            binding.dashQuickCardSettings.quickActionTitle.text = actions[3].title
            binding.dashQuickCardSettings.quickActionIcon.setImageResource(actions[3].iconResId)
            binding.dashQuickCardSettings.cardQuickAction.setOnClickListener {
                (activity as? AdminPanelHomeActivity)?.openProfile()
            }
        }
    }

    private fun setupRecycler() {
        adapter = AdminAuditLogAdapter(logsList) { item ->
            (activity as? AdminPanelHomeActivity)?.openLogs()
        }
        binding.recyclerRecentActivity.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerRecentActivity.adapter = adapter
    }

    private fun setupClicks() {
        binding.dashTvViewAll.setOnClickListener {
            (activity as? AdminPanelHomeActivity)?.openLogs()
        }
    }

    private fun observeData() {
        viewModel.recentActivities.observe(viewLifecycleOwner) { list ->
            adapter.updateList(list)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
