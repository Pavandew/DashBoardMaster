package com.multirestro.app.notifications.alert

import android.util.Log
import com.multirestro.app.utils.AppRoleConstants

/**
 * Centralized business policy for staff notification visibility and filtering.
 *
 * NOTE FOR BACKEND MIGRATION:
 * When expanding Firebase Cloud Functions or custom backend services, these notification
 * dispatch and filtering rules can be ported directly to the Cloud Function (createStaffNotification).
 */
object StaffNotificationPolicy {

    private const val TAG = "StaffNotificationPolicy"

    /**
     * Determines whether a given notification should be rendered for the user's role and staff ID.
     */
    fun shouldDisplayNotification(
        notification: AppNotificationModel,
        userRole: String,
        staffId: String
    ): Boolean {
        // 1. Managers & Owners see all outlet alerts
        if (AppRoleConstants.isManagerRole(userRole)) {
            return true
        }

        // 2. Staff ID Filter for individual staff targeted alerts
        if (notification.targetStaffId.isNotEmpty() && notification.targetStaffId != staffId) {
            Log.d(TAG, "Filtered out: targetStaffId '${notification.targetStaffId}' != staffId '$staffId'")
            return false
        }

        // 3. Target Role Match Check
        val allowedRoles = getAllowedTargetRoles(userRole)
        val docTarget = notification.targetRole.lowercase().trim()

        if (docTarget.isNotEmpty() && !allowedRoles.contains(docTarget)) {
            Log.d(TAG, "Filtered out: docTarget '$docTarget' not in allowedRoles $allowedRoles for role '$userRole'")
            return false
        }

        // 4. Fine-grained Role-Specific Business Rules
        val titleLower = notification.title.lowercase()
        val msgLower = notification.message.lowercase()
        val tableLower = notification.tableId.lowercase()

        when {
            // WAITER RULES
            AppRoleConstants.isWaiterRole(userRole) -> {
                // Waiters do NOT receive Takeaway / Counter / Express order alerts
                val isCounterOrTakeaway = tableLower.contains("counter") ||
                        tableLower.contains("takeaway") ||
                        tableLower.contains("express")
                if (isCounterOrTakeaway) {
                    Log.d(TAG, "Filtered out for Waiter: Counter/Takeaway order alert on table '${notification.tableId}'")
                    return false
                }

                // Waiters do NOT receive "PREPARING" kitchen status alerts
                val isPreparingAlert = titleLower.contains("preparing") || msgLower.contains("preparing")
                if (isPreparingAlert) {
                    Log.d(TAG, "Filtered out for Waiter: 'Preparing' status alert")
                    return false
                }
            }

            // CHEF / KITCHEN RULES
            AppRoleConstants.isKitchenRole(userRole) -> {
                // Kitchen staff do NOT receive bill request or payment receipt notifications
                val isBillingAlert = titleLower.contains("bill") || msgLower.contains("bill") || titleLower.contains("payment") || msgLower.contains("paid")
                if (isBillingAlert) {
                    Log.d(TAG, "Filtered out for Kitchen: Billing/Payment alert")
                    return false
                }
            }

            // CASHIER / BILLING RULES
            AppRoleConstants.isCashierRole(userRole) -> {
                // Cashiers focus on bill requests, counter orders, and payment updates
            }
        }

        return true
    }

    /**
     * Returns the list of permitted target role strings for a given staff role.
     */
    fun getAllowedTargetRoles(userRole: String): List<String> {
        if (AppRoleConstants.isManagerRole(userRole)) {
            return listOf(
                "all",
                AppRoleConstants.ROLE_MANAGER,
                AppRoleConstants.ROLE_KITCHEN,
                AppRoleConstants.ROLE_CHEF,
                AppRoleConstants.ROLE_MASTER_CHEF,
                AppRoleConstants.ROLE_CHEF_STAFF,
                AppRoleConstants.ROLE_WAITER,
                AppRoleConstants.ROLE_HEAD_WAITER,
                AppRoleConstants.ROLE_WAITER_STAFF,
                AppRoleConstants.ROLE_CASHIER,
                AppRoleConstants.ROLE_BILLING
            )
        }

        return when {
            AppRoleConstants.isWaiterRole(userRole) ->
                listOf("all", AppRoleConstants.ROLE_WAITER, AppRoleConstants.ROLE_HEAD_WAITER, AppRoleConstants.ROLE_WAITER_STAFF)
            AppRoleConstants.isKitchenRole(userRole) ->
                listOf("all", AppRoleConstants.ROLE_CHEF, AppRoleConstants.ROLE_MASTER_CHEF, AppRoleConstants.ROLE_KITCHEN, AppRoleConstants.ROLE_CHEF_STAFF)
            AppRoleConstants.isCashierRole(userRole) ->
                listOf("all", AppRoleConstants.ROLE_CASHIER, AppRoleConstants.ROLE_BILLING)
            else ->
                listOf("all", userRole.lowercase().trim())
        }
    }
}
