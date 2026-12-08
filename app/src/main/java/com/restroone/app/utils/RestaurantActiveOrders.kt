package com.restroone.app.utils

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

object RestaurantActiveOrders {
    private const val TAG = "RestaurantActiveOrders"

    /**
     * Real-time stream of all active orders for a given restaurant using collectionGroup.
     * Captures active orders across all floors, tables, and counter/takeaway orders in real-time.
     */
    fun observe(firestore: FirebaseFirestore, restaurantId: String): Flow<List<DocumentSnapshot>> = callbackFlow {
        if (restaurantId.isEmpty()) {
            trySendBlocking(emptyList())
            close()
            return@callbackFlow
        }

        Log.d(TAG, "observe: Opening active_orders collectionGroup listener for restaurant: $restaurantId")

        val query = firestore.collectionGroup(AppConstants.COLLECTION_ACTIVE_ORDERS)
            .whereEqualTo(AppConstants.FIELD_RESTAURANT_ID, restaurantId)

        val registration = query.addSnapshotListener { snapshot, error ->
            if (error != null) {
                Log.e(TAG, "Error in active_orders collectionGroup listener for $restaurantId: ${error.message}", error)
                return@addSnapshotListener
            }

            val docs = snapshot?.documents.orEmpty()
            Log.d(TAG, "collectionGroup snapshot update: Received ${docs.size} active order docs for restaurant: $restaurantId")
            trySendBlocking(docs)
        }

        awaitClose {
            Log.d(TAG, "Dismantling active_orders collectionGroup listener for $restaurantId")
            registration.remove()
        }
    }.buffer(Channel.UNLIMITED)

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
