package com.multirestro.app.utils

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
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
                        Log.e(TAG, "Error in active_orders collectionGroup listener for $id: ${error.message}", error)
                        return@addSnapshotListener
                    }

                    val docs = snapshot?.documents.orEmpty()
                    Log.d(TAG, "collectionGroup snapshot update: Received ${docs.size} active order docs for restaurant: $id")
                    trySendBlocking(docs)
                }

                awaitClose {
                    Log.d(TAG, "Dismantling SHARED active_orders collectionGroup listener for $id")
                    registration.remove()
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
