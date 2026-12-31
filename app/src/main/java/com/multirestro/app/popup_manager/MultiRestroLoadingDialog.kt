package com.multirestro.app.popup_manager

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.Window
import com.multirestro.app.databinding.DialogMultirestroLoadingBinding

/**
 * High-end custom branded loading dialog for MultiRestro.
 * Renders logo icon surrounded by smooth sweep progress indicator.
 */
class MultiRestroLoadingDialog(private val context: Context) {

    private var dialog: Dialog? = null
    private var binding: DialogMultirestroLoadingBinding? = null

    fun show(message: String = "Processing, please wait...") {
        val act = context as? Activity
        if (act != null && (act.isFinishing || act.isDestroyed)) {
            return
        }

        if (dialog?.isShowing == true) {
            binding?.tvLoadingMessage?.text = message
            return
        }

        val newDialog = Dialog(context).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
        }
        val newBinding = DialogMultirestroLoadingBinding.inflate(LayoutInflater.from(context))
        newDialog.setContentView(newBinding.root)
        newDialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        newDialog.setCancelable(false)

        newBinding.tvLoadingMessage.text = message

        this.binding = newBinding
        this.dialog = newDialog
        try {
            newDialog.show()
        } catch (e: Exception) {
            // Ignored
        }
    }

    fun dismiss() {
        try {
            if (dialog?.isShowing == true) {
                dialog?.dismiss()
            }
        } catch (e: Exception) {
            // Ignored
        } finally {
            dialog = null
            binding = null
        }
    }
}
