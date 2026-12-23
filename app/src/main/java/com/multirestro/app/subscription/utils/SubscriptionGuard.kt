package com.multirestro.app.subscription.utils

import android.content.Context
import android.util.Log
import android.app.Dialog
import com.multirestro.app.popup_manager.SubscriptionExpiredPopupManager
import com.multirestro.app.subscription.repo.SubscriptionRepository
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.LogoutManager
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reusable Guard to enforce subscription validity across Manager and Staff POS/Billing operations.
 * Delegates custom popup rendering to [SubscriptionExpiredPopupManager].
 */
object SubscriptionGuard {

    private const val TAG = "SubscriptionGuard"
    private var activeDialogRef: Dialog? = null

    /**
     * Checks if the restaurant's subscription is active.
     * If active, invokes [onActive].
     * If expired, blocks execution and displays the Subscription Expired dialog.
     */
    suspend fun checkAndExecute(
        context: Context,
        onUpgradeClicked: (() -> Unit)? = null,
        onActive: () -> Unit
    ) {
        val repository = SubscriptionRepository(context)
        val userSub = repository.getUserSubscriptionInfo()

        if (userSub.isExpired()) {
            withContext(Dispatchers.Main) {
                showExpiredDialog(context, onUpgradeClicked)
            }
        } else {
            withContext(Dispatchers.Main) {
                onActive()
            }
        }
    }

    /**
     * Synchronously/UI-thread check for dialog display.
     * Prevents duplicate popups when activities restart or resume.
     */
    fun showExpiredDialog(
        context: Context,
        onUpgradeClicked: (() -> Unit)? = null
    ) {
        if (activeDialogRef?.isShowing == true) {
            Log.d(TAG, "showExpiredDialog: Active expired dialog already showing. Skipping duplicate spawn.")
            return
        }

        val sessionManager = SessionManager(context)
        val role = sessionManager.getRole()
        val isManagerOrOwner = AppRoleConstants.isManagerRole(role) || role.equals("owner_single", ignoreCase = true)

        val popupManager = SubscriptionExpiredPopupManager(context)
        val dialog = popupManager.showSubscriptionExpiredPopup(
            isManagerOrOwner = isManagerOrOwner,
            onUpgradeClicked = {
                activeDialogRef = null
                onUpgradeClicked?.invoke()
            },
            onLogoutClicked = {
                activeDialogRef = null
                LogoutManager(context).forceLogout()
            }
        )

        dialog.setOnDismissListener {
            if (activeDialogRef == dialog) {
                activeDialogRef = null
            }
        }
        activeDialogRef = dialog
    }
}
