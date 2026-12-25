package com.multirestro.app.manager_single_res_dash.settings.repo

import android.util.Log
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.RegistrationDataModel
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.TaxSettings
import com.multirestro.app.utils.RestaurantPathHelper
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

class TaxSettingsRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()
) {
    companion object {
        private const val TAG = "TaxSettingsRepo"
    }

    /**
     * Fetches Tax Settings from Firestore for a given owner/restaurant ID with session cache fallback.
     */
    suspend fun getTaxSettings(ownerUid: String, sessionManager: com.multirestro.app.utils.SessionManager? = null): Result<TaxSettings> {
        return try {
            val cachedModel = sessionManager?.getCachedRestaurantDetails()
            if (cachedModel != null && sessionManager.isRestaurantDetailsCacheValid()) {
                Log.d(TAG, "getTaxSettings: Returning tax settings from local cache (0 Firestore reads)")
                return Result.success(cachedModel.getEffectiveTaxSettings())
            }

            Log.d(TAG, "Fetching tax settings from Firestore for restaurant/user: $ownerUid")
            val docRef = RestaurantPathHelper.getRestaurantDocRef(ownerUid)
            val doc = docRef.get().await()

            val regModel = doc.toObject(RegistrationDataModel::class.java)
            if (regModel != null && sessionManager != null) {
                sessionManager.saveRestaurantDetails(regModel)
            }
            val settings = regModel?.getEffectiveTaxSettings() ?: TaxSettings()
            
            Log.i(TAG, "Tax settings loaded successfully: rate=${settings.defaultTaxRate}%, label=${settings.taxLabel}")
            Result.success(settings)
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching tax settings from Firestore", e)
            Result.failure(e)
        }
    }

    /**
     * Saves Tax Settings to Firestore as a nested map and syncs legacy flat fields for compatibility.
     */
    suspend fun saveTaxSettings(ownerUid: String, taxSettings: TaxSettings): Result<Unit> {
        return try {
            Log.d(TAG, "Saving taxSettings map to Firestore for restaurant/user: $ownerUid")
            val updates = mapOf(
                "taxSettings" to taxSettings.toMap()
            )

            val docRef = RestaurantPathHelper.getRestaurantDocRef(ownerUid)
            docRef.set(updates, SetOptions.merge()).await()

            Log.i(TAG, "Tax settings map saved successfully to ${docRef.path}")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Error updating taxSettings map in Firestore", e)
            Result.failure(e)
        }
    }
}
