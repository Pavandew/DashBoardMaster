package com.multirestro.app.utils

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.tasks.await
import java.util.concurrent.ConcurrentHashMap

object RestaurantActiveOrders {
    private const val TAG = "RestaurantActiveOrders"
    private const val STOP_TIMEOUT_MS = 60_000L

    private val sharedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sharedStreams = ConcurrentHashMap<String, SharedFlow<List<DocumentSnapshot>>>()
    private val activeRegistrations = ConcurrentHashMap<String, ListenerRegistration>()

    /**
     * Real-time shared stream of all active orders for a given restaurant using collectionGroup.
     * Reuses a single Firestore snapshot listener across all screens (Dashboard, Waiter Orders,
     * Kitchen, Billing) so switching screens costs zero extra Firestore reads.
     */
    fun observe(firestore: FirebaseFirestore, restaurantId: String): Flow<List<DocumentSnapshot>> {
        if (restaurantId.isEmpty()) {
            return flowOf(emptyList())
        }

        return sharedStreams.computeIfAbsent(restaurantId) { id ->
            callbackFlow {
                Log.d(TAG, "observe: Opening SHARED active_orders collectionGroup listener for restaurant: $id")

                val query = firestore.collectionGroup(AppConstants.COLLECTION_ACTIVE_ORDERS)
                    .whereEqualTo(AppConstants.FIELD_RESTAURANT_ID, id)

                val registration = query.addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        val isAuthOrPermissionError = error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                                error.code == FirebaseFirestoreException.Code.UNAUTHENTICATED ||
                                error.code.name.contains("PERMISSION", ignoreCase = true) ||
                                error.message?.contains("PERMISSION_DENIED", ignoreCase = true) == true

                        if (isAuthOrPermissionError) {
                            Log.i(TAG, "Active orders snapshot listener closed cleanly for $id during auth state change.")
                            return@addSnapshotListener
                        }
                        Log.e(TAG, "Error in active_orders collectionGroup listener for $id: ${error.message}", error)
                        return@addSnapshotListener
                    }

                    val docs = snapshot?.documents.orEmpty()
                    Log.d(TAG, "collectionGroup snapshot update: Received ${docs.size} active order docs for restaurant: $id")
                    trySendBlocking(docs)
                }

                activeRegistrations[id] = registration

                awaitClose {
                    Log.d(TAG, "Dismantling SHARED active_orders collectionGroup listener for $id")
                    registration.remove()
                    activeRegistrations.remove(id)
                }
            }
                .buffer(Channel.UNLIMITED)
                .shareIn(
                    scope = sharedScope,
                    started = SharingStarted.WhileSubscribed(
                        stopTimeoutMillis = STOP_TIMEOUT_MS,
                        replayExpirationMillis = STOP_TIMEOUT_MS
                    ),
                    replay = 1
                )
        }
    }

    /**
     * Instantly detaches all active Firestore snapshot listeners and clears cached streams on logout.
     */
    fun clearAll() {
        Log.d(TAG, "clearAll: Detaching ${activeRegistrations.size} active Firestore snapshot registrations immediately.")
        activeRegistrations.values.forEach { registration ->
            try {
                registration.remove()
            } catch (e: Exception) {
                Log.w(TAG, "clearAll: Error removing registration: ${e.message}")
            }
        }
        activeRegistrations.clear()
        sharedStreams.clear()
    }

    /**
     * Direct one-time fetch of all active orders for a restaurant.
     */
    suspend fun getAll(firestore: FirebaseFirestore, restaurantId: String): List<DocumentSnapshot> {
        if (restaurantId.isEmpty()) return emptyList()
        return try {
            val snapshot = firestore.collectionGroup(AppConstants.COLLECTION_ACTIVE_ORDERS)
                .whereEqualTo(AppConstants.FIELD_RESTAURANT_ID, restaurantId)
                .get()
                .await()
            snapshot.documents
        } catch (e: Exception) {
            Log.e(TAG, "getAll collectionGroup query failed for $restaurantId: ${e.message}", e)
            emptyList()
        }
    }
}
