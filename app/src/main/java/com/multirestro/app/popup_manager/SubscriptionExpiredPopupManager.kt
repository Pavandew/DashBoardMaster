package com.multirestro.app.popup_manager

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowManager
import com.multirestro.app.databinding.DialogSubscriptionExpiredPremiumBinding

/**
 * Premium custom popup manager for Subscription Expired alerts across Manager and Staff portals.
 */
class SubscriptionExpiredPopupManager(private val context: Context) {

    fun showSubscriptionExpiredPopup(
        isManagerOrOwner: Boolean,
        onUpgradeClicked: (() -> Unit)?,
        onLogoutClicked: (() -> Unit)?
    ): Dialog {
        val dialog = Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(false)
        }
        val binding = DialogSubscriptionExpiredPremiumBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        if (isManagerOrOwner) {
            binding.tvSubExpiredTitle.text = "Restaurant Pass Expired"
            binding.tvSubExpiredMessage.text = "Your restaurant's POS & Billing pass has ended. Upgrade your subscription pass to restore live order taking, kitchen KDS workstation, and cashier settlement center access."
            binding.btnSubUpgrade.text = "Upgrade Pass"
            binding.btnSubCancel.visibility = View.VISIBLE

            binding.btnSubUpgrade.setOnClickListener {
                dialog.dismiss()
                onUpgradeClicked?.invoke()
            }
            binding.btnSubCancel.setOnClickListener {
                dialog.dismiss()
            }
        } else {
            binding.tvSubExpiredTitle.text = "Subscription Expired"
            binding.tvSubExpiredMessage.text = "Your restaurant's subscription pass has ended. All live order taking, kitchen KDS workstation, and cashier settlement features are temporarily paused.\n\nPlease inform your restaurant owner or manager to renew the subscription pass to resume service."
            binding.btnSubUpgrade.text = "Logout Account"
            binding.btnSubCancel.visibility = View.GONE

            binding.btnSubUpgrade.setOnClickListener {
                dialog.dismiss()
                onLogoutClicked?.invoke()
            }
        }

        dialog.show()
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        return dialog
    }
}
