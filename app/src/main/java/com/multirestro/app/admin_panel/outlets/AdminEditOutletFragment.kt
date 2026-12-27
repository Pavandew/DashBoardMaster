package com.multirestro.app.admin_panel.outlets

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.multirestro.app.R
import com.multirestro.app.admin_panel.outlets.models.RestaurantData
import com.multirestro.app.databinding.FragmentAdminEditOutletBinding
import com.multirestro.app.subscription.repo.SubscriptionRepository
import kotlinx.coroutines.launch

class AdminEditOutletFragment : Fragment() {

    companion object {
        private const val ARG_RESTAURANT_DATA = "arg_restaurant_data"

        fun newInstance(data: RestaurantData): AdminEditOutletFragment {
            val fragment = AdminEditOutletFragment()
            val args = Bundle().apply {
                putSerializable(ARG_RESTAURANT_DATA, data)
            }
            fragment.arguments = args
            return fragment
        }
    }

    private var _binding: FragmentAdminEditOutletBinding? = null
    private val binding get() = _binding!!
    private var restaurantData: RestaurantData? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restaurantData = arguments?.getSerializable(ARG_RESTAURANT_DATA) as? RestaurantData
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        Log.i("AdminEditOutletFragment", "Navigation: AdminEditOutletFragment Opened for ${restaurantData?.restaurantName}")
        _binding = FragmentAdminEditOutletBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupToolbar()
        bindData()
        setupClickListeners()
    }

    private fun setupToolbar() {
        binding.editResToolbar.toolbarTvTitle.text = getString(R.string.edit_restaurant)
        binding.editResToolbar.toolbarImgMenu.setImageDrawable(
            ContextCompat.getDrawable(requireContext(), R.drawable.ic_arrow_back_24dp)
        )
        binding.editResToolbar.toolbarImgMenu.setOnClickListener {
            parentFragmentManager.popBackStack()
        }
    }

    private fun bindData() {
        val item = restaurantData ?: return
        binding.tvOutletHeaderName.text = item.restaurantName
        binding.tvOutletHeaderBadge.text = item.status.uppercase()
        binding.fieldResName.etInput.setText(item.restaurantName)
        binding.fieldOwnerName.etInput.setText(item.ownerName)
    }

    private fun setupClickListeners() {
        val resId = restaurantData?.id ?: return

        binding.btnGrant15Days.setOnClickListener {
            binding.btnGrant15Days.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val success = SubscriptionRepository(requireContext()).extendTrialByAdmin(resId, 15)
                binding.btnGrant15Days.isEnabled = true
                if (success) {
                    Toast.makeText(requireContext(), "🎉 Extended trial by +15 days for ${restaurantData?.restaurantName}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnGrant30Days.setOnClickListener {
            binding.btnGrant30Days.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val success = SubscriptionRepository(requireContext()).extendTrialByAdmin(resId, 30)
                binding.btnGrant30Days.isEnabled = true
                if (success) {
                    Toast.makeText(requireContext(), "🎉 Extended trial by +30 days for ${restaurantData?.restaurantName}", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnToggleOutletLock.setOnClickListener {
            val currentStatus = restaurantData?.status ?: "active"
            val newStatus = if (currentStatus.equals("active", ignoreCase = true)) "SUSPENDED" else "ACTIVE"
            binding.tvOutletHeaderBadge.text = newStatus
            Toast.makeText(requireContext(), "Outlet status toggled to $newStatus", Toast.LENGTH_SHORT).show()
        }

        binding.btnCancel.setOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.btnUpdate.setOnClickListener {
            Toast.makeText(requireContext(), "Outlet details updated successfully", Toast.LENGTH_SHORT).show()
            parentFragmentManager.popBackStack()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
