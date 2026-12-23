package com.multirestro.app.manager_single_res_dash.views

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.databinding.BottomSheetRestaurantDetailsBinding
import com.multirestro.app.manager_single_res_dash.registration_form_screen.adapter.FormAdapter
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.FormItem
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.RegistrationDataModel
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.formatPhoneNumber
import com.multirestro.app.manager_single_res_dash.uistate.RestaurantDetailsUiState
import com.multirestro.app.manager_single_res_dash.viewModel.RestaurantDetailsViewModel
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.manager_single_res_dash.SingleResOwnerHomeActivity
import android.content.Intent
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.launch

class RestaurantDetailsBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetRestaurantDetailsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: RestaurantDetailsViewModel by viewModels()
    private lateinit var sessionManager: SessionManager
    private var ownerUid: String = ""

    companion object {
        private const val ARG_OWNER_UID = "arg_owner_uid"
        private const val TAG = "ResDetailsBS"

        fun newInstance(ownerUid: String): RestaurantDetailsBottomSheet {
            val fragment = RestaurantDetailsBottomSheet()
            val args = Bundle()
            args.putString(ARG_OWNER_UID, ownerUid)
            fragment.arguments = args
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ownerUid = arguments?.getString(ARG_OWNER_UID) ?: ""
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetRestaurantDetailsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i("BottomSheetDebug", "📄 [BOTTOM SHEET] Opened RestaurantDetailsBottomSheet for ownerUid: '$ownerUid'")
        sessionManager = SessionManager(requireContext())
        
        binding.btnClose.setOnClickListener { dismiss() }
        binding.btnCloseHeader.setOnClickListener { dismiss() }
        
        setupRecyclerView()
        observeViewModel()

        if (ownerUid.isNotEmpty()) {
            viewModel.fetchRestaurantDetails(ownerUid, sessionManager)
        } else {
            dismiss()
        }
    }

    override fun onStart() {
        super.onStart()
        val dialog = dialog as? com.google.android.material.bottomsheet.BottomSheetDialog
        val bottomSheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
        bottomSheet?.let {
            val behavior = com.google.android.material.bottomsheet.BottomSheetBehavior.from(it)
            behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
            behavior.skipCollapsed = true

            val displayMetrics = resources.displayMetrics
            val maxHeight = (displayMetrics.heightPixels * 0.82).toInt()
            it.layoutParams.height = maxHeight
            it.requestLayout()
        }
    }

    private fun setupRecyclerView() {
        binding.rvDetails.layoutManager = LinearLayoutManager(requireContext())
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.uiState.collect { state ->
                when (state) {
                    is RestaurantDetailsUiState.Loading -> { }
                    is RestaurantDetailsUiState.Success -> {
                        displayData(state.data)
                    }
                    is RestaurantDetailsUiState.Error -> {
                        Toast.makeText(requireContext(), state.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    private fun displayData(data: RegistrationDataModel) {
        val reviewItems = mutableListOf<FormItem>()

        // Shared function to start editing at a specific step
        val startEditAction: (Int) -> Unit = { step ->
            Log.i(TAG, "Action: Editing Restaurant at Step $step")
            
            // 1. Save data as draft so it can be restored in the registration activity
            sessionManager.saveRegistrationDraft(data)
            
            // 2. Start Registration Activity in Edit Mode
            val intent = Intent(requireContext(), SingleResOwnerHomeActivity::class.java).apply {
                putExtra(AppConstants.EXTRA_EDIT_MODE, true)
                putExtra(AppConstants.EXTRA_START_STEP, step)
            }
            startActivity(intent)
            dismiss()
        }

        val ownerName = data.getUnifiedFullName().ifEmpty { sessionManager.getUserName().orEmpty() }
        val ownerEmail = data.getUnifiedEmail()
        val ownerMobile = formatPhoneNumber(data.getUnifiedMobile().ifEmpty { sessionManager.getPhone().orEmpty() })

        // 1. OWNER CARD - Using unified getters to handle old and new data formats with session fallback
        reviewItems.add(FormItem.ReviewCard(
            title = "OWNER INFORMATION",
            details = listOf(
                "Name" to ownerName,
                "Email" to ownerEmail,
                "Mobile" to ownerMobile
            ),
            onEditClick = { startEditAction(1) }
        ))

        // 2. RESTAURANT CARD
        reviewItems.add(FormItem.ReviewCard(
            title = "RESTAURANT DETAILS",
            details = listOf(
                "Name" to data.restaurantName,
                "Type" to data.businessType,
                "Legal Name" to data.legalName,
                "Display Name" to data.displayName
            ),
            onEditClick = { startEditAction(1) }
        ))

        val effectiveAddress = data.getEffectiveAddressInfo()
        val effectiveTax = data.getEffectiveTaxSettings()

        // 3. LOCATION CARD
        reviewItems.add(FormItem.ReviewCard(
            title = "LOCATION",
            details = listOf(
                "Address" to "${effectiveAddress.address}, ${effectiveAddress.city}, ${effectiveAddress.state}",
                "PIN Code" to effectiveAddress.pinCode,
                "Contact" to formatPhoneNumber(effectiveAddress.contactNumber)
            ),
            onEditClick = { startEditAction(2) }
        ))

        // 4. COMPLIANCE & BILLING (Filtered: No PAN, No Currency as requested)
        reviewItems.add(FormItem.ReviewCard(
            title = "TAX & BILLING",
            details = listOf(
                "GST Number" to effectiveTax.gstNumber,
                "FSSAI No." to data.fssaiNumber,
                "Inv Prefix" to data.invoicePrefix,
                "Tax Rate" to "${effectiveTax.defaultTaxRate}%"
            ),
            onEditClick = { startEditAction(3) }
        )	)

        binding.rvDetails.adapter = FormAdapter(reviewItems) { _, _ -> }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
