package com.multirestro.app.staff_dash.kitchen_screens.views

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentKitchenOrderBinding
import com.multirestro.app.utils.NavigationUtils
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.staff_dash.kitchen_screens.adapter.KitchenOrderStreamAdapter
import com.multirestro.app.staff_dash.kitchen_screens.uistate.KitchenOrderUiState
import com.multirestro.app.staff_dash.kitchen_screens.viewModel.KitchenOrderViewModel
import com.multirestro.app.staff_dash.waiter_screens.table.adapter.FloorChipsAdapter
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class KitchenOrderFragment : Fragment(R.layout.fragment_kitchen_order) {

    companion object {
        private const val TAG = "KitchenOrderFragment"
    }

    private var _binding: FragmentKitchenOrderBinding? = null
    private val binding get() = _binding!!

    private val sessionManager by lazy { SessionManager(requireContext()) }
    private val viewModel: KitchenOrderViewModel by viewModels()
    private lateinit var orderAdapter: KitchenOrderStreamAdapter
    private lateinit var filterAdapter: FloorChipsAdapter

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentKitchenOrderBinding.bind(view)

        Log.i(TAG, "onViewCreated: KitchenOrderFragment screen opened.")

        setupToolbar()
        setupChipsRecyclerView()
        setupOrdersRecyclerView()
        setupSearch()
        observeUiState()

        val managerId = sessionManager.getRestaurantId()
        viewModel.startListeningOrders(managerId)
        viewModel.setWorkstationContext(false)
    }

    private fun setupToolbar() {
        val toolbar = binding.kitchenOrderToolbar
        com.multirestro.app.staff_dash.utils.StaffToolbarHelper.setupPrimaryHomeStaffToolbar(
            toolbar,
            sessionManager,
            getString(R.string.title_live_orders)
        )

        if (parentFragmentManager.backStackEntryCount > 0) {
            toolbar.toolbarImgMenu.visibility = View.VISIBLE
            toolbar.toolbarImgMenu.setImageResource(R.drawable.ic_arrow_back_24dp)
            toolbar.toolbarImgMenu.setOnClickListener {
                parentFragmentManager.popBackStack()
            }
        } else {
            toolbar.toolbarImgMenu.visibility = View.GONE
        }
    }

    private fun setupChipsRecyclerView() {
        filterAdapter = FloorChipsAdapter { chip ->
            // Extract the original name from label "Name (Count)"
            val originalName = chip.name.substringBefore(" (").trim()
            Log.d(TAG, "setupChipsRecyclerView: Filter changed to: [$originalName]")
            viewModel.setTypeFilter(originalName)
        }

        binding.rvOrderFilterChips.adapter = filterAdapter
    }

    private fun setupOrdersRecyclerView() {
        orderAdapter = KitchenOrderStreamAdapter { clickedOrderData ->
            val detailFragment = KitchenOrderDetailFragment().apply {
                arguments = Bundle().apply {
                    putSerializable("ORDER_DATA_KEY", clickedOrderData)
                }
            }

            val containerId = NavigationUtils.getHostContainerId(activity)
            if (containerId != 0) {
                parentFragmentManager.beginTransaction()
                    .replace(containerId, detailFragment)
                    .addToBackStack(null)
                    .commit()
            }
        }
        binding.rvKitchenOrdersStream.adapter = orderAdapter
    }

    private fun setupSearch() {
        binding.searchBar.etSearchOrder.addTextChangedListener { text ->
            viewModel.setSearchQuery(text?.toString() ?: "")
        }
    }

    private fun observeUiState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collectLatest { state ->
                    binding.pbKitchenLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE

                    if (state.errorMessage != null) {
                        binding.kitchenOrderToolbar.tvToolbarSubtitle.text = "Error loading orders"
                        Toast.makeText(context, "Error: ${state.errorMessage}", Toast.LENGTH_LONG).show()
                    } else {
                        orderAdapter.submitList(state.orders)
                        filterAdapter.submitList(state.filters)

                        // Show or hide empty state based on list size
                        if (state.orders.isEmpty()) {
                            binding.rvKitchenOrdersStream.visibility = View.GONE
                            binding.layoutEmptyState.visibility = View.VISIBLE
                        } else {
                            binding.rvKitchenOrdersStream.visibility = View.VISIBLE
                            binding.layoutEmptyState.visibility = View.GONE
                        }

                        // Dynamic update of subtitle with live order count
                        val count = state.orders.size
                        val countText = if (count == 0) "No active tickets" else "$count active tickets"
                        binding.kitchenOrderToolbar.tvToolbarSubtitle.text = "${getString(R.string.title_live_orders)} • $countText"
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
