package com.multirestro.app.notifications.alert

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

/**
 * Standardized ViewModel for managing the Notification Feed state and interactions.
 */
class NotificationViewModel(
    private val sessionManager: SessionManager,
    private val repository: NotificationRepository = NotificationRepository()
) : ViewModel() {

    companion object {
        private const val TAG = "NotificationViewModel"
    }

    private val _uiState = MutableStateFlow(NotificationUiState())
    val uiState: StateFlow<NotificationUiState> = _uiState.asStateFlow()

    private val expandedItemIds = MutableStateFlow<Set<String>>(emptySet())
    private var streamJob: kotlinx.coroutines.Job? = null

    /**
     * Starts the real-time observation of filtered notifications.
     */
    fun observeNotificationStream() {
        val managerId = sessionManager.getRestaurantId()
        val userRole = sessionManager.getRole()
        val staffId = sessionManager.getStaffDocId()

        if (managerId.isEmpty()) {
            Log.w(TAG, "Skipping notification stream because managerId is empty for role=$userRole")
            return
        }

        if (streamJob?.isActive == true) {
            Log.d(TAG, "Notification stream already active. Skipping restart.")
            return
        }

        if (_uiState.value.notifications.isEmpty()) {
            _uiState.update { it.copy(isLoading = true) }
        }

        Log.d(TAG, "Starting notification stream: managerId=$managerId role=$userRole staffId=$staffId")

        streamJob = viewModelScope.launch {
            repository.getNotificationsStream(managerId, userRole, staffId).collect { filteredList ->
                // Secondary filter for Manager Dashboard specific highlights
                val isManagerScope = AppRoleConstants.isManagerRole(userRole)

                val finalDisplayList = filteredList

                Log.d(TAG, "Notification stream update received: raw=${filteredList.size} final=${finalDisplayList.size} managerScope=$isManagerScope")

                _uiState.update { state ->
                    val updatedList = finalDisplayList.map { item ->
                        item.copy(isExpanded = expandedItemIds.value.contains(item.id))
                    }
                    state.copy(isLoading = false, notifications = updatedList)
                }
            }
        }
    }

    /**
     * Handles card click for reading and expanding notifications.
     */
    fun handleNotificationClicked(notification: AppNotificationModel) {
        Log.d(TAG, "Notification clicked: id=${notification.id} type=${notification.type} isRead=${notification.isRead}")

        // 1. Mark as read in backend
        val managerId = sessionManager.getRestaurantId()
        if (managerId.isNotEmpty() && !notification.isRead) {
            viewModelScope.launch {
                try {
                    repository.markAsRead(managerId, notification.id)
                } catch (e: CancellationException) {
                    // Ignore cancellation
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to mark notification as read: id=${notification.id}", e)
                }
            }
        }

        // 2. Handle expansion for actionable requests
        if (notification.type == NotificationType.ACTIONABLE_REQUEST) {
            expandedItemIds.update { currentSet ->
                if (currentSet.contains(notification.id)) currentSet - notification.id else currentSet + notification.id
            }

            Log.d(TAG, "Toggled actionable notification expansion: id=${notification.id} expanded=${expandedItemIds.value.contains(notification.id)}")

            _uiState.update { state ->
                val updatedList = state.notifications.map { item ->
                    item.copy(isExpanded = expandedItemIds.value.contains(item.id))
                }
                state.copy(notifications = updatedList)
            }
        }
    }

    /**
     * Updates the status of an actionable request (e.g., Accepting a Bill Request).
     */
    fun updateRequestStatus(notificationId: String, nextStatus: RequestStatus) {
        val managerId = sessionManager.getRestaurantId()
        if (managerId.isEmpty()) {
            Log.w(TAG, "Cannot update request status because managerId is empty: notificationId=$notificationId nextStatus=$nextStatus")
            return
        }

        Log.d(TAG, "Updating notification request status: managerId=$managerId notificationId=$notificationId nextStatus=$nextStatus")
        viewModelScope.launch {
            try {
                repository.updateNotificationStatus(managerId, notificationId, nextStatus)
                if (nextStatus == RequestStatus.DONE) {
                    expandedItemIds.update { it - notificationId }
                    Log.d(TAG, "Closed expanded state after completing notification: $notificationId")
                }
            } catch (e: CancellationException) {
                // Ignore cancellation
            } catch (e: Exception) {
                Log.e(TAG, "Status update failed for notificationId=$notificationId", e)
                _uiState.update { it.copy(errorMessage = "Status update failed: ${e.message}") }
            }
        }
    }

    /**
     * Deletes a single notification from backend database.
     */
    fun deleteNotification(alertId: String) {
        val managerId = sessionManager.getRestaurantId()
        if (managerId.isEmpty() || alertId.isEmpty()) return
        Log.d(TAG, "deleteNotification: alertId=$alertId managerId=$managerId")
        viewModelScope.launch {
            try {
                repository.deleteNotification(managerId, alertId)
            } catch (e: CancellationException) {
                // Ignore cancellation
            } catch (e: Exception) {
                Log.e(TAG, "Failed to delete notification: $alertId", e)
            }
        }
    }

    /**
     * Marks all currently visible unread notifications as read.
     * Returns the number of notifications marked as read.
     */
    fun markAllAsRead(): Int {
        val managerId = sessionManager.getRestaurantId()
        val unreadIds = _uiState.value.notifications.filter { !it.isRead }.map { it.id }
        if (managerId.isEmpty() || unreadIds.isEmpty()) return 0

        Log.d(TAG, "markAllAsRead: count=${unreadIds.size} managerId=$managerId")

        // Optimistically update UI state so badges/borders clear immediately
        _uiState.update { state ->
            state.copy(
                notifications = state.notifications.map { item ->
                    if (!item.isRead) item.copy(isRead = true) else item
                }
            )
        }

        viewModelScope.launch {
            try {
                repository.markAllAsRead(managerId, unreadIds)
            } catch (e: CancellationException) {
                // Ignore cancellation
            } catch (e: Exception) {
                Log.e(TAG, "Failed to mark all notifications as read", e)
                _uiState.update { it.copy(errorMessage = "Failed to mark all as read: ${e.message}") }
            }
        }

        return unreadIds.size
    }

    /**
     * Deletes multiple selected notifications from backend database.
     */
    fun deleteSelectedNotifications(alertIds: List<String>) {
        val managerId = sessionManager.getRestaurantId()
        if (managerId.isEmpty() || alertIds.isEmpty()) return
        Log.d(TAG, "deleteSelectedNotifications: count=${alertIds.size} managerId=$managerId")
        viewModelScope.launch {
            try {
                repository.deleteMultipleNotifications(managerId, alertIds)
            } catch (e: CancellationException) {
                // Ignore cancellation
            } catch (e: Exception) {
                Log.e(TAG, "Failed batch delete notifications", e)
            }
        }
    }

    /**
     * Standard Factory to provide SessionManager dependency.
     */
    class NotificationViewModelFactory(private val sessionManager: SessionManager) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(NotificationViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return NotificationViewModel(sessionManager) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
