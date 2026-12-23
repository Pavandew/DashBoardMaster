package com.multirestro.app.staff_dash.waiter_screens.order.views

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentOrderDetailsExpansionBinding
import com.multirestro.app.utils.NavigationUtils
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.staff_dash.waiter_screens.WaiterHomeActivity
import com.multirestro.app.staff_dash.waiter_screens.order.adapter.OrderDetailRowAdapter
import com.multirestro.app.staff_dash.utils.StatusUIUtils
import com.multirestro.app.staff_dash.waiter_screens.order.models.ActiveOrderStatus
import com.multirestro.app.staff_dash.waiter_screens.order.models.OrderDetailExpansionUiState
import com.multirestro.app.staff_dash.waiter_screens.order.repo.OrderDetailRepository
import com.multirestro.app.staff_dash.waiter_screens.order.viewModel.OrderDetailViewModel
import com.multirestro.app.staff_dash.waiter_screens.table.views.WaiterOrderTakingFragment
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.ManagerPinVerificationDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class OrderDetailExpansionFragment : Fragment() {

    companion object {
        private const val TAG = "Order_Detail_Debug"
    }

    private var _binding: FragmentOrderDetailsExpansionBinding? = null
    private val binding get() = _binding!!

    private val sessionManager by lazy { com.multirestro.app.utils.SessionManager(requireContext()) }

    private val viewModel: OrderDetailViewModel by viewModels {
        object : androidx.lifecycle.ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return OrderDetailViewModel(OrderDetailRepository(requireContext())) as T
            }
        }
    }

    private lateinit var rowAdapter: OrderDetailRowAdapter

    private var currentOrderId: String = ""
    private var passedTableName: String = ""
    private var passedStatusStr: String = ""
    private var passedOrderTime: String = ""

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOrderDetailsExpansionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "📱 [FRAGMENT] OrderDetailExpansionFragment Opened")

        // Handle System Navigation Bar Insets so bottom buttons stay safely above system back/home bar
        ViewCompat.setOnApplyWindowInsetsListener(binding.layoutActionButtons) { v, insets ->
            val navInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val basePaddingBottom = (24 * resources.displayMetrics.density).toInt()
            v.updatePadding(bottom = navInsets.bottom + basePaddingBottom)
            insets
        }

        val sessionManager = SessionManager(requireContext())
        val managerId = sessionManager.getRestaurantId()

        // Unpack arguments passed from previous list fragment
        currentOrderId = arguments?.getString("orderId") ?: "N/A"
        val currentDocPath = arguments?.getString("docPath") ?: ""
        passedTableName = arguments?.getString("tableName") ?: ""
        passedStatusStr = arguments?.getString("orderStatus") ?: "PREPARING"
        passedOrderTime = arguments?.getString("orderTime") ?: ""

        Log.d(TAG, "📱 [FRAGMENT] Received Arguments -> OrderId: '$currentOrderId', DocPath: '$currentDocPath', Table: '$passedTableName', Status: '$passedStatusStr', Time: '$passedOrderTime'")

        setupToolbar()
        setupRowRecyclerView()
        observeSpecState()

        // Fetch detailed items payload from Firestore
        Log.d(TAG, "📱 [FRAGMENT] Triggering loadOrderSpecifications for Manager: $managerId, Order: $currentOrderId, DocPath: '$currentDocPath'")
        viewModel.loadOrderSpecifications(
            managerId = managerId,
            orderId = currentOrderId,
            docPath = currentDocPath,
            preloadedTableName = passedTableName,
            preloadedStatus = passedStatusStr,
            preloadedTime = passedOrderTime
        )
    }

    override fun onStart() {
        super.onStart()
        (activity as? WaiterHomeActivity)?.hideBottomNavigation()
    }

    private fun setupToolbar() {
        val toolbar = binding.orderDetailToolbar
        com.multirestro.app.staff_dash.utils.StaffToolbarHelper.setupStandardStaffToolbar(
            toolbar,
            getString(R.string.order_details)
        )
        
        // Top-right Red Delete / Cancel Order Icon (Default hidden until status is evaluated in observeSpecState)
        toolbar.toolbarImgNotification.setImageResource(R.drawable.ic_delete_24dp)
        toolbar.toolbarImgNotification.setColorFilter(ContextCompat.getColor(requireContext(), android.R.color.holo_red_dark))
        toolbar.toolbarImgNotification.visibility = View.GONE

        toolbar.toolbarImgMenu.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    private fun setupRowRecyclerView() {
        rowAdapter = OrderDetailRowAdapter(
            onServeItemClicked = { clickedItem ->
                val state = viewModel.uiState.value
                val managerId = SessionManager(requireContext()).getRestaurantId()
                val itemName = clickedItem.name
                Toast.makeText(context, "Serving $itemName...", Toast.LENGTH_SHORT).show()
                viewModel.serveSingleItem(
                    managerId = managerId,
                    floorId = state.floorId,
                    tableId = state.tableId,
                    orderDocId = state.documentId,
                    itemId = clickedItem.id
                )
            }
        )
        binding.rvExpandedOrderItems.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = rowAdapter
        }
    }

    private fun setActionButtonsEnabled(enabled: Boolean) {
        _binding?.let { b ->
            b.btnMarkAsServed.isEnabled = enabled
            b.btnAddMoreItems.isEnabled = enabled
            b.btnGenerateBill.isEnabled = enabled
            b.orderDetailToolbar.toolbarImgNotification.isEnabled = enabled
            b.orderDetailToolbar.toolbarImgMenu.isEnabled = enabled

            val alphaVal = if (enabled) 1.0f else 0.5f
            b.btnMarkAsServed.alpha = alphaVal
            b.btnAddMoreItems.alpha = alphaVal
            b.btnGenerateBill.alpha = alphaVal
            b.orderDetailToolbar.toolbarImgNotification.alpha = alphaVal
        }
    }

    private fun observeSpecState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->

                    if (state.isLoading) {
                        setActionButtonsEnabled(false)
                        binding.pbOrderDetailLoading.visibility = View.VISIBLE
                        // Keep layout container visible so header info (Table, OrderId, Status) renders instantly
                        binding.nsvContentContainer.visibility = View.VISIBLE
                        binding.layoutActionButtons.visibility = View.VISIBLE
                    } else {
                        setActionButtonsEnabled(true)
                        Log.i(TAG, "📱 [FRAGMENT] UI State -> Rendered! Displaying ${state.items.size} dish items for Table '${state.tableName}'")

                        binding.pbOrderDetailLoading.visibility = View.GONE
                        binding.nsvContentContainer.visibility = View.VISIBLE
                        binding.layoutActionButtons.visibility = View.VISIBLE

                        binding.tvExpandedTableId.text = state.tableName
                        val displayOrderId = if (state.orderId.startsWith("#")) state.orderId else "#${state.orderId}"
                        binding.tvExpandedOrderId.text = displayOrderId
                        binding.tvExpandedTimestamp.text = state.timeStamp

                        if (state.customerName.isNotBlank() && !state.customerName.equals("N/A", true)) {
                            binding.layoutCustomerRow.visibility = View.VISIBLE
                            binding.tvExpandedCustomerName.text = state.customerName
                        } else {
                            binding.layoutCustomerRow.visibility = View.GONE
                        }

                        // Display overall Chef Rejection Note Banner if available
                        if (state.rejectionReason.isNotBlank()) {
                            binding.tvExpandedRejectionReason.visibility = View.VISIBLE
                            binding.tvExpandedRejectionReason.text = "⚠️ Chef Note: ${state.rejectionReason}"
                        } else {
                            binding.tvExpandedRejectionReason.visibility = View.GONE
                        }

                        // Status Tag Configuration - Using centralized utility with Header Card
                        StatusUIUtils.applyStatusUI(requireContext(), binding.tvExpandedStatusTag, state.status, state.tableName, binding.cardHeaderContainer)

                        // Update adapter with current order status to ensure items reflect served/ready states
                        rowAdapter.updateOrderStatus(state.status, state.tableName)

                        val isCounter = state.tableName.contains("Counter", true) ||
                                state.tableName.contains("Takeaway", true) ||
                                state.tableName.contains("Express", true)

                        val hasReadyItems = state.items.any {
                            (it.status.equals("READY", true) || (it.readyQuantity >= it.quantity && it.quantity > 0)) &&
                                    !it.status.equals("SERVED", true) && !it.status.equals("PAID", true) && !it.status.equals("REJECTED", true)
                        }

                        // Bottom Actions Logic
                        when (state.status) {
                            ActiveOrderStatus.PENDING, ActiveOrderStatus.PREPARING -> {
                                if (hasReadyItems) {
                                    binding.btnMarkAsServed.text = if (isCounter) "Confirm Handover" else getString(R.string.mark_as_served)
                                    binding.btnMarkAsServed.visibility = View.VISIBLE
                                } else {
                                    binding.btnMarkAsServed.visibility = View.GONE
                                }
                                binding.btnAddMoreItems.visibility = View.VISIBLE
                                binding.btnGenerateBill.visibility = View.GONE
                            }
                            ActiveOrderStatus.READY -> {
                                binding.btnMarkAsServed.text = if (isCounter) "Confirm Handover" else getString(R.string.mark_as_served)
                                binding.btnMarkAsServed.visibility = View.VISIBLE
                                binding.btnAddMoreItems.visibility = View.VISIBLE
                                binding.btnGenerateBill.visibility = View.GONE
                            }
                            ActiveOrderStatus.SERVED -> {
                                binding.btnMarkAsServed.visibility = View.GONE
                                binding.btnAddMoreItems.visibility = View.VISIBLE
                                binding.btnGenerateBill.visibility = View.VISIBLE
                            }
                            ActiveOrderStatus.BILLING -> {
                                binding.btnMarkAsServed.visibility = View.GONE
                                binding.btnAddMoreItems.visibility = View.VISIBLE
                                binding.btnGenerateBill.visibility = View.GONE
                            }
                            else -> {
                                binding.btnMarkAsServed.visibility = View.GONE
                                binding.btnAddMoreItems.visibility = View.GONE
                                binding.btnGenerateBill.visibility = View.GONE
                            }
                        }

                        // Submit items list to adapter
                        rowAdapter.submitList(state.items)

                        // Financial totals
                        binding.tvExpandedSubtotal.text = "${getString(R.string.currency_symbol)} ${state.subtotal}"
                        binding.tvExpandedGstLabel.text = state.taxLabel
                        binding.tvExpandedGst.text = "${getString(R.string.currency_symbol)} ${String.format(java.util.Locale.US, "%.2f", state.gstAmount)}"
                        binding.tvExpandedGrandTotal.text = "${getString(R.string.currency_symbol)} ${String.format(java.util.Locale.US, "%.2f", state.grandTotal)}"

                        // Mark as Served / Handover Action
                        binding.btnMarkAsServed.setOnClickListener {
                            val managerId = SessionManager(requireContext()).getRestaurantId()
                            
                            val feedbackMsg = if (isCounter) "Order Handed Over!" else "Order marked as Served!"
                            Toast.makeText(context, feedbackMsg, Toast.LENGTH_SHORT).show()

                            // Lock all action buttons simultaneously to prevent double-taps
                            setActionButtonsEnabled(false)

                            viewModel.finalizeOrderAsServed(
                                managerId = managerId,
                                floorId = state.floorId,
                                tableId = state.tableId,
                                orderDocId = state.documentId
                            ) {
                                setActionButtonsEnabled(true)
                            }
                        }

                        // Add More Items Action
                        binding.btnAddMoreItems.setOnClickListener {
                            setActionButtonsEnabled(false)
                            Log.d(TAG, "📱 [FRAGMENT] 'Add Items' clicked. Navigating to WaiterOrderTakingFragment for Table: ${state.tableName}")
                            
                            val bundle = Bundle().apply {
                                putString("tableId", state.tableId)
                                putString("tableName", state.tableName)
                                putString("floorId", state.floorId)
                                putString("status", "OCCUPIED")
                                putString("existingOrderDocId", state.documentId)
                                putString("existingOrderId", state.orderId)
                            }

                            val orderTakingFragment = WaiterOrderTakingFragment().apply {
                                arguments = bundle
                            }

                            val containerId = NavigationUtils.getHostContainerId(activity)
                            if (containerId != 0) {
                                parentFragmentManager.beginTransaction()
                                    .replace(containerId, orderTakingFragment)
                                    .addToBackStack(null)
                                    .commit()
                            }
                        }

                        // Generate Bill Action
                        binding.btnGenerateBill.setOnClickListener {
                            setActionButtonsEnabled(false)
                            val managerId = SessionManager(requireContext()).getRestaurantId()
                            Log.d(TAG, "📱 [FRAGMENT] 'Generate Bill' clicked for DocId: '${state.documentId}'")

                            Toast.makeText(context, "Order sent to Billing!", Toast.LENGTH_SHORT).show()

                            viewModel.finalizeOrderAsBilling(
                                managerId = managerId,
                                floorId = state.floorId,
                                tableId = state.tableId,
                                orderDocId = state.documentId
                            ) {
                                setActionButtonsEnabled(true)
                                parentFragmentManager.popBackStack()
                            }
                        }

                        // Top Right Cancel Order Toolbar Icon
                        val sessionRole = SessionManager(requireContext()).getRole()
                        val isManagerOrOwner = AppRoleConstants.isManagerRole(sessionRole)

                        val isFinalizedState = state.status == ActiveOrderStatus.PAID || 
                                               state.status == ActiveOrderStatus.BILLING || 
                                               state.status == ActiveOrderStatus.SERVED

                        val canCancelOrder = when {
                            isFinalizedState -> false
                            state.status == ActiveOrderStatus.PENDING -> true
                            state.status == ActiveOrderStatus.PREPARING || state.status == ActiveOrderStatus.READY -> isManagerOrOwner
                            else -> false
                        }

                        if (canCancelOrder) {
                            binding.orderDetailToolbar.toolbarImgNotification.visibility = View.VISIBLE
                            binding.orderDetailToolbar.toolbarImgNotification.setOnClickListener {
                                setActionButtonsEnabled(false)
                                Log.d(TAG, "📱 [FRAGMENT] Toolbar 'Cancel Order' icon clicked for OrderId: '${state.orderId}'")
                                showManagerPinVerificationDialog(state)
                            }
                        } else {
                            binding.orderDetailToolbar.toolbarImgNotification.visibility = View.GONE
                            binding.orderDetailToolbar.toolbarImgNotification.setOnClickListener(null)
                        }
                    }

                    state.errorMessage?.let { error ->
                        Log.e(TAG, "📱 [FRAGMENT] Error displayed to user: $error")
                        setActionButtonsEnabled(true)
                        binding.pbOrderDetailLoading.visibility = View.GONE
                        Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun showManagerPinVerificationDialog(state: OrderDetailExpansionUiState) {
        ManagerPinVerificationDialog(
            context = requireContext(),
            title = "Manager PIN Required",
            subtitle = "Enter 4-digit Manager PIN to cancel Order ${state.orderId} (${state.tableName})",
            confirmButtonText = "Verify & Cancel",
            onDismissed = {
                setActionButtonsEnabled(true)
            },
            onVerified = { reason ->
                val sessionMgr = SessionManager(requireContext())
                val managerId = sessionMgr.getRestaurantId().ifEmpty { sessionMgr.getUid() ?: "" }
                Toast.makeText(requireContext(), "Cancelling order...", Toast.LENGTH_SHORT).show()

                viewModel.cancelActiveOrder(
                    managerId = managerId,
                    floorId = state.floorId,
                    tableId = state.tableId,
                    orderDocId = state.documentId,
                    reason = reason
                ) {
                    Toast.makeText(
                        requireContext(),
                        "Order cancelled successfully!",
                        Toast.LENGTH_SHORT
                    ).show()
                    parentFragmentManager.popBackStack()
                }
            }
        ).show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
