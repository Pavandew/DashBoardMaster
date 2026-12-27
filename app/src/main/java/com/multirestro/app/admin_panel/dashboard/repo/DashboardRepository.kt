package com.multirestro.app.admin_panel.dashboard.repo

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.multirestro.app.R
import com.multirestro.app.admin_panel.dashboard.model.ActivityLogsModel
import com.multirestro.app.utils.AppConstants
import kotlinx.coroutines.tasks.await

class DashboardRepository {

    private val db = FirebaseFirestore.getInstance()
    private val TAG = "AdminDashRepo"

    suspend fun fetchRecentActivities(): List<ActivityLogsModel> {
        return try {
            val querySnapshot = db.collectionGroup("logs")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(10)
                .get()
                .await()

            if (querySnapshot.isEmpty) {
                return getFallbackLogs()
            }

            querySnapshot.documents.map { doc ->
                val action = doc.getString("action") ?: doc.getString("title") ?: "System Action"
                val details = doc.getString("details") ?: doc.getString("description") ?: "Activity recorded"
                val category = doc.getString("category") ?: "SYSTEM"

                val (icon, bg, text) = when (category.uppercase()) {
                    "BILLING", "PAYMENT" -> Triple(R.drawable.ic_card_payment_24dp, R.color.portal_multi_bg_light, R.color.portal_multi_primary)
                    "SECURITY", "AUTH" -> Triple(R.drawable.ic_shield_24dp, R.color.portal_restaurant_bg_light, R.color.portal_restaurant_primary)
                    else -> Triple(R.drawable.ic_settings_24dp, R.color.portal_staff_bg_light, R.color.portal_staff_primary)
                }

                ActivityLogsModel(
                    title = action,
                    description = details,
                    iconResId = icon,
                    bgCircleColorResId = bg,
                    iconColorResId = text
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching admin activity logs", e)
            getFallbackLogs()
        }
    }

    private fun getFallbackLogs(): List<ActivityLogsModel> {
        return listOf(
            ActivityLogsModel(
                title = "Super Admin Panel Active",
                description = "Platform control tower initialized for MultiRestro SaaS.",
                iconResId = R.drawable.ic_shield_24dp,
                bgCircleColorResId = R.color.portal_multi_bg_light,
                iconColorResId = R.color.portal_multi_primary
            )
        )
    }
}
