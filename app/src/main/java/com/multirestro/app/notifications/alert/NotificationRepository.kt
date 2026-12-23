package com.multirestro.app.notifications.alert

import android.util.Log
import com.multirestro.app.staff_dash.utils.TimeUtils
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.RestaurantPathHelper
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Optimized repository for streaming and managing role-based notifications.
 */
class NotificationRepository {
    companion object {
        private const val TAG = "NotificationRepository"
    }

    private val db = FirebaseFirestore.getInstance()
    private val functions = FirebaseFunctions.getInstance()

    /**
     * Streams real-time notifications for a specific manager/outlet.
     * Delegated to [StaffNotificationPolicy] for policy-driven visibility filters.
     */
    fun getNotificationsStream(managerId: String, role: String, staffId: String): Flow<List<AppNotificationModel>> = callbackFlow {
        val userRole = role.lowercase().trim()
        Log.d(TAG, "Starting notifications stream for managerId=$managerId role=$userRole staffId=$staffId")

        val notificationsCollection = RestaurantPathHelper.getOutletDocRef(managerId)
            .collection(AppConstants.COLLECTION_NOTIFICATIONS)

        val listener = notificationsCollection
            .orderBy(AppConstants.FIELD_TIMESTAMP, Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener { snapshots, error ->
                if (error != null) {
                    Log.w(TAG, "Notification stream listener error for managerId=$managerId: ${error.message}")
                    trySend(emptyList())
                    return@addSnapshotListener
                }

                val docs = snapshots?.documents.orEmpty()
                Log.d(TAG, "Raw snapshot received: ${docs.size} docs from Firestore path 'restaurants/$managerId/notifications'")

                val alerts = docs.mapNotNull { doc ->
                    val target = doc.getString(AppConstants.FIELD_TARGET_ROLE)?.lowercase()?.trim() ?: ""
                    val tStaffId = doc.getString(AppConstants.FIELD_TARGET_STAFF_ID) ?: ""

                    val ts = doc.getTimestamp(AppConstants.FIELD_TIMESTAMP)
                    val timeStr = TimeUtils.getRelativeTime(ts)

                    val notification = AppNotificationModel(
                        id = doc.id,
                        tableId = doc.getString(AppConstants.FIELD_TABLE_NAME) ?: "",
                        title = doc.getString(AppConstants.FIELD_NOTIFICATION_TITLE) ?: "Alert",
                        message = doc.getString(AppConstants.FIELD_NOTIFICATION_MESSAGE) ?: "",
                        timeStamp = timeStr,
                        type = try { NotificationType.valueOf(doc.getString(AppConstants.FIELD_NOTIFICATION_TYPE) ?: "INFORMATIONAL") } catch (e: Exception) { NotificationType.INFORMATIONAL },
                        status = try { RequestStatus.valueOf(doc.getString(AppConstants.FIELD_STATUS) ?: "PENDING") } catch (e: Exception) { RequestStatus.PENDING },
                        isRead = doc.getBoolean(AppConstants.FIELD_IS_READ) ?: false,
                        targetRole = target,
                        targetStaffId = tStaffId,
                        orderId = doc.getString(AppConstants.FIELD_ORDER_ID) ?: "",
                        orderDocPath = doc.getString(AppConstants.FIELD_ORDER_DOC_PATH) ?: ""
                    )

                    if (StaffNotificationPolicy.shouldDisplayNotification(notification, userRole, staffId)) {
                        notification
                    } else null
                }

                Log.d(TAG, "Notification snapshot received. Filtered alerts: ${alerts.size} for managerId=$managerId role=$userRole")
                trySend(alerts)
            }

        awaitClose {
            Log.d(TAG, "Stopping notifications stream for managerId=$managerId")
            listener.remove()
        }
    }

    /**
     * Updates the status and read state of a specific notification.
     */
    suspend fun updateNotificationStatus(managerId: String, alertId: String, status: RequestStatus) = withContext(Dispatchers.IO + NonCancellable) {
       Log.d(TAG, "Updating notification status: managerId=$managerId alertId=$alertId status=${status.name}")
       try {
           functions.getHttpsCallable("updateStaffNotificationStatus").call(
               mapOf(
                   "restaurantId" to managerId,
                   "notificationId" to alertId,
                   "status" to status.name
               )
           ).await()
           Log.d(TAG, "Notification status updated successfully: alertId=$alertId")
       } catch (e: Exception) {
           if (e is CancellationException) throw e
           Log.e(TAG, "Failed to update notification status: alertId=$alertId", e)
           throw e
       }
    }

    /**
     * Marks a notification as read without changing its status.
     */
    suspend fun markAsRead(managerId: String, alertId: String) = withContext(Dispatchers.IO + NonCancellable) {
       Log.d(TAG, "Marking notification as read: managerId=$managerId alertId=$alertId")
       try {
           RestaurantPathHelper.getOutletDocRef(managerId)
               .collection(AppConstants.COLLECTION_NOTIFICATIONS)
               .document(alertId)
               .update(AppConstants.FIELD_IS_READ, true)
               .await()
           Log.d(TAG, "Notification marked as read: alertId=$alertId")
       } catch (e: Exception) {
           if (e is CancellationException) throw e
           Log.e(TAG, "Failed to mark notification as read: alertId=$alertId", e)
           throw e
       }
    }

    /**
     * Batch marks multiple notifications as read without changing their status.
     */
    suspend fun markAllAsRead(managerId: String, alertIds: List<String>) = withContext(Dispatchers.IO + NonCancellable) {
        if (alertIds.isEmpty()) return@withContext
        Log.d(TAG, "Batch marking ${alertIds.size} notifications as read for managerId=$managerId")
        try {
            val colRef = RestaurantPathHelper.getOutletDocRef(managerId)
                .collection(AppConstants.COLLECTION_NOTIFICATIONS)

            alertIds.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    batch.update(colRef.document(id), AppConstants.FIELD_IS_READ, true)
                }
                batch.commit().await()
            }
            Log.d(TAG, "Batch mark-as-read completed for ${alertIds.size} notifications")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Failed batch mark-as-read of notifications", e)
            throw e
        }
    }

    /**
     * Deletes a single notification document from Firestore.
     */
    suspend fun deleteNotification(managerId: String, alertId: String) = withContext(Dispatchers.IO + NonCancellable) {
        Log.d(TAG, "Deleting notification document: managerId=$managerId alertId=$alertId")
        try {
            RestaurantPathHelper.getOutletDocRef(managerId)
                .collection(AppConstants.COLLECTION_NOTIFICATIONS)
                .document(alertId)
                .delete()
                .await()
            Log.d(TAG, "Notification document deleted successfully: alertId=$alertId")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Failed to delete notification document: alertId=$alertId", e)
            throw e
        }
    }

    /**
     * Batch deletes multiple notification documents from Firestore.
     */
    suspend fun deleteMultipleNotifications(managerId: String, alertIds: List<String>) = withContext(Dispatchers.IO + NonCancellable) {
        if (alertIds.isEmpty()) return@withContext
        Log.d(TAG, "Batch deleting ${alertIds.size} notifications for managerId=$managerId")
        try {
            val colRef = RestaurantPathHelper.getOutletDocRef(managerId)
                .collection(AppConstants.COLLECTION_NOTIFICATIONS)

            alertIds.chunked(450).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { id ->
                    batch.delete(colRef.document(id))
                }
                batch.commit().await()
            }
            Log.d(TAG, "Batch deletion completed successfully for ${alertIds.size} notifications")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.e(TAG, "Failed batch deletion of notifications", e)
            throw e
        }
    }
}
