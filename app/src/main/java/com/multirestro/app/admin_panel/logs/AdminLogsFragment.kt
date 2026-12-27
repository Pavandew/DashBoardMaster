package com.multirestro.app.admin_panel.logs

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.R
import com.multirestro.app.admin_panel.logs.adapter.AdminAuditLogAdapter
import com.multirestro.app.admin_panel.logs.models.AdminAuditLogModel
import com.multirestro.app.databinding.FragmentAdminLogsBinding

class AdminLogsFragment : Fragment() {

    private var _binding: FragmentAdminLogsBinding? = null
    private val binding get() = _binding!!

    private lateinit var auditAdapter: AdminAuditLogAdapter
    private val logsList = ArrayList<AdminAuditLogModel>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        Log.i("AdminLogsFragment", "Navigation: AdminLogsFragment Opened")
        _binding = FragmentAdminLogsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        auditAdapter = AdminAuditLogAdapter(logsList) { log ->
            Log.d("AdminLogsFragment", "Clicked log: ${log.title}")
        }

        binding.rvLogs.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = auditAdapter
        }

        loadLogs()
    }

    private fun loadLogs() {
        logsList.clear()
        logsList.addAll(
            listOf(
                AdminAuditLogModel("1", "Granted +15 Setup Bonus Days", "Admin Pavan granted +15 days extension to outlet BH-104 for menu setup completion.", "SUBSCRIPTION", "27 Dec 2026, 02:40 PM", "Pavan De"),
                AdminAuditLogModel("2", "Outlet Access Suspended", "Admin Pavan suspended outlet POS access for delinquent payment (Outlet: PF-201).", "SECURITY", "27 Dec 2026, 02:15 PM", "Pavan De"),
                AdminAuditLogModel("3", "Onboarded New Client Outlet", "Sales Rep Amit registered new restaurant client 'Cafe Restro - Koramangala'.", "ONBOARDING", "27 Dec 2026, 01:45 PM", "Amit Kumar"),
                AdminAuditLogModel("4", "Global Broadcast Announcement Sent", "System notice 'Scheduled Maintenance tonight 2:00 AM' pushed to 128 manager dashboards.", "SYSTEM", "27 Dec 2026, 12:00 PM", "System")
            )
        )
        auditAdapter.updateList(logsList)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
