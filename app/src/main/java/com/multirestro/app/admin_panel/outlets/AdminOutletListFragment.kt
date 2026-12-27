package com.multirestro.app.admin_panel.outlets

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.R
import com.multirestro.app.admin_panel.AdminPanelHomeActivity
import com.multirestro.app.admin_panel.outlets.adapter.AdminOutletAdapter
import com.multirestro.app.admin_panel.outlets.models.AdminOutletModel
import com.multirestro.app.admin_panel.outlets.models.RestaurantData
import com.multirestro.app.databinding.FragmentAdminOutletListBinding
import com.multirestro.app.utils.SearchQueryManager

class AdminOutletListFragment : Fragment() {

    private var _binding: FragmentAdminOutletListBinding? = null
    private val binding get() = _binding!!

    private lateinit var outletAdapter: AdminOutletAdapter
    private val outletList = arrayListOf<AdminOutletModel>()
    private var searchManager: SearchQueryManager<AdminOutletModel>? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentAdminOutletListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i("AdminOutletListFragment", "Navigation: AdminOutletListFragment Opened")

        setupToolbar()
        setupCardItems()
        setupRecyclerView()
        loadData()
        setupClickListeners()
        setupSearchBar()
    }

    private fun setupToolbar() {
        binding.resListToolbar.toolbarTvTitle.text = getString(R.string.restaurant_list)
        binding.resListToolbar.toolbarImgMenu.setOnClickListener {
            (activity as? AdminPanelHomeActivity)?.openDashboard()
        }
    }

    private fun setupCardItems() {
        binding.resListCard1.tvStatTitle.text = "Total Outlets"
        binding.resListCard2.tvStatTitle.text = "Active Pro"
        binding.resListCard3.tvStatTitle.text = "Suspended"
    }

    private fun setupRecyclerView() {
        outletAdapter = AdminOutletAdapter(outletList) { item ->
            val legacyData = RestaurantData(item.id, item.name, item.ownerName, item.status, item.tableCountText, item.city, item.logoUrl)
            val fragment = AdminEditOutletFragment.newInstance(legacyData)
            parentFragmentManager.beginTransaction()
                .replace(R.id.home_fragment_container, fragment)
                .addToBackStack(null)
                .commit()
        }

        binding.rvRestaurants.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = outletAdapter
        }
    }

    private fun loadData() {
        outletList.clear()
        outletList.addAll(
            listOf(
                AdminOutletModel("1", "Burger Hub - MG Road", "Pavan De", "+91 8888888888", "Bengaluru", "active", "12 Active Tables", "", 30),
                AdminOutletModel("2", "Pizza Palace - Indiranagar", "Rahul Sharma", "+91 9876543210", "Bengaluru", "active", "24 Active Tables", "", 18),
                AdminOutletModel("3", "Cafe Restro - Koramangala", "Amit Kumar", "+91 9123456789", "Bengaluru", "suspended", "08 Active Tables", "", 0)
            )
        )
        outletAdapter.updateList(outletList)
        binding.resListCard1.tvStatCount.text = outletList.size.toString()
        binding.resListCard2.tvStatCount.text = outletList.count { it.status == "active" }.toString()
        binding.resListCard3.tvStatCount.text = outletList.count { it.status == "suspended" }.toString()
    }

    private fun setupClickListeners() {
        binding.createNewBtn.setOnClickListener {
            (activity as? AdminPanelHomeActivity)?.openCreateRestaurant()
        }
    }

    private fun setupSearchBar() {
        searchManager = SearchQueryManager(
            binding.resListSearchbar.etSearch,
            outletList,
            onResultFiltered = { filtered ->
                outletAdapter.updateList(filtered)
            },
            filterRule = { item, query ->
                item.name.contains(query, ignoreCase = true) || item.city.contains(query, ignoreCase = true) || item.ownerName.contains(query, ignoreCase = true)
            }
        )
    }

    override fun onDestroyView() {
        searchManager?.removeListener()
        _binding = null
        super.onDestroyView()
    }
}
