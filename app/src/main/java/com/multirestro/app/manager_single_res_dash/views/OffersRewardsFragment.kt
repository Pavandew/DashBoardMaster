package com.multirestro.app.manager_single_res_dash.views

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentOffersRewardsBinding
import com.multirestro.app.popup_manager.SuccessPopupManager
import com.multirestro.app.staff_dash.utils.StaffToolbarHelper
import com.multirestro.app.subscription.models.SubscriptionStatus
import com.multirestro.app.subscription.repo.SubscriptionRepository
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.launch

class OffersRewardsFragment : Fragment() {

    companion object {
        private const val TAG = "OffersRewardsFragment"
    }

    private var _binding: FragmentOffersRewardsBinding? = null
    private val binding get() = _binding!!

    private val sessionManager by lazy { SessionManager(requireContext()) }
    private val subscriptionRepository by lazy { SubscriptionRepository(requireContext()) }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOffersRewardsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "onViewCreated: Initializing Offers & Rewards screen.")

        setupToolbar()
        setupReferralSection()
        loadSubscriptionBonusState()
    }

    private fun setupToolbar() {
        StaffToolbarHelper.setupStandardStaffToolbar(
            binding.offersToolbar,
            "Offers & Rewards"
        )
        binding.offersToolbar.apply {
            toolbarImgMenu.visibility = View.VISIBLE
            toolbarImgMenu.setImageResource(R.drawable.ic_arrow_back_24dp)
            toolbarImgMenu.setOnClickListener {
                if (parentFragmentManager.backStackEntryCount > 0) {
                    parentFragmentManager.popBackStack()
                } else {
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
            toolbarImgNotification.visibility = View.GONE
            tvToolbarEndText.visibility = View.GONE
        }
    }

    private fun setupReferralSection() {
        val resId = sessionManager.getRestaurantId().ifEmpty { sessionManager.getUid() }
        val cleanSuffix = resId.takeLast(6).uppercase()
        val referralCode = "MULTIRESTRO-$cleanSuffix"

        binding.tvReferralCode.text = "Code: $referralCode"

        val shareMessage = "Hello 👋\nI use MultiRestro to manage our restaurant POS, Orders & Kitchen KDS!\n\n" +
                "Sign up with my referral code *$referralCode* to get 15 extra bonus days on your trial:\n" +
                "https://multirestro.com/"

        binding.btnCopyCode.setOnClickListener {
            val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("MultiRestro Referral Code", referralCode)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(requireContext(), "Referral Code copied! 📋", Toast.LENGTH_SHORT).show()
        }

        binding.btnShareWhatsApp.setOnClickListener {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareMessage)
            }
            startActivity(Intent.createChooser(shareIntent, "Share Referral Code via"))
        }
    }

    private fun loadSubscriptionBonusState() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val userSub = subscriptionRepository.getUserSubscriptionInfo()
                val isTrialActive = userSub.status == SubscriptionStatus.TRIAL && userSub.trialDaysRemaining > 0 && !userSub.isExpired()

                if (isTrialActive) {
                    binding.cardSetupBonus.visibility = View.VISIBLE
                    binding.btnClaimSetupBonus.isEnabled = true
                    binding.btnClaimSetupBonus.setOnClickListener {
                        claimSetupBonus()
                    }
                } else {
                    // Offer is strictly valid ONLY during active free trial.
                    // If trial is expired or user is on paid plan, hide the card completely!
                    binding.cardSetupBonus.visibility = View.GONE
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error checking bonus state", e)
            }
        }
    }

    private fun claimSetupBonus() {
        binding.btnClaimSetupBonus.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val resId = sessionManager.getRestaurantId().ifEmpty { sessionManager.getUid() }
            val success = subscriptionRepository.grantSetupBonusDays(resId)
            binding.btnClaimSetupBonus.isEnabled = true

            if (success) {
                binding.btnClaimSetupBonus.text = "🎉 +15 Days Active"
                binding.btnClaimSetupBonus.isEnabled = false
                SuccessPopupManager(requireContext()).showSuccessPopup(
                    "🎉 Congratulations! You earned +15 Bonus Days for completing setup. Your trial is extended!"
                )
            } else {
                Toast.makeText(
                    requireContext(),
                    "Setup bonus already claimed or trial expired.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
