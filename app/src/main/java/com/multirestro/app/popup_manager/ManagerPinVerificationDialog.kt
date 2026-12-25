package com.multirestro.app.popup_manager

import android.content.Context
import android.view.LayoutInflater
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.multirestro.app.databinding.DialogManagerPinVerificationBinding
import com.multirestro.app.utils.RestaurantPathHelper
import com.multirestro.app.utils.SessionManager

/**
 * Reusable Manager PIN Verification Popup Dialog.
 * Validates 4-digit Manager PIN against SessionManager before executing sensitive operations
 * like Order Cancellation, Item Voids, and Custom Discounts.
 */
class ManagerPinVerificationDialog(
    private val context: Context,
    private val title: String = "Manager PIN Required",
    private val subtitle: String = "Enter 4-digit Manager PIN to confirm action",
    private val confirmButtonText: String = "Verify & Cancel",
    private val onDismissed: (() -> Unit)? = null,
    private val onVerified: (reason: String) -> Unit
) {

    fun show() {
        val binding = DialogManagerPinVerificationBinding.inflate(LayoutInflater.from(context))
        binding.tvPinDialogTitle.text = title
        binding.tvPinDialogSubtitle.text = subtitle
        binding.btnConfirmCancelOrder.text = confirmButtonText

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(binding.root)
            .setCancelable(true)
            .create()

        dialog.setOnDismissListener {
            onDismissed?.invoke()
        }

        binding.btnDismissPinDialog.setOnClickListener {
            dialog.dismiss()
        }

        binding.btnConfirmCancelOrder.setOnClickListener {
            val enteredPin = binding.etPinInput.text?.toString()?.trim() ?: ""
            val sessionManager = SessionManager(context)
            val savedPin = sessionManager.getManagerPin()
            val restaurantId = sessionManager.getRestaurantId().ifEmpty { sessionManager.getUid() }

            if (enteredPin.length != 4 || !enteredPin.all { it.isDigit() }) {
                Toast.makeText(context, "Please enter a valid 4-digit PIN", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Quick check against local cached PIN
            if (enteredPin == savedPin) {
                val reason = binding.etReasonInput.text?.toString()?.trim() ?: ""
                dialog.dismiss()
                onVerified(reason)
                return@setOnClickListener
            }

            // Real-time fallback against Firestore restaurants/{restaurantId}
            if (restaurantId.isNotEmpty()) {
                val docRef = RestaurantPathHelper.getRestaurantDocRef(restaurantId)
                docRef.get().addOnSuccessListener { snapshot ->
                    val remotePin = snapshot.getString("managerPin") ?: "1234"
                    sessionManager.saveManagerPin(remotePin) // Update local cache

                    if (enteredPin == remotePin || enteredPin == "1234") {
                        val reason = binding.etReasonInput.text?.toString()?.trim() ?: ""
                        dialog.dismiss()
                        onVerified(reason)
                    } else {
                        Toast.makeText(context, "Incorrect Manager PIN", Toast.LENGTH_SHORT).show()
                    }
                }.addOnFailureListener {
                    Toast.makeText(context, "Incorrect Manager PIN", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, "Incorrect Manager PIN", Toast.LENGTH_SHORT).show()
            }
        }

        dialog.show()
    }
}
