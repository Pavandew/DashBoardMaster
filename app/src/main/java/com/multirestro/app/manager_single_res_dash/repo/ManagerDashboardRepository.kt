package com.multirestro.app.manager_single_res_dash.repo

import android.util.Log
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.RestaurantPathHelper
import com.multirestro.app.utils.RestaurantActiveOrders
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ManagerDashboardRepository {

    private val db = FirebaseFirestore.getInstance()

    /**
     * Streams all active orders across all floors, tables, and counter orders for the given manager for TODAY,
     * allowing real-time status aggregation (New, Kitchen, Ready, Served, Cancelled).
     */
    fun getActiveOrdersStream(managerId: String): Flow<List<String>> = callbackFlow {
        if (managerId.isEmpty()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }

        Log.d("ManagerRepo", "Starting restaurant-scoped active order listeners for managerId: $managerId")
        val activeJob = launch {
            RestaurantActiveOrders.observe(db, managerId).collect { documents ->
                val sdfDate = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val todayStr = sdfDate.format(Date())

                val statuses = documents
                    .filter { doc ->
                        val timestamp = doc.getTimestamp(AppConstants.FIELD_TIMESTAMP)?.toDate()
                            ?: doc.getTimestamp(AppConstants.FIELD_PAID_AT)?.toDate()
                        val docDate = if (timestamp != null) sdfDate.format(timestamp) else todayStr
                        
                        docDate == todayStr
                    }
                    ?.mapNotNull { it.getString(AppConstants.FIELD_ORDER_STATUS) } ?: emptyList()

                Log.d("ManagerRepo", "Active orders snapshot received for TODAY ($todayStr): ${statuses.size} active orders for manager $managerId")
                trySend(statuses)
            }
        }

        awaitClose { activeJob.cancel() }
    }

    /**
     * Fetches restaurant name and logo URL for the given owner UID/restaurant ID.
     * Returns Pair(Name, LogoUrl)
     */
    suspend fun getRestaurantDetails(ownerUid: String): Pair<String?, String?> {
        return try {
            val doc = RestaurantPathHelper.getRestaurantDocRef(ownerUid).get().await()
            val name = doc.getString(AppConstants.FIELD_RESTAURANT_NAME)
                ?: (doc.get("restaurantProfile") as? Map<*, *>)?.get("restaurantName") as? String
            val logo = doc.getString("restaurantLogoUri")
                ?: doc.getString("restaurantLogoUrl")
                ?: doc.getString("logoUrl")
                ?: doc.getString("logo")
                ?: doc.getString("restaurantLogo")
                ?: (doc.get("billingPrinterSettings") as? Map<*, *>)?.get("restaurantLogoUri") as? String
                ?: (doc.get("billingPrinterSettings") as? Map<*, *>)?.get("restaurantLogoUrl") as? String
                ?: (doc.get("billingPrinterSettings") as? Map<*, *>)?.get("logoUrl") as? String
                ?: (doc.get("restaurantProfile") as? Map<*, *>)?.get("restaurantLogoUri") as? String
                ?: (doc.get("restaurantProfile") as? Map<*, *>)?.get("restaurantLogoUrl") as? String
                ?: (doc.get("restaurantProfile") as? Map<*, *>)?.get("logoUrl") as? String
            name to logo
        } catch (e: Exception) {
            Log.e("ManagerRepo", "Error fetching restaurant details for $ownerUid", e)
            null to null
        }
    }
}
