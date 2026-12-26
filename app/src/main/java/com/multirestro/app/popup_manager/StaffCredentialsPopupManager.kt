package com.multirestro.app.popup_manager

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Toast
import com.multirestro.app.databinding.DialogStaffCredentialsCreatedBinding

/**
 * Premium custom popup manager for displaying generated Staff ID & Password PIN credentials.
 */
class StaffCredentialsPopupManager(private val context: Context) {

    fun showStaffCredentialsPopup(
        staffName: String,
        staffRole: String,
        staffId: String,
        passwordPin: String,
        isEditMode: Boolean,
        onDone: () -> Unit
    ) {
        val dialog = Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(false)
        }
        val binding = DialogStaffCredentialsCreatedBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(binding.root)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        if (isEditMode) {
            binding.tvTitle.text = "Profile Updated Successfully!"
            binding.tvSubtitle.text = "Staff details have been updated on the cloud database."
            binding.layoutCredentialsCard.visibility = View.GONE
            binding.btnCopy.visibility = View.GONE
            binding.btnShare.visibility = View.GONE
        } else {
            binding.tvTitle.text = "Staff Registered Successfully!"
            binding.tvSubtitle.text = "Account created. Share login credentials with the employee:"
            binding.layoutCredentialsCard.visibility = View.VISIBLE
            binding.btnCopy.visibility = View.VISIBLE
            binding.btnShare.visibility = View.VISIBLE

            binding.tvStaffNameValue.text = staffName.ifEmpty { "Staff Member" }
            binding.tvStaffRoleValue.text = staffRole.ifEmpty { "Staff" }
            binding.tvStaffIdValue.text = staffId
            binding.tvStaffPasswordValue.text = passwordPin
        }

        val shareText = "Hello $staffName,\nYour MultiRestro staff account is ready!\n\n" +
                "👤 Staff Login ID: $staffId\n" +
                "🔑 Password PIN: $passwordPin\n\n" +
                "Download the MultiRestro Staff App and sign in."

        binding.btnCopy.setOnClickListener {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Staff Credentials", "Staff ID: $staffId\nPassword: $passwordPin")
            clipboard.setPrimaryClip(clip)
            Toast.makeText(context, "Credentials copied to clipboard! 📋", Toast.LENGTH_SHORT).show()
        }

        binding.btnShare.setOnClickListener {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            context.startActivity(Intent.createChooser(intent, "Share Staff Credentials via"))
        }

        binding.btnDone.setOnClickListener {
            dialog.dismiss()
            onDone()
        }

        dialog.show()
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
    }
}
