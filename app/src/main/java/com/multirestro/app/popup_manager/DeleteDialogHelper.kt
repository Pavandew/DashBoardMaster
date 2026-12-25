package com.multirestro.app.popup_manager

import android.R
import android.content.Context
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import com.multirestro.app.databinding.DailogDeletePremiumBinding

object DeleteDialogHelper {

    /**
     * Displays a premium red-tinted deletion confirmation dialog using [DailogDeletePremiumBinding].
     */
    fun showDeleteDialog(
        context: Context,
        title: String,
        message: String,
        confirmButtonText: String = "Delete",
        onConfirm: () -> Unit
    ) {
        val binding = DailogDeletePremiumBinding.inflate(LayoutInflater.from(context))

        binding.tvDeleteTitle.text = title
        binding.tvDeleteMessage.text = message
        binding.btnDeleteConfirm.text = confirmButtonText

        val dialog = AlertDialog.Builder(context)
            .setView(binding.root)
            .create()

        dialog.window?.setBackgroundDrawableResource(R.color.transparent)

        binding.btnDeleteCancel.setOnClickListener {
            dialog.dismiss()
        }

        binding.btnDeleteConfirm.setOnClickListener {
            onConfirm()
            dialog.dismiss()
        }

        dialog.show()
    }
}
