package com.multirestro.app.admin_panel.dashboard.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.multirestro.app.admin_panel.logs.models.AdminAuditLogModel
import com.multirestro.app.subscription.repo.SubscriptionRepository
import com.multirestro.app.utils.AppConstants
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class DashboardViewModel : ViewModel() {

    private val _recentActivities = MutableLiveData<List<AdminAuditLogModel>>()
    val recentActivities: LiveData<List<AdminAuditLogModel>> = _recentActivities

    fun loadData() {
        viewModelScope.launch {
            _recentActivities.value = listOf(
                AdminAuditLogModel("1", "Granted +15 Setup Bonus Days", "Admin Pavan granted +15 days extension to outlet BH-104 for menu setup completion.", "SUBSCRIPTION", "27 Dec 2026, 02:40 PM", "Pavan De"),
                AdminAuditLogModel("2", "Outlet Access Suspended", "Admin Pavan suspended outlet POS access for delinquent payment (Outlet: PF-201).", "SECURITY", "27 Dec 2026, 02:15 PM", "Pavan De"),
                AdminAuditLogModel("3", "Onboarded New Client Outlet", "Sales Rep Amit registered new restaurant client 'Cafe Restro - Koramangala'.", "ONBOARDING", "27 Dec 2026, 01:45 PM", "Amit Kumar"),
                AdminAuditLogModel("4", "Global Broadcast Announcement Sent", "System notice 'Scheduled Maintenance tonight 2:00 AM' pushed to 128 manager dashboards.", "SYSTEM", "27 Dec 2026, 12:00 PM", "System")
            )
        }
    }

    fun extendTrialByAdmin(context: Context, restaurantId: String, extraDays: Int, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val subRepo = SubscriptionRepository(context)
            val success = subRepo.extendTrialByAdmin(restaurantId, extraDays)
            onResult(success)
        }
    }

    fun toggleOutletStatus(restaurantId: String, newStatus: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val db = FirebaseFirestore.getInstance()
                val batch = db.batch()

                val resRef = db.collection(AppConstants.COLLECTION_RESTAURANTS).document(restaurantId)
                batch.set(resRef, mapOf("status" to newStatus), SetOptions.merge())

                val resDoc = resRef.get().await()
                val ownerUid = resDoc.getString("ownerUid") ?: ""

                if (ownerUid.isNotEmpty()) {
                    val userRef = db.collection(AppConstants.COLLECTION_USERS).document(ownerUid)
                    batch.set(userRef, mapOf("status" to newStatus), SetOptions.merge())
                }

                batch.commit().await()
                Log.i("AdminDashVM", "Successfully updated outlet '$restaurantId' status to $newStatus")
                onResult(true)
            } catch (e: Exception) {
                Log.e("AdminDashVM", "Failed to update outlet status for '$restaurantId'", e)
                onResult(false)
            }
        }
    }

    fun broadcastSystemAnnouncement(title: String, message: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                val db = FirebaseFirestore.getInstance()
                val announcementData = mapOf(
                    "title" to title,
                    "message" to message,
                    "timestamp" to System.currentTimeMillis(),
                    "active" to true
                )
                db.collection("system_announcements").document("latest")
                    .set(announcementData, SetOptions.merge())
                    .await()
                Log.i("AdminDashVM", "Broadcast announcement sent: '$title'")
                onResult(true)
            } catch (e: Exception) {
                Log.e("AdminDashVM", "Failed to broadcast announcement", e)
                onResult(false)
            }
        }
    }
}
