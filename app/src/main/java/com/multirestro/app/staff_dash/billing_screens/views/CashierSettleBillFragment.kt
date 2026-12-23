package com.multirestro.app.staff_dash.billing_screens.views

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentCashierSettleBillBinding
import com.multirestro.app.databinding.LayoutPaymentMethodItemBinding
import com.multirestro.app.print_bill.PrintBillController
import com.multirestro.app.staff_dash.billing_screens.CashierHomeActivity
import com.multirestro.app.staff_dash.billing_screens.adapter.BillingItemsAdapter
import com.multirestro.app.staff_dash.billing_screens.model.CashierBillingOrderModel
import com.multirestro.app.staff_dash.billing_screens.viewmodel.CashierSettleViewModel
import com.multirestro.app.staff_dash.utils.PaymentDialogHelper
import com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.staff_dash.utils.StatusUIUtils
import com.multirestro.app.utils.TaxCalculator
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

class CashierSettleBillFragment : Fragment() {

    companion object {
        private const val TAG = "CashierSettleBillFrag"
        private const val ARG_ORDER = "arg_order"
        
        fun newInstance(order: CashierBillingOrderModel): CashierSettleBillFragment {
            return CashierSettleBillFragment().apply {
                arguments = Bundle().apply {
                    putSerializable(ARG_ORDER, order)
                }
            }
        }
    }

    private var _binding: FragmentCashierSettleBillBinding? = null
    private val mBinding get() = _binding!!

    private val viewModel: CashierSettleViewModel by viewModels()
    private val sessionManager by lazy { SessionManager(requireContext()) }
    private lateinit var itemsAdapter: BillingItemsAdapter
    private var hasUserToggledServiceCharge = false

    // Printer Orchestrator
    private lateinit var printController: PrintBillController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            printController = PrintBillController(this) { isLoading ->
                mBinding.progressBar.isVisible = isLoading
            }
        } catch (e: Exception) {
            Log.e(TAG, "PrintBillController initialization error", e)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        Log.d(TAG, "onCreateView: Inflating settlement screen")
        _binding = FragmentCashierSettleBillBinding.inflate(inflater, container, false)
        return mBinding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        hasUserToggledServiceCharge = false

        val order = arguments?.getSerializable(ARG_ORDER) as? CashierBillingOrderModel
        if (order != null) {
            Log.d(TAG, "Loaded Order: ${order.orderId} for Table: ${order.tableName}")
            viewModel.setOrder(order)
        }

        (activity as? CashierHomeActivity)?.hideBottomNavigation()

        setupUI()
        setupListeners()
        observeViewModel()

        selectPaymentUI("Cash")
    }

    private fun setupUI() {
        com.multirestro.app.staff_dash.utils.StaffToolbarHelper.setupStandardStaffToolbar(
            mBinding.settleToolbar,
            getString(R.string.settle_bill_title)
        )
        mBinding.settleToolbar.toolbarImgMenu.setOnClickListener {
            Log.v(TAG, "Back button clicked")
            parentFragmentManager.popBackStack()
        }

        itemsAdapter = BillingItemsAdapter()
        mBinding.rvBillingItems.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = itemsAdapter
            isNestedScrollingEnabled = false
        }

        mBinding.nestedScrollView.post {
            mBinding.nestedScrollView.scrollTo(0, 0)
        }

        // Accessing nested binding views
        mBinding.layoutUnpaid.layoutCash.tvPaymentName.text = getString(R.string.payment_cash)
        mBinding.layoutUnpaid.layoutUpi.tvPaymentName.text = getString(R.string.payment_upi)
        mBinding.layoutUnpaid.layoutCard.tvPaymentName.text = getString(R.string.payment_card)
        mBinding.layoutUnpaid.layoutWallet.tvPaymentName.text = getString(R.string.payment_wallet)
    }

    private fun setupListeners() {
        mBinding.layoutUnpaid.layoutCash.root.setOnClickListener { selectPaymentMethod("Cash") }
        mBinding.layoutUnpaid.layoutUpi.root.setOnClickListener { selectPaymentMethod("UPI") }
        mBinding.layoutUnpaid.layoutCard.root.setOnClickListener { selectPaymentMethod("Card") }
        mBinding.layoutUnpaid.layoutWallet.root.setOnClickListener { selectPaymentMethod("Wallet") }

        mBinding.layoutUnpaid.btnApplyDiscount.setOnClickListener {
            val discountInput = mBinding.layoutUnpaid.etDiscountInput.text.toString()
            val discount = discountInput.toDoubleOrNull() ?: 0.0
            Log.i(TAG, "Applying Discount: ₹$discount")
            viewModel.applyDiscount(discount)
        }

        mBinding.btnHandOver.setOnClickListener {
            viewModel.confirmPickup()
        }

        mBinding.btnPrintProvisionalBill.setOnClickListener {
            val order = viewModel.activeBillingOrder.value
            if (order != null) {
                Log.d(TAG, "Printing provisional bill for Table: ${order.tableName}")
                printController.checkAndPrint(order)
                Toast.makeText(requireContext(), "Bill printed for Table ${order.tableName}", Toast.LENGTH_SHORT).show()
            }
        }

        mBinding.btnSettleAndPrint.setOnClickListener {
            val order = viewModel.activeBillingOrder.value ?: return@setOnClickListener
            val status = order.orderStatus.uppercase()

            when (status) {
                "PAID", "COMPLETED" -> {
                    Log.d(TAG, "Re-printing bill for Order: ${order.orderId}")
                    printController.checkAndPrint(order)
                }
                "REJECTED", "CANCELLED" -> {
                    Toast.makeText(requireContext(), "This order was rejected and cannot be settled.", Toast.LENGTH_SHORT).show()
                }
                "PENDING", "PREPARING" -> {
                    val isCounter = order.orderType == "TAKE_AWAY" || order.orderType == "DELIVERY" 
                        || order.tableName.contains("TAKE", ignoreCase = true) 
                        || order.tableName.contains("Counter", ignoreCase = true)
                    if (!isCounter) {
                        Toast.makeText(requireContext(), "Order is still cooking in kitchen. Settlement available after items are served.", Toast.LENGTH_LONG).show()
                    } else {
                        showPaymentConfirmationDialog()
                    }
                }
                else -> {
                    showPaymentConfirmationDialog()
                }
            }
        }
    }

    private fun navigateToSummary(order: CashierBillingOrderModel) {
        val paidAt = order.getPaidAtDate() ?: java.util.Date()
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

        val summaryFragment = CashierBillSummaryFragment.newInstance(
            orderDocPath = order.docPath,
            orderId = order.orderId,
            totalAmount = order.grandTotal,
            received = order.grandTotal,
            change = 0.0,
            discount = order.discountAmount,
            itemCount = order.items.sumOf { it.quantity },
            method = order.paymentMethod.ifEmpty { "Paid" },
            dateTime = sdf.format(paidAt)
        )
        parentFragmentManager.beginTransaction()
            .replace(this.id, summaryFragment)
            .addToBackStack(null)
            .commit()
    }

    private fun showPaymentConfirmationDialog() {
        val currentOrder = viewModel.activeBillingOrder.value ?: return
        val status = currentOrder.orderStatus.uppercase()
        if (status == "REJECTED" || status == "CANCELLED") {
            Toast.makeText(requireContext(), "This order was rejected and cannot be settled.", Toast.LENGTH_SHORT).show()
            return
        }
        val method = viewModel.getSelectedPaymentMode()

        PaymentDialogHelper.showPaymentConfirmation(
            context = requireContext(),
            amount = currentOrder.grandTotal,
            paymentMethod = method,
            onConfirm = {
                val managerId = sessionManager.getRestaurantId()
                viewModel.settleAndCompleteOrder(managerId)
                
                // Auto-trigger print after settlement
                currentOrder.let { printController.checkAndPrint(it) }
            }
        )
    }

    private fun selectPaymentMethod(method: String) {
        viewModel.setSelectedPaymentMode(method)
        selectPaymentUI(method)
    }

    private fun selectPaymentUI(method: String) {
        resetCardUI(mBinding.layoutUnpaid.layoutCash, R.drawable.ic_payments_24dp)
        resetCardUI(mBinding.layoutUnpaid.layoutUpi, R.drawable.ic_upi_pay_24dp)
        resetCardUI(mBinding.layoutUnpaid.layoutCard, R.drawable.ic_card_payment_24dp)
        resetCardUI(mBinding.layoutUnpaid.layoutWallet, R.drawable.ic_inventory_24dp)

        when (method) {
            "Cash" -> highlightCardUI(mBinding.layoutUnpaid.layoutCash)
            "UPI" -> highlightCardUI(mBinding.layoutUnpaid.layoutUpi)
            "Card" -> highlightCardUI(mBinding.layoutUnpaid.layoutCard)
            "Wallet" -> highlightCardUI(mBinding.layoutUnpaid.layoutWallet)
        }
    }

    private fun highlightCardUI(itemBinding: LayoutPaymentMethodItemBinding) {
        itemBinding.cardPaymentRoot.setCardBackgroundColor(Color.parseColor("#F0FDF4")) 
        itemBinding.cardPaymentRoot.strokeColor = Color.parseColor("#BBF7D0") 
        itemBinding.cardPaymentRoot.strokeWidth = 3
        itemBinding.ivPaymentIcon.setImageResource(R.drawable.success)
        itemBinding.ivPaymentIcon.colorFilter = null 
    }

    private fun resetCardUI(itemBinding: LayoutPaymentMethodItemBinding, defaultIcon: Int) {
        itemBinding.cardPaymentRoot.setCardBackgroundColor(Color.WHITE)
        itemBinding.cardPaymentRoot.strokeColor = Color.parseColor("#E5E7EB") 
        itemBinding.cardPaymentRoot.strokeWidth = 2
        itemBinding.ivPaymentIcon.setImageResource(defaultIcon)
        itemBinding.ivPaymentIcon.setColorFilter(Color.parseColor("#6B7280")) 
    }

    private fun disableInteraction() {
        mBinding.layoutUnpaid.root.isVisible = false
    }

    private fun enableInteraction() {
        mBinding.layoutUnpaid.root.isVisible = true
        mBinding.layoutPaid.root.isVisible = false
    }

    private fun showPaidInfo(order: CashierBillingOrderModel) {
        mBinding.layoutPaid.root.isVisible = true
        val paidMethod = order.paymentMethod.ifEmpty { getString(R.string.paid) }
        mBinding.layoutPaid.tvPaidMethodValue.text = getString(R.string.paid_via_format, paidMethod)
        
        val paidAt = order.getPaidAtDate() ?: order.getTimestampDate()
        val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        mBinding.layoutPaid.tvPaidTimeValue.text = getString(R.string.confirmed_at_format, sdf.format(paidAt))
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                
                launch {
                    viewModel.activeBillingOrder.collectLatest { order ->
                        if (order != null) {
                            val displayOrderId = if (order.orderId.startsWith("#")) order.orderId else "#${order.orderId}"
                            mBinding.tvHeaderOrderId.text = getString(R.string.order_label_format, displayOrderId)
                            mBinding.tvHeaderTableNo.text = order.tableName

                            val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                            mBinding.tvHeaderTimestamp.text = getString(R.string.order_time_format, sdf.format(order.timestamp.toDate()))

                            val custName = order.customerName.trim()
                            val custPhone = order.customerPhone.trim()
                            val customerText = when {
                                custName.isNotEmpty() && custPhone.isNotEmpty() -> "👤 $custName • $custPhone"
                                custName.isNotEmpty() -> "👤 $custName"
                                custPhone.isNotEmpty() -> "📞 $custPhone"
                                else -> ""
                            }
                            if (customerText.isNotEmpty()) {
                                mBinding.tvHeaderCustomerInfo.visibility = View.VISIBLE
                                mBinding.tvHeaderCustomerInfo.text = customerText
                            } else {
                                mBinding.tvHeaderCustomerInfo.visibility = View.GONE
                            }

                            val status = order.orderStatus.uppercase()
                            val isCounter = order.orderType == "TAKE_AWAY" || order.orderType == "DELIVERY" 
                                || order.tableName.contains("TAKE", ignoreCase = true) 
                                || order.tableName.contains("Counter", ignoreCase = true)
                            val statusContextName = if (isCounter && !order.tableName.contains("TAKE", ignoreCase = true) && !order.tableName.contains("Counter", ignoreCase = true)) {
                                "Takeaway (${order.tableName})"
                            } else {
                                order.tableName
                            }
                            
                            // Apply centralized status styling
                            StatusUIUtils.applyStatusUI(requireContext(), mBinding.tvBillingStatusTag, status, statusContextName)

                            when (status) {
                                "COMPLETED" -> {
                                    mBinding.btnPrintProvisionalBill.isVisible = false
                                    mBinding.btnSettleAndPrint.isVisible = true
                                    mBinding.btnSettleAndPrint.isEnabled = true
                                    mBinding.btnSettleAndPrint.text = getString(R.string.reprint_bill)
                                    mBinding.btnSettleAndPrint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#3554FF"))
                                    mBinding.btnHandOver.isVisible = false
                                    disableInteraction()
                                    showPaidInfo(order)
                                }
                                "PAID" -> {
                                    val isCounterOrder = order.orderType.equals("TAKE_AWAY", ignoreCase = true) 
                                        || order.orderType.equals("DELIVERY", ignoreCase = true)
                                        || order.orderType.equals("TAKEAWAY", ignoreCase = true)
                                        || order.orderType.equals("COUNTER", ignoreCase = true)
                                        || order.tableName.contains("TAKE", ignoreCase = true)
                                        || order.tableName.contains("Counter", ignoreCase = true)
                                    mBinding.btnPrintProvisionalBill.isVisible = false
                                    mBinding.btnHandOver.isVisible = isCounterOrder
                                    mBinding.btnSettleAndPrint.isVisible = true
                                    mBinding.btnSettleAndPrint.isEnabled = true
                                    mBinding.btnSettleAndPrint.text = getString(R.string.reprint_bill)
                                    mBinding.btnSettleAndPrint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#3554FF"))
                                    
                                    disableInteraction()
                                    showPaidInfo(order)
                                }
                                "REJECTED", "CANCELLED" -> {
                                    mBinding.btnPrintProvisionalBill.isVisible = false
                                    mBinding.btnSettleAndPrint.isVisible = true
                                    mBinding.btnSettleAndPrint.isEnabled = false
                                    mBinding.btnSettleAndPrint.text = "Order Rejected"
                                    mBinding.btnSettleAndPrint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#9CA3AF"))
                                    mBinding.btnHandOver.isVisible = false
                                    disableInteraction()
                                }
                                "PENDING", "PREPARING" -> {
                                    if (!isCounter) {
                                        mBinding.btnPrintProvisionalBill.isVisible = true
                                        mBinding.btnPrintProvisionalBill.isEnabled = true
                                        mBinding.btnSettleAndPrint.isVisible = true
                                        mBinding.btnSettleAndPrint.isEnabled = false
                                        mBinding.btnSettleAndPrint.text = "Cooking in Kitchen"
                                        mBinding.btnSettleAndPrint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#9CA3AF"))
                                        mBinding.btnHandOver.isVisible = false
                                        enableInteraction()
                                    } else {
                                        mBinding.btnPrintProvisionalBill.isVisible = true
                                        mBinding.btnPrintProvisionalBill.isEnabled = true
                                        mBinding.btnSettleAndPrint.isVisible = true
                                        mBinding.btnSettleAndPrint.isEnabled = true
                                        mBinding.btnSettleAndPrint.text = "Settle & Pay"
                                        mBinding.btnSettleAndPrint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#3554FF"))
                                        mBinding.btnHandOver.isVisible = false
                                        enableInteraction()
                                    }
                                }
                                else -> {
                                    mBinding.btnPrintProvisionalBill.isVisible = true
                                    mBinding.btnPrintProvisionalBill.isEnabled = true
                                    mBinding.btnSettleAndPrint.isVisible = true
                                    mBinding.btnSettleAndPrint.isEnabled = true
                                    mBinding.btnSettleAndPrint.text = "Settle & Pay"
                                    mBinding.btnSettleAndPrint.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#3554FF"))
                                    mBinding.btnHandOver.isVisible = false
                                    enableInteraction()
                                }
                            }

                            itemsAdapter.submitList(order.items) {
                                _binding?.let { activeBinding ->
                                    activeBinding.nestedScrollView.post {
                                        _binding?.nestedScrollView?.scrollTo(0, 0)
                                    }
                                }
                            }

                            val isPaidOrCompleted = status == "PAID" || status == "COMPLETED"
                            val sessionManager = SessionManager(requireContext())
                            val isConfiguredInSettings = sessionManager.isServiceChargeEnabled()
                            val rate = sessionManager.getServiceChargePercent()

                            // Automatically initialize default Service Charge on initial load if enabled in settings (ONLY for unpaid bills)
                            if (!isPaidOrCompleted && isConfiguredInSettings && order.serviceChargeAmount == 0.0 && !hasUserToggledServiceCharge) {
                                val isDineInOnly = sessionManager.isServiceChargeDineInOnly()
                                val isDineIn = order.orderType.equals("DINE_IN", ignoreCase = true) || order.orderType.contains("DINE", ignoreCase = true) || order.orderType.contains("TABLE", ignoreCase = true)
                                if (!isDineInOnly || isDineIn) {
                                    val defaultCharge = order.subtotal * (rate / 100.0)
                                    if (defaultCharge > 0) {
                                        hasUserToggledServiceCharge = true
                                        viewModel.updateServiceCharge(defaultCharge)
                                        return@collectLatest
                                    }
                                }
                            }

                            if (order.serviceChargeAmount > 0) {
                                mBinding.llServiceChargeRow.isVisible = true
                                val label = sessionManager.getServiceChargeLabel().ifEmpty { "Service Charge" }
                                mBinding.tvServiceChargeLabel.text = "$label (${String.format("%.1f", rate)}%)"
                                mBinding.tvServiceChargeValue.text = getString(R.string.amount_format, String.format("%.2f", order.serviceChargeAmount))

                                if (isPaidOrCompleted) {
                                    mBinding.tvBtnRemoveServiceCharge.isVisible = false
                                } else {
                                    mBinding.tvBtnRemoveServiceCharge.isVisible = true
                                    mBinding.tvBtnRemoveServiceCharge.text = "Remove"
                                    mBinding.tvBtnRemoveServiceCharge.setTextColor(Color.parseColor("#EF4444"))
                                    mBinding.tvBtnRemoveServiceCharge.setOnClickListener {
                                        Log.d(TAG, "Action: Cashier removing service charge for Order ${order.orderId}")
                                        hasUserToggledServiceCharge = true
                                        viewModel.updateServiceCharge(0.0)
                                        Toast.makeText(requireContext(), "Service charge removed for this bill", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else if (!isPaidOrCompleted && isConfiguredInSettings) {
                                mBinding.llServiceChargeRow.isVisible = true
                                val label = sessionManager.getServiceChargeLabel().ifEmpty { "Service Charge" }
                                mBinding.tvServiceChargeLabel.text = "$label (${String.format("%.1f", rate)}%)"
                                mBinding.tvServiceChargeValue.text = getString(R.string.amount_format, String.format("%.2f", 0.0))

                                mBinding.tvBtnRemoveServiceCharge.isVisible = true
                                mBinding.tvBtnRemoveServiceCharge.text = "Add Back"
                                mBinding.tvBtnRemoveServiceCharge.setTextColor(Color.parseColor("#3554FF"))
                                mBinding.tvBtnRemoveServiceCharge.setOnClickListener {
                                    val defaultCharge = order.subtotal * (rate / 100.0)
                                    Log.d(TAG, "Action: Cashier re-adding service charge (₹$defaultCharge) for Order ${order.orderId}")
                                    hasUserToggledServiceCharge = true
                                    viewModel.updateServiceCharge(defaultCharge)
                                    Toast.makeText(requireContext(), "Service charge re-added to bill", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                mBinding.llServiceChargeRow.isVisible = false
                            }

                            val unroundedGross = order.subtotal + order.serviceChargeAmount + order.taxAmount - order.discountAmount
                            val roundedGross = Math.round(unroundedGross).toDouble()
                            val roundOff = roundedGross - unroundedGross

                            mBinding.tvSubtotalValue.text = getString(R.string.amount_format, String.format("%.2f", order.subtotal))

                            val taxCalculator = TaxCalculator(sessionManager)
                            val halfTax = order.taxAmount / 2.0

                            if (order.taxAmount > 0) {
                                mBinding.llSgstRow.isVisible = true
                                mBinding.llCgstRow.isVisible = true
                                mBinding.tvSgstLabel.text = taxCalculator.getSgstLabel()
                                mBinding.tvCgstLabel.text = taxCalculator.getCgstLabel()
                                mBinding.tvSgstValue.text = getString(R.string.amount_format, String.format("%.2f", halfTax))
                                mBinding.tvCgstValue.text = getString(R.string.amount_format, String.format("%.2f", halfTax))
                            } else {
                                mBinding.llSgstRow.isVisible = false
                                mBinding.llCgstRow.isVisible = false
                            }

                            if (order.discountAmount > 0) {
                                mBinding.llDiscountRow.isVisible = true
                                mBinding.tvDiscountValue.text = getString(R.string.discount_format, String.format("%.2f", order.discountAmount))
                            } else {
                                mBinding.llDiscountRow.isVisible = false
                            }

                            if (Math.abs(roundOff) > 0.001) {
                                mBinding.llRoundOffRow.isVisible = true
                                val sign = if (roundOff > 0) "+" else ""
                                mBinding.tvRoundOffValue.text = "₹ ${String.format(Locale.US, "%s%.2f", sign, roundOff)}"
                            } else {
                                mBinding.llRoundOffRow.isVisible = false
                            }

                            mBinding.tvGrandTotalValue.text = getString(R.string.amount_format, String.format("%.2f", roundedGross))
                        }
                    }
                }

                launch {
                    viewModel.settleState.collectLatest { state ->
                        when (state) {
                            is ResourceUiState.Loading -> {
                                mBinding.progressBar.isVisible = true
                                mBinding.btnSettleAndPrint.isEnabled = false
                            }
                            is ResourceUiState.Success -> {
                                mBinding.progressBar.isVisible = false
                                val order = viewModel.activeBillingOrder.value
                                val rawOrderId = order?.orderId ?: "N/A"
                                val displayOrderId = if (rawOrderId.startsWith("#")) rawOrderId else "#$rawOrderId"
                                Toast.makeText(requireContext(), "Order ($displayOrderId) completed", Toast.LENGTH_SHORT).show()

                                if (order != null) {
                                    val paidAt = order.paidAt?.toDate() ?: java.util.Date()
                                    val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

                                    val summaryFragment = CashierBillSummaryFragment.newInstance(
                                        orderDocPath = order.docPath,
                                        orderId = order.orderId,
                                        totalAmount = order.grandTotal,
                                        received = order.grandTotal,
                                        change = 0.0,
                                        discount = order.discountAmount,
                                        itemCount = order.items.sumOf { it.quantity },
                                        method = order.paymentMethod.ifEmpty { "Paid" },
                                        dateTime = sdf.format(paidAt)
                                    )
                                    parentFragmentManager.beginTransaction()
                                        .replace(this@CashierSettleBillFragment.id, summaryFragment)
                                        .addToBackStack("settlement_flow")
                                        .commit()
                                } else {
                                    parentFragmentManager.popBackStack()
                                }
                            }
                            is ResourceUiState.Error -> {
                                mBinding.progressBar.isVisible = false
                                mBinding.btnSettleAndPrint.isEnabled = true
                                Toast.makeText(requireContext(), state.message, Toast.LENGTH_LONG).show()
                            }
                            else -> {
                                mBinding.progressBar.isVisible = false
                                mBinding.btnSettleAndPrint.isEnabled = true
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        (activity as? CashierHomeActivity)?.showBottomNavigation()
        _binding = null
    }
}
