package com.multirestro.app.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import com.multirestro.app.R

/**
 * Utility for opening legal, support, and account deletion links inside
 * Chrome Custom Tabs with fallback to system web browsers.
 */
object LegalNavigationUtils {

    private const val TAG = "LegalNavigationUtils"

    const val SUPPORT_PHONE_NUMBER = "+91 6267057384"
    const val URL_TERMS = "https://multirestro.com/terms-and-conditions"
    const val URL_PRIVACY = "https://multirestro.com/privacy-policy"
    const val URL_REFUND = "https://multirestro.com/refund-policy"
    const val URL_SUPPORT = "https://multirestro.com/support"
    const val URL_DELETE_ACCOUNT = "https://multirestro.com/delete-account"

    fun openWebPage(context: Context, url: String) {
        try {
            val primaryColor = ContextCompat.getColor(context, R.color.mid_app_color)
            val customTabsIntent = CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(
                    CustomTabColorSchemeParams.Builder()
                        .setToolbarColor(primaryColor)
                        .build()
                )
                .setShowTitle(true)
                .build()

            customTabsIntent.launchUrl(context, Uri.parse(url))
        } catch (e: Exception) {
            Log.e(TAG, "Custom Tabs launch failed for url: $url", e)
            try {
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                context.startActivity(browserIntent)
            } catch (ex: Exception) {
                Log.e(TAG, "External browser launch failed for url: $url", ex)
                Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openTermsAndConditions(context: Context) {
        openWebPage(context, URL_TERMS)
    }

    fun openPrivacyPolicy(context: Context) {
        openWebPage(context, URL_PRIVACY)
    }

    fun openRefundPolicy(context: Context) {
        openWebPage(context, URL_REFUND)
    }

    fun openPhoneSupport(context: Context) {
        try {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$SUPPORT_PHONE_NUMBER"))
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Phone dialer launch failed", e)
            openWebPage(context, URL_SUPPORT)
        }
    }

    fun openHelpSupport(context: Context) {
        openPhoneSupport(context)
    }

    fun openAccountDeletion(context: Context) {
        openWebPage(context, URL_DELETE_ACCOUNT)
    }
}
